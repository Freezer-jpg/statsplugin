package de.deinname.statsplugin.items;

import de.deinname.statsplugin.core.PluginKeys;
import org.bukkit.NamespacedKey;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ThreadLocalRandom;

public final class ItemStatRoller {
    private ItemStatRoller() {}

    public static ItemStack rollIfNeeded(JavaPlugin plugin, ItemStack item, ItemStatKeys keys) {
        return rollIfNeeded(plugin, item, keys, 0.0);
    }

    public static ItemStack rollIfNeeded(JavaPlugin plugin, ItemStack item,
                                         ItemStatKeys keys, double luckBonus) {
        long started = System.nanoTime();
        String templateId = null;
        try {
            if (item == null || item.getType().isAir()) return item;
            ItemMeta meta = item.getItemMeta();
            if (meta == null) return item;

            PersistentDataContainer pdc = meta.getPersistentDataContainer();
            templateId = pdc.get(new PluginKeys(plugin).ITEM_TEMPLATE_ID, PersistentDataType.STRING);
            if (templateId == null || templateId.isBlank()) return item;

            NamespacedKey rolledKey = new NamespacedKey(plugin, "item_stats_rolled");
            if (pdc.has(rolledKey, PersistentDataType.BYTE)
                    || pdc.has(keys.STAT_RANGE_INFO, PersistentDataType.STRING)) {
                return item;
            }

            String rawRanges = pdc.get(keys.STAT_RANGES, PersistentDataType.STRING);
            if (rawRanges == null || rawRanges.isBlank()) return item;
            Map<String, double[]> ranges = ItemStatRangeUtil.parse(rawRanges);
            if (ranges.isEmpty()) {
                pdc.remove(keys.STAT_RANGES);
                pdc.set(rolledKey, PersistentDataType.BYTE, (byte) 1);
                item.setItemMeta(meta);
                return item;
            }

            double luckFactor = Math.min(Math.max(0, luckBonus) / 200.0, 0.5);
            for (Map.Entry<String, double[]> entry : ranges.entrySet()) {
                NamespacedKey statKey = resolveStatKey(entry.getKey(), keys);
                if (statKey == null) continue;
                double[] range = entry.getValue();
                double rolled = smartRound(rollWithLuck(range[0], range[1], luckFactor));
                pdc.set(statKey, PersistentDataType.DOUBLE, rolled);
            }

            pdc.set(keys.STAT_RANGE_INFO, PersistentDataType.STRING, rawRanges);
            pdc.remove(keys.STAT_RANGES);
            pdc.set(rolledKey, PersistentDataType.BYTE, (byte) 1);
            item.setItemMeta(meta);
            ItemStatLore.updateLore(plugin, item, keys);
            return item;
        } finally {
            long elapsedMs = (System.nanoTime() - started) / 1_000_000L;
            if (elapsedMs > 50) {
                plugin.getLogger().warning("Item stat rolling took " + elapsedMs
                        + "ms for template " + (templateId == null ? "unknown" : templateId) + ".");
            }
        }
    }

    private static double rollWithLuck(double min, double max, double luckFactor) {
        if (Math.abs(min - max) < 1e-9) return min;
        double baseRoll = ThreadLocalRandom.current().nextDouble(min, max);
        return Math.min(baseRoll + (max - baseRoll) * luckFactor, max);
    }

    private static double smartRound(double value) {
        if (Math.abs(value - Math.rint(value)) < 1e-9) return Math.rint(value);
        return Math.round(value * 10.0) / 10.0;
    }

    private static NamespacedKey resolveStatKey(String name, ItemStatKeys keys) {
        return switch (name.toLowerCase(Locale.ROOT).replace("_", "")) {
            case "damage" -> keys.DAMAGE;
            case "critchance" -> keys.CRIT_CHANCE;
            case "critdamage" -> keys.CRIT_DAMAGE;
            case "health" -> keys.HEALTH;
            case "armor" -> keys.ARMOR;
            case "range" -> keys.RANGE;
            case "manamax" -> keys.MANA_MAX;
            case "manaregen" -> keys.MANA_REGEN;
            case "healthregen" -> keys.HEALTH_REGEN;
            case "attackspeed" -> keys.ATTACKSPEED;
            case "speed" -> keys.SPEED;
            case "strength" -> keys.STRENGTH;
            case "dexterity" -> keys.DEXTERITY;
            case "intelligence" -> keys.INTELLIGENCE;
            case "wisdom" -> keys.WISDOM;
            case "blockchance" -> keys.BLOCK_CHANCE;
            case "luck" -> keys.LUCK;
            case "miningpower" -> keys.MINING_POWER;
            case "breakingpower" -> keys.BREAKING_POWER;
            case "miningspeed" -> keys.MINING_SPEED;
            case "miningluck" -> keys.MINING_LUCK;
            case "foragingpower" -> keys.FORAGING_POWER;
            case "foragingspeed" -> keys.FORAGING_SPEED;
            case "foragingfortune" -> keys.FORAGING_FORTUNE;
            default -> null;
        };
    }
}
