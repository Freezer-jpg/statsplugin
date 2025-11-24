package de.deinname.statsplugin.crafting;

import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Material;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.HumanEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.HandlerList;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.*;

public class RecipeEditorGui implements InventoryHolder, Listener {

    private final JavaPlugin plugin;
    private final TemplateRecipeManager recipeManager;
    private final String templateId;
    private final Inventory inv;

    private static final int[] GRID_SLOTS = {10, 11, 12, 19, 20, 21, 28, 29, 30};
    private static final int RESULT_SLOT = 24;
    private static final int SAVE_SLOT   = 38;
    private static final int CLEAR_SLOT  = 40;
    private static final int CLOSE_SLOT  = 42;

    public RecipeEditorGui(JavaPlugin plugin,
                           TemplateRecipeManager recipeManager,
                           String templateId) {
        this.plugin = plugin;
        this.recipeManager = recipeManager;
        this.templateId = templateId;

        this.inv = Bukkit.createInventory(this, 54,
                ChatColor.DARK_AQUA + "Recipe: " + templateId);

        setupStatic();
        loadExisting();
        plugin.getServer().getPluginManager().registerEvents(this, plugin);
    }

    private void setupStatic() {
        ItemStack filler = new ItemStack(Material.GRAY_STAINED_GLASS_PANE);
        ItemMeta fm = filler.getItemMeta();
        fm.setDisplayName(" ");
        filler.setItemMeta(fm);

        for (int i = 0; i < inv.getSize(); i++) {
            inv.setItem(i, filler);
        }

        for (int slot : GRID_SLOTS) inv.setItem(slot, null);

        ItemStack result = plugin.getConfig().getItemStack("saved-items." + templateId);
        if (result == null) {
            result = new ItemStack(Material.BARRIER);
            ItemMeta m = result.getItemMeta();
            m.setDisplayName(ChatColor.RED + "Template '" + templateId + "' not found");
            result.setItemMeta(m);
        } else {
            result = result.clone();
            ItemMeta m = result.getItemMeta();
            if (m != null) {
                List<String> lore = m.hasLore() ? new ArrayList<>(m.getLore()) : new ArrayList<>();
                lore.add("");
                lore.add(ChatColor.YELLOW + "Result of this crafting recipe.");
                m.setLore(lore);
                result.setItemMeta(m);
            }
        }
        inv.setItem(RESULT_SLOT, result);

        inv.setItem(SAVE_SLOT, button(Material.LIME_CONCRETE, ChatColor.GREEN + "Save recipe"));
        inv.setItem(CLEAR_SLOT, button(Material.ORANGE_CONCRETE, ChatColor.GOLD + "Grid leeren"));
        inv.setItem(CLOSE_SLOT, button(Material.BARRIER, ChatColor.RED + "Close"));
    }

    private ItemStack button(Material mat, String name) {
        ItemStack it = new ItemStack(mat);
        ItemMeta im = it.getItemMeta();
        im.setDisplayName(name);
        im.addItemFlags(ItemFlag.HIDE_ATTRIBUTES);
        it.setItemMeta(im);
        return it;
    }

    private void loadExisting() {
        TemplateRecipe r = recipeManager.get(templateId);
        if (r == null) return;

        String[][] grid = r.getGrid();
        if (grid == null) return;

        int idx = 0;
        for (int row = 0; row < 3; row++) {
            for (int col = 0; col < 3; col++) {
                if (idx >= GRID_SLOTS.length) return;
                String desc = grid[row][col];
                if (desc == null) { idx++; continue; }

                int amount = 1;
                String base = desc;
                int star = desc.indexOf('*');
                if (star > 0) {
                    base = desc.substring(0, star);
                    try {
                        amount = Integer.parseInt(desc.substring(star + 1));
                    } catch (NumberFormatException ignored) {
                        amount = 1;
                    }
                }

                ItemStack toSet = null;
                if (base.startsWith("tpl:")) {
                    String tplName = base.substring(4);
                    toSet = plugin.getConfig().getItemStack("saved-items." + tplName);
                } else if (base.startsWith("mat:")) {
                    String matName = base.substring(4);
                    Material mat = Material.matchMaterial(matName);
                    if (mat != null) toSet = new ItemStack(mat);
                }

                if (toSet != null) {
                    toSet = toSet.clone();
                    toSet.setAmount(Math.max(1, Math.min(amount, toSet.getMaxStackSize())));
                    inv.setItem(GRID_SLOTS[idx], toSet);
                }
                idx++;
            }
        }
    }

    public void open(Player p) {
        p.openInventory(inv);
    }

    @Override
    public Inventory getInventory() {
        return inv;
    }

    @EventHandler
    public void onClick(InventoryClickEvent e) {
        if (!(e.getWhoClicked() instanceof Player p)) return;
        if (e.getInventory().getHolder() != this) return;

        int slot = e.getRawSlot();
        if (slot >= inv.getSize()) return;

        if (slot == RESULT_SLOT || slot == SAVE_SLOT || slot == CLEAR_SLOT || slot == CLOSE_SLOT) {
            e.setCancelled(true);
        }

        if (slot == SAVE_SLOT) {
            saveRecipe(p);
            return;
        }
        if (slot == CLEAR_SLOT) {
            for (int s : GRID_SLOTS) inv.setItem(s, null);
            p.sendMessage(ChatColor.YELLOW + "Crafting-Grid geleert.");
            return;
        }
        if (slot == CLOSE_SLOT) {
            p.closeInventory();
        }
    }

    private void saveRecipe(Player p) {
        String[][] grid = new String[3][3];
        boolean any = false;

        ConfigurationSection sec = plugin.getConfig().getConfigurationSection("saved-items");
        Map<String, ItemStack> templates = new HashMap<>();
        if (sec != null) {
            for (String key : sec.getKeys(false)) {
                ItemStack tpl = sec.getItemStack(key);
                if (tpl != null) templates.put(key, tpl);
            }
        }

        for (int index = 0; index < GRID_SLOTS.length; index++) {
            int slot = GRID_SLOTS[index];
            int row = index / 3;
            int col = index % 3;

            ItemStack it = inv.getItem(slot);
            if (it == null || it.getType() == Material.AIR) {
                grid[row][col] = null;
                continue;
            }

            int amount = it.getAmount();
            if (amount <= 0) amount = 1;

            String matchedTemplate = null;
            for (Map.Entry<String, ItemStack> entry : templates.entrySet()) {
                if (entry.getValue().isSimilar(it)) {
                    matchedTemplate = entry.getKey();
                    break;
                }
            }

            String base = (matchedTemplate != null)
                    ? "tpl:" + matchedTemplate
                    : "mat:" + it.getType().name();

            grid[row][col] = (amount > 1) ? base + "*" + amount : base;
            any = true;
        }

        if (!any) {
            p.sendMessage(ChatColor.RED + "Recipe has no ingredients.");
            return;
        }

        recipeManager.addOrUpdate(templateId, grid);
        p.sendMessage(ChatColor.GREEN + "Recipe for §e" + templateId + " §ahas been saved.");
    }

    @EventHandler
    public void onClose(InventoryCloseEvent e) {
        HumanEntity he = e.getPlayer();
        if (!(he instanceof Player)) return;
        if (e.getInventory().getHolder() != this) return;

        HandlerList.unregisterAll(this);
    }
}
