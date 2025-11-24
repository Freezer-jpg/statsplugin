package de.deinname.statsplugin.lootbag;

import de.deinname.statsplugin.items.ItemStatKeys;
import de.deinname.statsplugin.core.PluginKeys;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Material;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.concurrent.ThreadLocalRandom;

public final class LootBagManager {

    private final JavaPlugin plugin;
    private final ItemStatKeys itemKeys;
    private final PluginKeys pluginKeys;
    private final Map<String, LootBagDefinition> bags = new HashMap<>();

    public LootBagManager(JavaPlugin plugin, ItemStatKeys itemKeys, PluginKeys pluginKeys) {
        this.plugin = plugin;
        this.itemKeys = itemKeys;
        this.pluginKeys = pluginKeys;
        reload();
    }

    public void reload() {
        bags.clear();

        ConfigurationSection root = plugin.getConfig().getConfigurationSection("lootbags.bags");
        if (root == null) {
            plugin.getLogger().info("[LootBags] No lootbags.bags section found.");
            return;
        }

        for (String rawId : root.getKeys(false)) {
            ConfigurationSection sec = root.getConfigurationSection(rawId);
            if (sec == null) {
                continue;
            }

            String bagId = normalize(rawId);
            Material material = parseMaterial(sec.getString("material"), Material.CHEST);
            String name = sec.getString("name", "&6Lootbag");
            List<String> lore = new ArrayList<>(sec.getStringList("lore"));
            Integer customModelData = sec.contains("custom-model-data") ? sec.getInt("custom-model-data") : null;
            int inventorySize = clampInventorySize(sec.getInt("inventory.size", 27));
            String inventoryTitle = sec.getString("inventory.title", name);

            List<LootBagEntry> entries = new ArrayList<>();
            for (Map<?, ?> rawEntry : sec.getMapList("entries")) {
                String templateId = asString(rawEntry.get("template"));
                double chance = asDouble(rawEntry.get("chance"), 100.0D);
                int min = asInt(rawEntry.get("min"), 1);
                int max = asInt(rawEntry.get("max"), min);

                if (templateId == null || templateId.isBlank()) {
                    plugin.getLogger().warning("[LootBags] Bag '" + rawId + "' has an entry without template.");
                    continue;
                }
                if (chance <= 0.0D) {
                    continue;
                }
                if (max < min) {
                    max = min;
                }

                entries.add(new LootBagEntry(templateId, chance, min, max));
            }

            bags.put(bagId, new LootBagDefinition(bagId, material, name, lore, customModelData, inventorySize, inventoryTitle, entries));
        }

        plugin.getLogger().info("[LootBags] Loaded bags: " + bags.size());
    }

    public Set<String> getBagIds() {
        return new TreeSet<>(bags.keySet());
    }

    public boolean hasBag(String bagId) {
        return bags.containsKey(normalize(bagId));
    }

    public boolean isLootBag(ItemStack item) {
        return getBagId(item) != null;
    }

    public String getBagId(ItemStack item) {
        if (item == null || item.getType().isAir() || !item.hasItemMeta()) {
            return null;
        }

        ItemMeta meta = item.getItemMeta();
        if (meta == null) {
            return null;
        }

        String bagId = meta.getPersistentDataContainer().get(pluginKeys.LOOTBAG_ID, PersistentDataType.STRING);
        if (bagId == null) {
            return null;
        }

        bagId = normalize(bagId);
        return bags.containsKey(bagId) ? bagId : null;
    }

    public ItemStack createBagItem(String bagId) {
        return createBagItem(bagId, 1);
    }

    public ItemStack createBagItem(String bagId, int amount) {
        LootBagDefinition def = bags.get(normalize(bagId));
        if (def == null) {
            return null;
        }

        int stackAmount = Math.max(1, Math.min(amount, def.material().getMaxStackSize()));
        ItemStack item = new ItemStack(def.material(), stackAmount);
        ItemMeta meta = item.getItemMeta();
        if (meta == null) {
            return item;
        }

        meta.setDisplayName(colorize(def.name()));

        List<String> sourceLore = def.lore().isEmpty() ? List.of("&7Right click to open.") : def.lore();
        List<String> coloredLore = new ArrayList<>();
        for (String line : sourceLore) {
            coloredLore.add(colorize(line));
        }
        meta.setLore(coloredLore);

        if (def.customModelData() != null) {
            meta.setCustomModelData(def.customModelData());
        }

        meta.getPersistentDataContainer().set(pluginKeys.LOOTBAG_ID, PersistentDataType.STRING, def.id());
        item.setItemMeta(meta);
        return item;
    }

    public List<ItemStack> createBagStacks(String bagId, int amount) {
        LootBagDefinition def = bags.get(normalize(bagId));
        if (def == null) {
            return List.of();
        }

        int remaining = Math.max(1, amount);
        int maxStack = Math.max(1, def.material().getMaxStackSize());
        List<ItemStack> stacks = new ArrayList<>();

        while (remaining > 0) {
            int stackAmount = Math.min(remaining, maxStack);
            ItemStack stack = createBagItem(def.id(), stackAmount);
            if (stack != null) {
                stacks.add(stack);
            }
            remaining -= stackAmount;
        }

        return stacks;
    }

    public boolean openBag(Player player, EquipmentSlot hand, ItemStack stackInHand) {
        String bagId = getBagId(stackInHand);
        if (bagId == null) {
            return false;
        }

        LootBagDefinition def = bags.get(bagId);
        if (def == null) {
            player.sendMessage("\u00A7cThis lootbag no longer exists in the config.");
            return false;
        }

        Inventory inventory = createInventory(def);
        consumeOne(player, hand, stackInHand);
        player.openInventory(inventory);
        return true;
    }

    public ItemStack resolveQuestReward(String questId) {
        ConfigurationSection sec = plugin.getConfig().getConfigurationSection("quest-rewards." + questId);
        if (sec != null) {
            int amount = Math.max(1, sec.getInt("amount", 1));

            String lootbagId = sec.getString("lootbag");
            if (lootbagId != null && !lootbagId.isBlank()) {
                ItemStack bag = createBagItem(lootbagId, amount);
                if (bag != null) {
                    return bag;
                }
                plugin.getLogger().warning("[LootBags] Unknown quest reward bag: " + lootbagId + " for quest " + questId);
            }

            String templateId = sec.getString("template");
            if (templateId != null && !templateId.isBlank()) {
                ItemStack reward = plugin.getConfig().getItemStack("saved-items." + templateId);
                if (reward != null && !reward.getType().isAir()) {
                    ItemStack clone = reward.clone();
                    clone.setAmount(Math.max(1, Math.min(amount, clone.getMaxStackSize())));
                    return clone;
                }
                plugin.getLogger().warning("[LootBags] Unknown quest reward template: " + templateId + " for quest " + questId);
            }
        }

        ItemStack fallback = plugin.getConfig().getItemStack("saved-items.boar_quest_reward");
        return fallback == null ? null : fallback.clone();
    }

    private Inventory createInventory(LootBagDefinition def) {
        Inventory inv = Bukkit.createInventory(
                new LootBagHolder(def.id()),
                def.inventorySize(),
                colorize(def.inventoryTitle())
        );

        List<ItemStack> contents = generateContents(def);
        if (contents.isEmpty()) {
            return inv;
        }

        List<Integer> slots = new ArrayList<>();
        for (int i = 0; i < inv.getSize(); i++) {
            slots.add(i);
        }
        Collections.shuffle(slots, ThreadLocalRandom.current());

        int slotIndex = 0;
        for (ItemStack item : contents) {
            if (item == null || item.getType().isAir()) {
                continue;
            }

            if (slotIndex < slots.size()) {
                inv.setItem(slots.get(slotIndex++), item);
            } else {
                inv.addItem(item);
            }
        }

        return inv;
    }

    private List<ItemStack> generateContents(LootBagDefinition def) {
        List<ItemStack> result = new ArrayList<>();
        ThreadLocalRandom random = ThreadLocalRandom.current();

        for (LootBagEntry entry : def.entries()) {
            if (random.nextDouble(100.0D) > entry.chance()) {
                continue;
            }

            ItemStack base = plugin.getConfig().getItemStack("saved-items." + entry.templateId());
            if (base == null || base.getType().isAir()) {
                plugin.getLogger().warning("[LootBags] Missing template saved-items." + entry.templateId() + " in bag " + def.id());
                continue;
            }

            int amount = randomBetween(entry.min(), entry.max(), random);
            for (int i = 0; i < amount; i++) {
                ItemStack one = base.clone();
                one.setAmount(1);
                result.add(rollItem(one));
            }
        }

        return result;
    }

    private ItemStack rollItem(ItemStack item) {
        try {
            Class<?> rollerClass = Class.forName("de.deinname.statsplugin.items.ItemStatRoller");
            return (ItemStack) rollerClass
                    .getMethod("rollIfNeeded", JavaPlugin.class, ItemStack.class, ItemStatKeys.class)
                    .invoke(null, plugin, item, itemKeys);
        } catch (Exception ex) {
            return item;
        }
    }

    private void consumeOne(Player player, EquipmentSlot hand, ItemStack stackInHand) {
        ItemStack updated = stackInHand.clone();
        updated.setAmount(stackInHand.getAmount() - 1);

        if (updated.getAmount() <= 0) {
            updated = new ItemStack(Material.AIR);
        }

        if (hand == EquipmentSlot.OFF_HAND) {
            player.getInventory().setItemInOffHand(updated);
        } else {
            player.getInventory().setItemInMainHand(updated);
        }
    }

    private static String colorize(String raw) {
        return ChatColor.translateAlternateColorCodes('&', raw);
    }

    private static int clampInventorySize(int size) {
        int clamped = Math.max(9, Math.min(54, size));
        int remainder = clamped % 9;
        return remainder == 0 ? clamped : clamped + (9 - remainder);
    }

    private static Material parseMaterial(String raw, Material fallback) {
        if (raw == null || raw.isBlank()) {
            return fallback;
        }
        try {
            return Material.valueOf(raw.toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException ignored) {
            return fallback;
        }
    }

    private static String asString(Object value) {
        if (value instanceof String text && !text.isBlank()) {
            return text;
        }
        return null;
    }

    private static int asInt(Object value, int fallback) {
        if (value instanceof Number number) {
            return number.intValue();
        }
        try {
            return Integer.parseInt(String.valueOf(value));
        } catch (Exception ignored) {
            return fallback;
        }
    }

    private static double asDouble(Object value, double fallback) {
        if (value instanceof Number number) {
            return number.doubleValue();
        }
        try {
            return Double.parseDouble(String.valueOf(value));
        } catch (Exception ignored) {
            return fallback;
        }
    }

    private static int randomBetween(int min, int max, ThreadLocalRandom random) {
        if (max <= min) {
            return min;
        }
        return min + random.nextInt(max - min + 1);
    }

    private static String normalize(String id) {
        return id.toLowerCase(Locale.ROOT);
    }

    private record LootBagDefinition(
            String id,
            Material material,
            String name,
            List<String> lore,
            Integer customModelData,
            int inventorySize,
            String inventoryTitle,
            List<LootBagEntry> entries
    ) {}

    private record LootBagEntry(String templateId, double chance, int min, int max) {}
}
