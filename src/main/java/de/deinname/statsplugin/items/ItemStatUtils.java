package de.deinname.statsplugin.items;

import org.bukkit.NamespacedKey;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;

public final class ItemStatUtils {
    private ItemStatUtils(){}

    public static ItemStats read(ItemStack is, ItemStatKeys keys){
        if (is == null || is.getType().isAir() || !is.hasItemMeta()) return ItemStats.zero();
        ItemMeta meta = is.getItemMeta();
        PersistentDataContainer pdc = meta.getPersistentDataContainer();

        double dmg     = get(pdc, keys.DAMAGE);
        double cc      = get(pdc, keys.CRIT_CHANCE);
        double cd      = get(pdc, keys.CRIT_DAMAGE);
        double hp      = get(pdc, keys.HEALTH);
        double armor   = get(pdc, keys.ARMOR);
        double range   = get(pdc, keys.RANGE);
        double manaMax = get(pdc, keys.MANA_MAX);
        double manaReg = get(pdc, keys.MANA_REGEN);
        double hpr     = get(pdc, keys.HEALTH_REGEN);
        double as_     = get(pdc, keys.ATTACKSPEED);
        double sp      = get(pdc, keys.SPEED);
        double str     = get(pdc, keys.STRENGTH);
        double dex     = get(pdc, keys.DEXTERITY);
        double intel   = get(pdc, keys.INTELLIGENCE);
        double wis     = get(pdc, keys.WISDOM);
        double block   = get(pdc, keys.BLOCK_CHANCE);
        double luck    = get(pdc, keys.LUCK);

        return new ItemStats(dmg, cc, cd, hp, armor, range, manaMax, manaReg, hpr, as_, sp, str, dex, intel, wis, block, luck);
    }

    /** Liest das Weapon-Scaling-Tag (comma-separated attribute names) */
    public static String readWeaponScaling(ItemStack is, ItemStatKeys keys) {
        if (is == null || !is.hasItemMeta()) return null;
        return is.getItemMeta().getPersistentDataContainer().get(keys.WEAPON_SCALING, PersistentDataType.STRING);
    }

    /** Schreibt (oder entfernt) das Weapon-Scaling-Tag */
    public static void writeWeaponScaling(ItemStack is, ItemStatKeys keys, String scalingCsv) {
        if (is == null || is.getType().isAir()) return;
        ItemMeta meta = is.getItemMeta();
        if (scalingCsv == null || scalingCsv.isBlank()) {
            meta.getPersistentDataContainer().remove(keys.WEAPON_SCALING);
        } else {
            meta.getPersistentDataContainer().set(keys.WEAPON_SCALING, PersistentDataType.STRING, scalingCsv);
        }
        is.setItemMeta(meta);
    }

    /**
     * Berechnet den effektiven Waffen-Schaden:
     *   weaponBaseDamage + sum(playerAttribute) für jede skalierte Eigenschaft
     */
    public static double getEffectiveWeaponDamage(ItemStack weapon, ItemStatKeys keys, de.deinname.statsplugin.PlayerStats player) {
        if (weapon == null || weapon.getType().isAir() || !weapon.hasItemMeta()) return 0;
        double base = get(weapon.getItemMeta().getPersistentDataContainer(), keys.DAMAGE);
        String scaling = readWeaponScaling(weapon, keys);
        if (scaling == null || scaling.isBlank()) return base;

        double bonus = 0;
        for (String attr : scaling.split(",")) {
            bonus += switch (attr.trim().toLowerCase()) {
                case "strength"     -> player.getStrength();
                case "dexterity"    -> player.getDexterity();
                case "intelligence" -> player.getIntelligence();
                case "wisdom"       -> player.getWisdom();
                default             -> 0;
            };
        }
        return base + bonus;
    }

    public static void writeStat(ItemStack is, NamespacedKey key, double value){
        if (is == null || is.getType().isAir()) return;
        ItemMeta meta = is.getItemMeta();
        meta.getPersistentDataContainer().set(key, PersistentDataType.DOUBLE, value);
        is.setItemMeta(meta);
    }

    public static double readStat(ItemStack item, NamespacedKey key) {
        if (item == null || item.getType().isAir() || !item.hasItemMeta()) return 0.0;
        return get(item.getItemMeta().getPersistentDataContainer(), key);
    }

    public static double readBreakingPower(ItemStack item, ItemStatKeys keys) {
        double value = readStat(item, keys.BREAKING_POWER);
        return value != 0 ? value : readStat(item, keys.MINING_POWER);
    }

    public static void writeAbility(ItemStack is, ItemStatKeys keys, String abilityName){
        if (is == null || is.getType().isAir()) return;
        ItemMeta meta = is.getItemMeta();
        PersistentDataContainer pdc = meta.getPersistentDataContainer();
        if (abilityName == null || abilityName.isEmpty()) {
            pdc.remove(keys.ABILITY);
        } else {
            pdc.set(keys.ABILITY, PersistentDataType.STRING, abilityName);
        }
        is.setItemMeta(meta);
    }

    public static String readAbility(ItemStack is, ItemStatKeys keys){
        if (is == null || !is.hasItemMeta()) return null;
        return is.getItemMeta().getPersistentDataContainer().get(keys.ABILITY, PersistentDataType.STRING);
    }

    // ---------------- Required level ----------------

    public static Integer readRequiredLevel(ItemStack is, ItemStatKeys keys) {
        if (is == null || is.getType().isAir() || !is.hasItemMeta()) return null;
        return is.getItemMeta().getPersistentDataContainer().get(keys.REQUIRED_LEVEL, PersistentDataType.INTEGER);
    }

    public static void writeRequiredLevel(ItemStack is, ItemStatKeys keys, Integer level) {
        if (is == null || is.getType().isAir()) return;
        ItemMeta meta = is.getItemMeta();
        if (level == null || level <= 0) {
            meta.getPersistentDataContainer().remove(keys.REQUIRED_LEVEL);
        } else {
            meta.getPersistentDataContainer().set(keys.REQUIRED_LEVEL, PersistentDataType.INTEGER, level);
        }
        is.setItemMeta(meta);
    }

    private static double get(PersistentDataContainer pdc, NamespacedKey k){
        Double v = pdc.get(k, PersistentDataType.DOUBLE);
        return v == null ? 0.0 : v;
    }
}
