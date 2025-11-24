package de.deinname.statsplugin.items;

import de.deinname.statsplugin.abilities.AbilityLore;
import net.kyori.adventure.key.Key;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextColor;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.NamespacedKey;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.*;

public final class ItemStatLore {

    private ItemStatLore() {}

    private static final Key FONT_ICONS = Key.key("minecraft:icons");

    // Glyphs aus deinem Resourcepack
    private static final String ICON_DAMAGE      = "\uE001";
    private static final String ICON_CRITCHANCE  = "\uE002";
    private static final String ICON_CRITDAMAGE  = "\uE003";
    private static final String ICON_ATTACKSPEED = "\uE004";
    private static final String ICON_RANGE       = "\uE005";
    private static final String ICON_HEALTH      = "\uE006";
    private static final String ICON_HEALTHREGEN = "\uE007";
    private static final String ICON_ARMOR       = "\uE008";
    private static final String ICON_MANA        = "\uE009";
    private static final String ICON_MANAREGEN   = "\uE010";
    private static final String ICON_SPEED       = "\uE011";

    // PDC Keys (gleich wie im ItemAdminCommand)
    private static NamespacedKey KEY_RARITY(JavaPlugin plugin) { return new NamespacedKey(plugin, "rarity_hex_or_name"); }
    private static NamespacedKey KEY_CUSTOM_LORE(JavaPlugin plugin) { return new NamespacedKey(plugin, "custom_lore_lines"); }

    /**
     * Baut Lore im gleichen Style wie deine /itemadmin Anzeige:
     * - Icons (minecraft:icons font)
     * - Farben aus config.yml (lore_colors.*)
     * - Range Anzeige:
     *   Template (STAT_RANGES): +min–max
     *   Gerollt (STAT_RANGE_INFO): +value (min–max) in grau
     */
    public static void updateLore(JavaPlugin plugin, ItemStack is, ItemStatKeys keys) {
        if (is == null || !is.hasItemMeta()) return;

        ItemMeta meta = is.getItemMeta();

        // Vanilla-Attribute verstecken
        meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES);
        meta.setAttributeModifiers(null);

        // Stats einlesen
        ItemStats s = ItemStatUtils.read(is, keys);

        // Range-Map laden
        String rawRange = meta.getPersistentDataContainer().get(keys.STAT_RANGES, PersistentDataType.STRING);
        boolean isTemplate = rawRange != null && !rawRange.isBlank();
        if (!isTemplate) {
            rawRange = meta.getPersistentDataContainer().get(keys.STAT_RANGE_INFO, PersistentDataType.STRING);
        }
        Map<String, double[]> ranges = ItemStatRangeUtil.parse(rawRange);

        // Farben aus Config
        TextColor colDamage      = loreColor(plugin, "damage",      "#FF5555");
        TextColor colCritChance  = loreColor(plugin, "critchance",  "#FFFF55");
        TextColor colCritDamage  = loreColor(plugin, "critdamage",  "#FFAA00");
        TextColor colHealth      = loreColor(plugin, "health",      "#FF5555");
        TextColor colArmor       = loreColor(plugin, "armor",       "#AAAAAA");
        TextColor colRange       = loreColor(plugin, "range",       "#00AAAA");
        TextColor colMana        = loreColor(plugin, "mana",        "#55FFFF");
        TextColor colManaRegen   = loreColor(plugin, "manaregen",   "#55FFFF");
        TextColor colHealthRegen = loreColor(plugin, "healthregen", "#FF5555");
        TextColor colAttackspeed = loreColor(plugin, "attackspeed", "#FF55FF");
        TextColor colSpeed       = loreColor(plugin, "speed",       "#FFFFFF");
        TextColor colCustom      = loreColor(plugin, "custom",      "#BFBFBF");
        TextColor colStrength    = loreColor(plugin, "strength",    "#FF4500");
        TextColor colDexterity   = loreColor(plugin, "dexterity",   "#00FF7F");
        TextColor colIntelligence= loreColor(plugin, "intelligence","#9370DB");
        TextColor colWisdom      = loreColor(plugin, "wisdom",      "#FFD700");
        TextColor colBlockChance = loreColor(plugin, "blockchance", "#B0C4DE");
        TextColor colLuck        = loreColor(plugin, "luck",        "#7CFC00");

        // 1) Stats-Lore bauen (mit Icons)
        List<Component> lore = new ArrayList<>();

        // Weapon Scaling at top
        String weaponScaling = ItemStatUtils.readWeaponScaling(is, keys);
        if (weaponScaling != null && !weaponScaling.isBlank()) {
            String scalingDisplay = weaponScaling.replace(",", " + ");
            lore.add(Component.text("⚔ Scales with: ")
                    .color(TextColor.fromHexString("#FFD166"))
                    .decoration(TextDecoration.ITALIC, false)
                    .append(Component.text(scalingDisplay)
                            .color(TextColor.fromHexString("#FFFF55"))
                            .decoration(TextDecoration.ITALIC, false)));
        }

        Integer reqLvl = ItemStatUtils.readRequiredLevel(is, keys);
        if (reqLvl != null && reqLvl > 0) {
            lore.add(Component.text("✦ Requires Level: ")
                    .color(TextColor.fromHexString("#FF5555"))
                    .decoration(TextDecoration.ITALIC, false)
                    .append(Component.text(reqLvl)
                            .color(TextColor.fromHexString("#FFD166"))
                            .decoration(TextDecoration.ITALIC, false)));
        }
        double effectiveBreakingPower = ItemStatUtils.readBreakingPower(is, keys);
        double miningSpeed = ItemStatUtils.readStat(is, keys.MINING_SPEED);
        double miningLuck = ItemStatUtils.readStat(is, keys.MINING_LUCK);
        if (plugin.getConfig().getBoolean("debug.itemStats", false)
                && (effectiveBreakingPower != 0 || miningSpeed != 0 || miningLuck != 0)) {
            plugin.getLogger().info("[ItemStats] material=" + is.getType()
                    + " breakingPower=" + effectiveBreakingPower
                    + " miningSpeed=" + miningSpeed + " miningLuck=" + miningLuck);
        }
        addMiningStatLine(lore, "breakingpower", effectiveBreakingPower, ranges, isTemplate,
                "⛏", "#55FFFF", "Breaking Power", 1.0, "");
        addMiningStatLine(lore, "miningspeed", miningSpeed, ranges, isTemplate,
                "⚡", "#FFFF55", "Mining Speed", 100.0, "%");
        addMiningStatLine(lore, "miningluck", miningLuck, ranges, isTemplate,
                "☘", "#55FF55", "Mining Luck", 1.0, "");
        addMiningStatLine(lore, "foragingpower", ItemStatUtils.readStat(is, keys.FORAGING_POWER), ranges, isTemplate,
                "🪓", "#FFAA00", "Foraging Power", 1.0, "");
        addMiningStatLine(lore, "foragingspeed", ItemStatUtils.readStat(is, keys.FORAGING_SPEED), ranges, isTemplate,
                "⚡", "#FFFF55", "Foraging Speed", 100.0, "%");
        addMiningStatLine(lore, "foragingfortune", ItemStatUtils.readStat(is, keys.FORAGING_FORTUNE), ranges, isTemplate,
                "☘", "#55FF55", "Foraging Fortune", 1.0, "");

        addFancyStatLine(lore, "damage",       s.damage(),       ranges, isTemplate, ICON_DAMAGE,      colDamage,       "Damage",        NamedTextColor.GRAY, NamedTextColor.BLUE, "");
        addFancyStatLine(lore, "critchance",   s.critChance(),   ranges, isTemplate, ICON_CRITCHANCE,  colCritChance,   "Crit Chance",   NamedTextColor.GRAY, NamedTextColor.BLUE, "%");
        addFancyStatLine(lore, "critdamage",   s.critDamage(),   ranges, isTemplate, ICON_CRITDAMAGE,  colCritDamage,   "Crit Damage",   NamedTextColor.GRAY, NamedTextColor.BLUE, "%");
        addFancyStatLine(lore, "attackspeed",  s.attackspeed(),  ranges, isTemplate, ICON_ATTACKSPEED, colAttackspeed,  "Attackspeed",   NamedTextColor.GRAY, NamedTextColor.BLUE, "");
        addFancyStatLine(lore, "range",        s.range(),        ranges, isTemplate, ICON_RANGE,       colRange,        "Reach",         NamedTextColor.GRAY, NamedTextColor.BLUE, "");

        addFancyStatLine(lore, "health",       s.health(),       ranges, isTemplate, ICON_HEALTH,      colHealth,       "Health",        NamedTextColor.GRAY, NamedTextColor.BLUE, "");
        addFancyStatLine(lore, "healthregen",  s.healthRegen(),  ranges, isTemplate, ICON_HEALTHREGEN, colHealthRegen,  "Health Regen",  NamedTextColor.GRAY, NamedTextColor.BLUE, "/s");
        addFancyStatLine(lore, "armor",        s.armor(),        ranges, isTemplate, ICON_ARMOR,       colArmor,        "Armor",         NamedTextColor.GRAY, NamedTextColor.BLUE, "");

        addFancyStatLine(lore, "manamax",      s.manaMax(),      ranges, isTemplate, ICON_MANA,        colMana,         "Mana",          NamedTextColor.GRAY, NamedTextColor.BLUE, "");
        addFancyStatLine(lore, "manaregen",    s.manaRegen(),    ranges, isTemplate, ICON_MANAREGEN,   colManaRegen,    "Mana Regen",    NamedTextColor.GRAY, NamedTextColor.BLUE, "/s");

        addFancyStatLine(lore, "speed",        s.speed(),        ranges, isTemplate, ICON_SPEED,       colSpeed,        "Speed",         NamedTextColor.GRAY, NamedTextColor.BLUE, "");
        addFancyStatLine(lore, "strength",     s.strength(),     ranges, isTemplate, ICON_DAMAGE,      colStrength,     "Strength",      NamedTextColor.GRAY, NamedTextColor.BLUE, "");
        addFancyStatLine(lore, "dexterity",    s.dexterity(),    ranges, isTemplate, ICON_ATTACKSPEED, colDexterity,    "Dexterity",     NamedTextColor.GRAY, NamedTextColor.BLUE, "");
        addFancyStatLine(lore, "intelligence", s.intelligence(), ranges, isTemplate, ICON_MANA,        colIntelligence, "Intelligence",  NamedTextColor.GRAY, NamedTextColor.BLUE, "");
        addFancyStatLine(lore, "wisdom",       s.wisdom(),       ranges, isTemplate, ICON_MANAREGEN,   colWisdom,       "Wisdom",        NamedTextColor.GRAY, NamedTextColor.BLUE, "");
        addFancyStatLine(lore, "blockchance",  s.blockChance(),  ranges, isTemplate, ICON_ARMOR,       colBlockChance,  "Block Chance",  NamedTextColor.GRAY, NamedTextColor.BLUE, "%");
        addFancyStatLine(lore, "luck",         s.luck(),         ranges, isTemplate, ICON_CRITCHANCE,  colLuck,         "Luck",          NamedTextColor.GRAY, NamedTextColor.BLUE, "");

        // 2) Name-Farbe (Rarity/Hex) anwenden
        TextColor nameColor = resolveStoredColor(plugin, meta.getPersistentDataContainer());
        if (nameColor != null) {
            String plainName = meta.hasDisplayName()
                    ? PlainTextComponentSerializer.plainText().serialize(meta.displayName())
                    : is.getType().name();
            meta.displayName(Component.text(plainName, nameColor)
                    .decoration(TextDecoration.ITALIC, false));
        }

        // Erstmal nur Stats setzen
        meta.lore(lore);
        is.setItemMeta(meta);

        // 3) Ability-Lore anhängen
        AbilityLore.appendAbilityLore(plugin, is, keys);

        // 4) Custom-Lore ganz unten anhängen
        List<String> customLines = readCustomLore(plugin, meta.getPersistentDataContainer());
        if (!customLines.isEmpty()) {
            meta = is.getItemMeta();
            List<Component> finalLore = meta != null && meta.hasLore()
                    ? new ArrayList<>(Objects.requireNonNull(meta.lore()))
                    : new ArrayList<>();

            finalLore.add(Component.text("").decoration(TextDecoration.ITALIC, false));

            for (String line : customLines) {
                finalLore.add(Component.text(line)
                        .color(colCustom)
                        .decoration(TextDecoration.ITALIC, false));
            }

            if (meta != null) {
                meta.lore(finalLore);
                is.setItemMeta(meta);
            }
        }
    }

    private static void addFancyStatLine(
            List<Component> lore,
            String rangeKey,
            double value,
            Map<String, double[]> ranges,
            boolean isTemplate,
            String iconGlyph,
            TextColor iconColor,
            String statName,
            TextColor nameColor,
            TextColor valueColor,
            String suffix
    ) {
        double[] mm = ranges.get(rangeKey);
        boolean hasRange = mm != null;
        boolean hasValue = Math.abs(value) >= 1e-9;


        if (isTemplate) {
            // Template: Range-Stats als Range anzeigen, alle anderen ganz normal anzeigen
            if (hasRange) {
                Component line = Component.text()
                        .append(icon(iconGlyph, iconColor))
                        .append(Component.text(" ").decoration(TextDecoration.ITALIC, false))
                        .append(Component.text(statName + ": ")
                                .color(nameColor)
                                .decoration(TextDecoration.ITALIC, false))
                        .append(Component.text("+" + fmt(mm[0]) + "–" + fmt(mm[1]) + suffix)
                                .color(valueColor)
                                .decoration(TextDecoration.ITALIC, false))
                        .build();
                lore.add(line);
                return;
            }

            // kein Range gesetzt -> normalen Wert anzeigen (damit z.B. Speed nicht verschwindet)
            if (!hasValue) return;

            Component line = Component.text()
                    .append(icon(iconGlyph, iconColor))
                    .append(Component.text(" ").decoration(TextDecoration.ITALIC, false))
                    .append(Component.text(statName + ": ")
                            .color(nameColor)
                            .decoration(TextDecoration.ITALIC, false))
                    .append(Component.text("+" + fmt(value) + suffix)
                            .color(valueColor)
                            .decoration(TextDecoration.ITALIC, false))
                    .build();

            lore.add(line);
            return;
        }


        // Gerollt/normal: Wert (+ optional Range grau)
        if (!hasValue && !hasRange) return;

        if (!hasValue && hasRange) {
            Component line = Component.text()
                    .append(icon(iconGlyph, iconColor))
                    .append(Component.text(" ").decoration(TextDecoration.ITALIC, false))
                    .append(Component.text(statName + ": ")
                            .color(nameColor)
                            .decoration(TextDecoration.ITALIC, false))
                    .append(Component.text("(" + fmt(mm[0]) + "–" + fmt(mm[1]) + ")")
                            .color(NamedTextColor.DARK_GRAY)
                            .decoration(TextDecoration.ITALIC, false))
                    .build();
            lore.add(line);
            return;
        }

        Component line = Component.text()
                .append(icon(iconGlyph, iconColor))
                .append(Component.text(" ").decoration(TextDecoration.ITALIC, false))
                .append(Component.text(statName + ": ")
                        .color(nameColor)
                        .decoration(TextDecoration.ITALIC, false))
                .append(Component.text("+" + fmt(value) + suffix)
                        .color(valueColor)
                        .decoration(TextDecoration.ITALIC, false))
                .build();

        if (hasRange) {
            line = line.append(Component.text(" (" + fmt(mm[0]) + "–" + fmt(mm[1]) + ")")
                    .color(NamedTextColor.DARK_GRAY)
                    .decoration(TextDecoration.ITALIC, false));
        }

        lore.add(line);
    }

    private static void addMiningStatLine(List<Component> lore, String key, double value,
                                          Map<String, double[]> ranges, boolean template,
                                          String icon, String color, String name,
                                          double displayMultiplier, String suffix) {
        double[] range = ranges.get(key);
        if (range == null && Math.abs(value) < 1e-9) return;
        Component line = Component.text(icon + " " + name + ": ")
                .color(TextColor.fromHexString(color))
                .decoration(TextDecoration.ITALIC, false);
        if (template && range != null) {
            line = line.append(Component.text("+" + fmt(range[0] * displayMultiplier)
                            + "–" + fmt(range[1] * displayMultiplier) + suffix, NamedTextColor.BLUE)
                    .decoration(TextDecoration.ITALIC, false));
        } else {
            line = line.append(Component.text("+" + fmt(value * displayMultiplier) + suffix,
                            NamedTextColor.BLUE).decoration(TextDecoration.ITALIC, false));
            if (range != null) {
                line = line.append(Component.text(" (" + fmt(range[0] * displayMultiplier)
                                + "–" + fmt(range[1] * displayMultiplier) + suffix + ")",
                                NamedTextColor.DARK_GRAY).decoration(TextDecoration.ITALIC, false));
            }
        }
        lore.add(line);
    }

    private static Component icon(String glyph, TextColor color) {
        return Component.text(glyph)
                .font(FONT_ICONS)
                .color(color)
                .decoration(TextDecoration.ITALIC, false);
    }

    private static TextColor loreColor(JavaPlugin plugin, String key, String defHex) {
        String path = "lore_colors." + key;
        String hex = plugin.getConfig().getString(path, defHex);
        try {
            return TextColor.fromHexString(hex);
        } catch (Exception e) {
            return TextColor.fromHexString(defHex);
        }
    }

    private static List<String> readCustomLore(JavaPlugin plugin, PersistentDataContainer pdc) {
        String raw = pdc.get(KEY_CUSTOM_LORE(plugin), PersistentDataType.STRING);
        if (raw == null || raw.isEmpty()) return new ArrayList<>();
        return new ArrayList<>(Arrays.asList(raw.split("\n", -1)));
    }

    private static TextColor resolveStoredColor(JavaPlugin plugin, PersistentDataContainer pdc) {
        String token = pdc.get(KEY_RARITY(plugin), PersistentDataType.STRING);
        if (token == null || token.isEmpty()) return null;
        return new ItemRarityManager(plugin).get(token);
    }

    private static String fmt(double v) {
        boolean isInt = Math.abs(v - Math.rint(v)) < 1e-9;
        return isInt
                ? String.valueOf((int) Math.rint(v))
                : String.valueOf(Math.round(v * 10) / 10.0);
    }
}
