package de.deinname.statsplugin.crafting;

import de.deinname.statsplugin.core.PluginKeys;
import de.deinname.statsplugin.items.ItemStatKeys;
import de.deinname.statsplugin.items.ItemStatRoller;
import de.deinname.statsplugin.quests.integration.QuestIntegrationService;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.CraftItemEvent;
import org.bukkit.event.inventory.PrepareItemCraftEvent;
import org.bukkit.inventory.CraftingInventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.Recipe;
import org.bukkit.inventory.ShapedRecipe;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public final class TemplateCraftListener implements Listener {
    private static final int ABSOLUTE_SHIFT_CRAFT_CAP = 64;
    private static final int OUTPUT_STACK_CAP = 64;

    private final JavaPlugin plugin;
    private final TemplateRecipeManager recipeManager;
    private final ItemStatKeys itemKeys;
    private final NamespacedKey templateIdKey;
    private QuestIntegrationService quests;

    public TemplateCraftListener(JavaPlugin plugin, TemplateRecipeManager recipeManager, ItemStatKeys itemKeys) {
        this.plugin = plugin;
        this.recipeManager = recipeManager;
        this.itemKeys = itemKeys;
        this.templateIdKey = new PluginKeys(plugin).ITEM_TEMPLATE_ID;
    }

    public TemplateCraftListener withQuestIntegration(QuestIntegrationService quests) {
        this.quests = quests;
        return this;
    }

    @EventHandler
    public void onPrepare(PrepareItemCraftEvent event) {
        CustomRecipe custom = resolve(event.getRecipe());
        if (custom == null) return;
        CraftingInventory inventory = event.getInventory();
        if (!matrixMatches(inventory.getMatrix(), custom.recipe(), loadTemplates(), true)) {
            inventory.setResult(null);
            return;
        }
        ItemStack result = templateResult(custom.templateId());
        inventory.setResult(result);
    }

    @EventHandler
    public void onCraft(CraftItemEvent event) {
        CustomRecipe custom = resolve(event.getRecipe());
        if (custom == null || !(event.getWhoClicked() instanceof Player player)) return;

        ItemStack baseResult = templateResult(custom.templateId());
        int resultAmount = baseResult == null ? 0 : Math.max(1, baseResult.getAmount());
        debug(player, custom.templateId(), event.isShiftClick(), resultAmount);

        if (event.isShiftClick()
                && !plugin.getConfig().getBoolean("crafting.allowShiftClickCustomRecipes", false)) {
            event.setCancelled(true);
            player.sendMessage("§cShift-click crafting is disabled for custom recipes. "
                    + "Please craft this item normally.");
            return;
        }

        event.setCancelled(true);
        CraftingInventory inventory = event.getInventory();
        ItemStack[] matrix = inventory.getMatrix();
        Map<String, ItemStack> templates = loadTemplates();

        if (baseResult == null) {
            inventory.setResult(null);
            player.sendMessage("§cThis recipe's result template is missing.");
            plugin.getLogger().warning("[Crafting] Missing result template: " + custom.templateId());
            return;
        }
        if (!matrixMatches(matrix, custom.recipe(), templates, true)) {
            inventory.setResult(null);
            return;
        }

        int maxByIngredients = computeMaxCrafts(matrix, custom.recipe(), templates);
        if (maxByIngredients <= 0) return;

        if (event.isShiftClick()) {
            craftShift(player, inventory, matrix, custom, templates, baseResult, maxByIngredients);
        } else {
            craftNormal(player, inventory, matrix, custom, templates, baseResult);
        }
    }

    private void craftNormal(Player player, CraftingInventory inventory, ItemStack[] matrix,
                             CustomRecipe custom, Map<String, ItemStack> templates,
                             ItemStack baseResult) {
        ItemStack result = ItemStatRoller.rollIfNeeded(plugin, baseResult.clone(), itemKeys);
        ItemStack cursor = player.getItemOnCursor();
        if (cursor == null || cursor.getType().isAir()) {
            player.setItemOnCursor(result);
        } else if (cursor.isSimilar(result)
                && cursor.getAmount() + result.getAmount() <= cursor.getMaxStackSize()) {
            ItemStack combined = cursor.clone();
            combined.setAmount(cursor.getAmount() + result.getAmount());
            player.setItemOnCursor(combined);
        } else {
            player.sendMessage("§cYour cursor cannot hold the crafted item.");
            return;
        }

        consumeIngredients(matrix, custom.recipe(), 1);
        inventory.setMatrix(matrix);
        refreshResult(inventory, custom, templates, baseResult);
        player.updateInventory();
        if (quests != null) quests.recipeCrafted(player, custom.templateId(), 1);
    }

    private void craftShift(Player player, CraftingInventory inventory, ItemStack[] matrix,
                            CustomRecipe custom, Map<String, ItemStack> templates,
                            ItemStack baseResult, int maxByIngredients) {
        int configuredCap = plugin.getConfig().getInt("crafting.maxShiftCraftsPerClick", 64);
        int hardCap = Math.max(1, Math.min(ABSOLUTE_SHIFT_CRAFT_CAP, configuredCap));
        int perCraft = Math.max(1, baseResult.getAmount());
        int maxByInventory = inventoryCapacity(player, baseResult) / perCraft;
        int crafts = Math.min(Math.min(maxByIngredients, maxByInventory), hardCap);
        List<ItemStack> outputs = createOutputStacks(baseResult, crafts);
        if (crafts <= 0 || outputs.isEmpty()) {
            player.sendMessage("§cYour inventory does not have enough space.");
            return;
        }
        if (!canFitAll(player, outputs)) {
            player.sendMessage("§cYour inventory does not have enough space.");
            return;
        }

        consumeIngredients(matrix, custom.recipe(), crafts);
        inventory.setMatrix(matrix);
        if (!giveResultToInventory(player, outputs)) {
            plugin.getLogger().warning("[Crafting] Inventory changed during shift-craft for "
                    + custom.templateId() + " and " + player.getName());
            return;
        }
        refreshResult(inventory, custom, templates, baseResult);
        player.updateInventory();
        if (quests != null) quests.recipeCrafted(player, custom.templateId(), crafts);
    }

    private List<ItemStack> createOutputStacks(ItemStack baseResult, int crafts) {
        if (crafts <= 0) return List.of();
        long totalLong = (long) crafts * Math.max(1, baseResult.getAmount());
        if (totalLong > Integer.MAX_VALUE) return List.of();
        int remaining = (int) totalLong;
        int maxStack = Math.max(1, baseResult.getMaxStackSize());
        List<ItemStack> outputs = new ArrayList<>();
        while (remaining > 0 && outputs.size() < OUTPUT_STACK_CAP) {
            ItemStack stack = baseResult.clone();
            stack.setAmount(Math.min(remaining, maxStack));
            outputs.add(ItemStatRoller.rollIfNeeded(plugin, stack, itemKeys));
            remaining -= stack.getAmount();
        }
        return remaining == 0 ? outputs : List.of();
    }

    private boolean canFitAll(Player player, List<ItemStack> outputs) {
        ItemStack[] simulated = new ItemStack[36];
        for (int slot = 0; slot < simulated.length; slot++) {
            ItemStack current = player.getInventory().getItem(slot);
            simulated[slot] = current == null ? null : current.clone();
        }
        for (ItemStack output : outputs) {
            int remaining = output.getAmount();
            for (ItemStack current : simulated) {
                if (remaining <= 0) break;
                if (current != null && current.isSimilar(output)
                        && current.getAmount() < current.getMaxStackSize()) {
                    int moved = Math.min(remaining, current.getMaxStackSize() - current.getAmount());
                    current.setAmount(current.getAmount() + moved);
                    remaining -= moved;
                }
            }
            for (int slot = 0; slot < simulated.length && remaining > 0; slot++) {
                if (simulated[slot] == null || simulated[slot].getType().isAir()) {
                    ItemStack placed = output.clone();
                    int moved = Math.min(remaining, placed.getMaxStackSize());
                    placed.setAmount(moved);
                    simulated[slot] = placed;
                    remaining -= moved;
                }
            }
            if (remaining > 0) return false;
        }
        return true;
    }

    private int inventoryCapacity(Player player, ItemStack result) {
        boolean willRoll = result.hasItemMeta()
                && result.getItemMeta().getPersistentDataContainer()
                .has(itemKeys.STAT_RANGES, PersistentDataType.STRING);
        int capacity = 0;
        for (int slot = 0; slot < 36; slot++) {
            ItemStack current = player.getInventory().getItem(slot);
            if (current == null || current.getType().isAir()) {
                capacity += result.getMaxStackSize();
            } else if (!willRoll && current.isSimilar(result)) {
                capacity += current.getMaxStackSize() - current.getAmount();
            }
        }
        return capacity;
    }

    private boolean giveResultToInventory(Player player, List<ItemStack> outputs) {
        for (ItemStack output : outputs) {
            if (!player.getInventory().addItem(output).isEmpty()) return false;
        }
        return true;
    }

    private void refreshResult(CraftingInventory inventory, CustomRecipe custom,
                               Map<String, ItemStack> templates, ItemStack baseResult) {
        ItemStack[] current = inventory.getMatrix();
        inventory.setResult(matrixMatches(current, custom.recipe(), templates, true)
                ? baseResult.clone() : null);
    }

    private CustomRecipe resolve(Recipe recipe) {
        if (!(recipe instanceof ShapedRecipe shaped)) return null;
        NamespacedKey key = shaped.getKey();
        if (key == null || !key.getKey().startsWith("tpl_")) return null;
        String templateId = key.getKey().substring(4);
        TemplateRecipe templateRecipe = recipeManager.get(templateId);
        return templateRecipe == null ? null : new CustomRecipe(templateId, templateRecipe);
    }

    private ItemStack templateResult(String templateId) {
        ItemStack result = plugin.getConfig().getItemStack("saved-items." + templateId);
        return result == null ? null : markTemplate(result.clone(), templateId);
    }

    private Map<String, ItemStack> loadTemplates() {
        Map<String, ItemStack> templates = new HashMap<>();
        ConfigurationSection section = plugin.getConfig().getConfigurationSection("saved-items");
        if (section == null) return templates;
        for (String name : section.getKeys(false)) {
            ItemStack item = section.getItemStack(name);
            if (item != null) templates.put(name, item);
        }
        return templates;
    }

    private boolean matrixMatches(ItemStack[] matrix, TemplateRecipe recipe,
                                  Map<String, ItemStack> templates, boolean checkAmounts) {
        String[][] grid = recipe.getGrid();
        if (grid == null || matrix.length < 9) return false;
        for (int row = 0; row < 3; row++) {
            for (int column = 0; column < 3; column++) {
                int index = row * 3 + column;
                Ingredient ingredient = ingredient(grid[row][column]);
                ItemStack input = matrix[index];
                if (ingredient == null) {
                    if (input != null && !input.getType().isAir()) return false;
                    continue;
                }
                if (!matches(input, ingredient, templates)) return false;
                if (checkAmounts && input.getAmount() < ingredient.amount()) return false;
            }
        }
        return true;
    }

    private int computeMaxCrafts(ItemStack[] matrix, TemplateRecipe recipe,
                                 Map<String, ItemStack> templates) {
        int maximum = Integer.MAX_VALUE;
        String[][] grid = recipe.getGrid();
        for (int row = 0; row < 3; row++) {
            for (int column = 0; column < 3; column++) {
                Ingredient ingredient = ingredient(grid[row][column]);
                if (ingredient == null) continue;
                ItemStack input = matrix[row * 3 + column];
                if (!matches(input, ingredient, templates)) return 0;
                maximum = Math.min(maximum, input.getAmount() / ingredient.amount());
            }
        }
        return maximum == Integer.MAX_VALUE ? 0 : maximum;
    }

    private void consumeIngredients(ItemStack[] matrix, TemplateRecipe recipe, int crafts) {
        String[][] grid = recipe.getGrid();
        for (int row = 0; row < 3; row++) {
            for (int column = 0; column < 3; column++) {
                Ingredient ingredient = ingredient(grid[row][column]);
                if (ingredient == null) continue;
                int index = row * 3 + column;
                ItemStack input = matrix[index];
                int remaining = input.getAmount() - ingredient.amount() * crafts;
                if (remaining <= 0) matrix[index] = null;
                else input.setAmount(remaining);
            }
        }
    }

    private boolean matches(ItemStack input, Ingredient ingredient, Map<String, ItemStack> templates) {
        if (input == null || input.getType().isAir()) return false;
        if (ingredient.template()) {
            ItemStack template = templates.get(ingredient.id());
            return template != null && template.isSimilar(input);
        }
        Material material = Material.matchMaterial(ingredient.id());
        return material != null && input.getType() == material;
    }

    private Ingredient ingredient(String descriptor) {
        if (descriptor == null || descriptor.isBlank()) return null;
        String base = descriptor;
        int amount = 1;
        int separator = descriptor.indexOf('*');
        if (separator > 0) {
            base = descriptor.substring(0, separator);
            try {
                amount = Math.max(1, Integer.parseInt(descriptor.substring(separator + 1)));
            } catch (NumberFormatException ignored) {
                amount = 1;
            }
        }
        if (base.startsWith("tpl:")) return new Ingredient(true, base.substring(4), amount);
        if (base.startsWith("mat:")) return new Ingredient(false, base.substring(4), amount);
        return null;
    }

    private ItemStack markTemplate(ItemStack item, String templateId) {
        ItemMeta meta = item.getItemMeta();
        if (meta == null) return item;
        meta.getPersistentDataContainer().set(templateIdKey, PersistentDataType.STRING, templateId);
        item.setItemMeta(meta);
        return item;
    }

    private void debug(Player player, String recipeId, boolean shiftClick, int resultAmount) {
        if (!plugin.getConfig().getBoolean("debug.crafting", false)) return;
        plugin.getLogger().info("[Crafting] recipe=" + recipeId
                + " shiftClick=" + shiftClick
                + " resultTemplate=" + recipeId
                + " resultAmount=" + resultAmount
                + " player=" + player.getName());
    }

    private record CustomRecipe(String templateId, TemplateRecipe recipe) {}
    private record Ingredient(boolean template, String id, int amount) {}
}
