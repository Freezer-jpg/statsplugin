package de.deinname.statsplugin.loot;

import de.deinname.statsplugin.items.ItemStatKeys;
import de.deinname.statsplugin.lootbag.LootBagManager;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.EntityType;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;
import java.util.concurrent.ThreadLocalRandom;

public class LootTableManager {

    private final JavaPlugin plugin;
    private final ItemStatKeys itemKeys;
    private final LootBagManager lootBagManager;

    private final Map<String, LootTable> tables = new HashMap<>();
    private final Map<EntityType, String> mobTables = new HashMap<>();
    private final Map<String, String> customMobTables = new HashMap<>();

    public LootTableManager(JavaPlugin plugin, ItemStatKeys itemKeys) {
        this(plugin, itemKeys, null);
    }

    public LootTableManager(JavaPlugin plugin, ItemStatKeys itemKeys, LootBagManager lootBagManager) {
        this.plugin = plugin;
        this.itemKeys = itemKeys;
        this.lootBagManager = lootBagManager;
        reload();
    }

    public void reload() {
        tables.clear();
        mobTables.clear();
        customMobTables.clear();

        var cfg = plugin.getConfig();

        ConfigurationSection tblRoot = cfg.getConfigurationSection("loot.tables");
        if (tblRoot != null) {
            for (String name : tblRoot.getKeys(false)) {
                ConfigurationSection sec = tblRoot.getConfigurationSection(name);
                if (sec == null) {
                    continue;
                }

                int rolls = sec.getInt("rolls", 1);
                List<LootEntry> entries = new ArrayList<>();

                for (Map<?, ?> raw : sec.getMapList("entries")) {
                    String template = asString(raw.get("template"));
                    String lootbag = asString(raw.get("lootbag"));
                    int weight = asInt(raw.get("weight"), 1);
                    int min = asInt(raw.get("min"), 1);
                    int max = asInt(raw.get("max"), min);

                    LootEntryType type;
                    String id;
                    if (template != null && !template.isBlank()) {
                        type = LootEntryType.TEMPLATE;
                        id = template;
                    } else if (lootbag != null && !lootbag.isBlank()) {
                        type = LootEntryType.LOOTBAG;
                        id = lootbag;
                    } else {
                        continue;
                    }

                    if (weight <= 0) {
                        continue;
                    }
                    if (max < min) {
                        max = min;
                    }

                    entries.add(new LootEntry(type, id, weight, min, max));
                }

                if (!entries.isEmpty()) {
                    tables.put(name, new LootTable(name, rolls, entries));
                }
            }
        }

        ConfigurationSection mobSec = cfg.getConfigurationSection("loot.mobs");
        if (mobSec != null) {
            for (String key : mobSec.getKeys(false)) {
                String tableName = mobSec.getString(key);
                if (tableName == null || !tables.containsKey(tableName)) {
                    continue;
                }
                try {
                    EntityType type = EntityType.valueOf(key.toUpperCase(Locale.ROOT));
                    mobTables.put(type, tableName);
                } catch (IllegalArgumentException ignored) {
                    plugin.getLogger().warning("[Loot] Unknown EntityType in loot.mobs: " + key);
                }
            }
        }

        ConfigurationSection cmSec = cfg.getConfigurationSection("loot.custom_mobs");
        if (cmSec != null) {
            for (String mobId : cmSec.getKeys(false)) {
                String tableName = cmSec.getString(mobId);
                if (tableName == null || !tables.containsKey(tableName)) {
                    plugin.getLogger().warning("[Loot] loot.custom_mobs." + mobId + " points to missing table: " + tableName);
                    continue;
                }
                customMobTables.put(mobId, tableName);
            }
        }

        plugin.getLogger().info("[Loot] Loaded tables: " + tables.size()
                + ", vanilla mobs: " + mobTables.size()
                + ", custom mobs: " + customMobTables.size());
    }

    private String asString(Object o) {
        return (o instanceof String s && !s.isEmpty()) ? s : null;
    }

    private int asInt(Object o, int def) {
        if (o instanceof Number n) {
            return n.intValue();
        }
        try {
            return Integer.parseInt(String.valueOf(o));
        } catch (Exception e) {
            return def;
        }
    }

    public String getTableForVanilla(EntityType type) {
        return mobTables.get(type);
    }

    public String getTableForCustomMobId(String mobId) {
        if (mobId == null) {
            return null;
        }
        return customMobTables.get(mobId);
    }

    public List<ItemStack> generate(String tableName) {
        LootTable table = tables.get(tableName);
        if (table == null) {
            plugin.getLogger().warning("[Loot] Missing table: " + tableName);
            return List.of();
        }

        List<ItemStack> result = new ArrayList<>();
        ThreadLocalRandom rnd = ThreadLocalRandom.current();

        for (int roll = 0; roll < table.rolls(); roll++) {
            LootEntry entry = pickWeighted(table.entries(), rnd);
            if (entry == null) {
                continue;
            }

            int amount = randomBetween(entry.min(), entry.max(), rnd);
            for (int i = 0; i < amount; i++) {
                ItemStack generated = createEntryItem(entry);
                if (generated != null && !generated.getType().isAir()) {
                    result.add(generated);
                }
            }
        }

        return result;
    }

    private ItemStack createEntryItem(LootEntry entry) {
        if (entry.type() == LootEntryType.TEMPLATE) {
            ItemStack base = plugin.getConfig().getItemStack("saved-items." + entry.id());
            if (base == null || base.getType().isAir()) {
                plugin.getLogger().warning("[Loot] Missing template saved-items." + entry.id());
                return null;
            }

            ItemStack one = base.clone();
            one.setAmount(1);
            return rollItem(one);
        }

        if (lootBagManager == null) {
            plugin.getLogger().warning("[Loot] Tried to generate lootbag '" + entry.id() + "' without LootBagManager.");
            return null;
        }

        ItemStack bag = lootBagManager.createBagItem(entry.id());
        if (bag == null) {
            plugin.getLogger().warning("[Loot] Missing lootbag id: " + entry.id());
        }
        return bag;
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

    private int randomBetween(int min, int max, Random rnd) {
        if (max <= min) {
            return min;
        }
        return min + rnd.nextInt(max - min + 1);
    }

    private LootEntry pickWeighted(List<LootEntry> entries, Random rnd) {
        int total = entries.stream().mapToInt(LootEntry::weight).sum();
        if (total <= 0) {
            return null;
        }
        int r = rnd.nextInt(total);
        int acc = 0;
        for (LootEntry entry : entries) {
            acc += entry.weight();
            if (r < acc) {
                return entry;
            }
        }
        return entries.get(entries.size() - 1);
    }

    public record LootEntry(LootEntryType type, String id, int weight, int min, int max) {}
    public record LootTable(String name, int rolls, List<LootEntry> entries) {}

    public enum LootEntryType {
        TEMPLATE,
        LOOTBAG
    }
}
