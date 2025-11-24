package de.deinname.statsplugin.commands;

import de.deinname.statsplugin.StatsManager;
import de.deinname.statsplugin.items.*;
import de.deinname.statsplugin.mana.ManaManager;
import de.deinname.statsplugin.skills.Skill;
import de.deinname.statsplugin.skills.SkillManager;
import de.deinname.statsplugin.skills.SkillTrigger;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextColor;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.command.*;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;
import net.kyori.adventure.key.Key;
import net.kyori.adventure.text.format.TextColor;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextDecoration;

import java.util.*;
import java.util.stream.Collectors;

public class ItemAdminCommand implements CommandExecutor, TabCompleter {

    private final JavaPlugin plugin;
    private final StatsManager stats;
    private final ManaManager mana;
    private final ItemStatKeys keys;
    private final SkillManager skills;
    private final ItemRarityManager rarityMgr;
    private static final Key FONT_ICONS = Key.key("minecraft:icons");


    private Component icon(String glyph, TextColor color) {
        return Component.text(glyph)
                .font(FONT_ICONS)                       // <<< HIER wird die Font gesetzt
                .color(color)
                .decoration(TextDecoration.ITALIC, false);
    }


    // PDC-Schlüssel für Rarity + Custom-Lore
    private final NamespacedKey KEY_RARITY;
    private final NamespacedKey KEY_CUSTOM_LORE;
    private static final String ICON_DAMAGE = "\uE001";
    private static final String ICON_CRITCHANCE = "\uE002";
    private static final String ICON_CRITDAMAGE = "\uE003";
    private static final String ICON_ATTACKSPEED = "\uE004";
    private static final String ICON_RANGE = "\uE005";
    private static final String ICON_HEALTH = "\uE006";
    private static final String ICON_HEALTHREGEN = "\uE007";
    private static final String ICON_ARMOR = "\uE008";
    private static final String ICON_MANA = "\uE009";
    private static final String ICON_MANAREGEN = "\uE010";
    private static final String ICON_SPEED = "\uE011";


    public ItemAdminCommand(JavaPlugin plugin, StatsManager stats, ManaManager mana, ItemStatKeys keys,
                            SkillManager skills) {
        this.plugin = plugin;
        this.stats = stats;
        this.mana = mana;
        this.keys = keys;
        this.skills = skills;
        this.rarityMgr = new ItemRarityManager(plugin);
        this.KEY_RARITY = new NamespacedKey(plugin, "rarity_hex_or_name");
        this.KEY_CUSTOM_LORE = new NamespacedKey(plugin, "custom_lore_lines");
    }

    @Override
    public boolean onCommand(CommandSender sender, Command cmd, String label, String[] args) {
        if (!(sender instanceof Player p)) { sender.sendMessage("§cOnly usable in-game."); return true; }
        if (args.length == 0) { sendHelp(p); return true; }

        String sub = args[0].toLowerCase(Locale.ROOT);
        boolean done = switch (sub) {
            case "setstat"     -> handleSetStat(p, args);
            case "setability"  -> handleSetAbility(p, args);
            case "clear"       -> handleClear(p);
            case "setrarity"   -> handleSetRarity(p, args);
            case "rename"      -> handleRename(p, args);
            case "addlore"     -> handleAddLore(p, args);
            case "clearlore"   -> handleClearLore(p);
            case "setmodel"    -> handleSetModel(p, args);   // ⭐ NEU
            case "setrange"    -> handleSetRange(p, args);
            case "clearrange"  -> handleClearRange(p, args);
            case "setscaling"  -> handleSetScaling(p, args);
            case "setlevel"    -> handleSetRequiredLevel(p, args);
            default -> { p.sendMessage("§cUnknown subcommand."); sendHelp(p); yield true; }
        };

        // Nach JEDEM erfolgreichen Edit die Stats sofort neu berechnen:
        if (done) recalcNow(p);
        return true;
    }

    private void sendHelp(Player p) {
        p.sendMessage("§e/itemadmin setability <skill|null> <mana> <cooldown> <trigger> <needsTarget>");
        p.sendMessage("§e/itemadmin setstat <key> <value>");
        p.sendMessage("§e/itemadmin clear");
        p.sendMessage("§e/itemadmin setrarity <RARITY|#HEX>");
        p.sendMessage("§e/itemadmin rename <name...>");
        p.sendMessage("§e/itemadmin addlore <text...>");
        p.sendMessage("§e/itemadmin clearlore");
        p.sendMessage("§e/itemadmin setmodel <CustomModelData|null>");
        p.sendMessage("§e/itemadmin setrange <key> <min> <max>");
        p.sendMessage("§e/itemadmin clearrange <key>");
        p.sendMessage("§e/itemadmin setscaling <attr1,attr2,...|null>  §7(Weapon Scaling)");
        p.sendMessage("§e/itemadmin setlevel <level|null>  §7(Required player level)");
    }

    private boolean handleSetRequiredLevel(Player p, String[] args) {
        if (args.length < 2) {
            p.sendMessage("§cUsage: /itemadmin setlevel <level|null>");
            return false;
        }
        ItemStack hand = requireHand(p);
        if (hand == null) return false;

        String raw = args[1];
        if ("null".equalsIgnoreCase(raw) || "none".equalsIgnoreCase(raw)) {
            ItemStatUtils.writeRequiredLevel(hand, keys, null);
            rebuildLorePreservingCustom(hand);
            p.sendMessage("§aRequired level removed.");
            return true;
        }

        int lvl;
        try {
            lvl = Integer.parseInt(raw);
        } catch (NumberFormatException ex) {
            p.sendMessage("§cLevel must be a whole number.");
            return false;
        }
        if (lvl < 1) {
            p.sendMessage("§cLevel must be >= 1.");
            return false;
        }

        ItemStatUtils.writeRequiredLevel(hand, keys, lvl);
        ItemStatLore.updateLore(plugin, hand, keys);
        p.sendMessage("§aRequired level set to §e" + lvl + "§a.");
        return true;
    }

    // ------------ Subcommands ------------

    private boolean handleSetStat(Player p, String[] args) {
        if (args.length < 3) { p.sendMessage("§cUsage: /itemadmin setstat <key> <value>"); return false; }
        ItemStack hand = requireHand(p); if (hand == null) return false;

        String key = normalizeStat(args[1]);
        if (args[2].contains("-")) {
            String[] range = args[2].split("-", 2);
            try {
                return setRange(p, hand, key, Double.parseDouble(range[0]), Double.parseDouble(range[1]));
            } catch (NumberFormatException ex) {
                p.sendMessage("§cInvalid range. Use min-max, for example 1-3.");
                return false;
            }
        }
        double value;
        try { value = Double.parseDouble(args[2]); } catch (NumberFormatException e) { p.sendMessage("§cInvalid number."); return false; }

        switch (key) {
            case "damage"      -> ItemStatUtils.writeStat(hand, keys.DAMAGE, value);
            case "critchance"  -> ItemStatUtils.writeStat(hand, keys.CRIT_CHANCE, value);
            case "critdamage"  -> ItemStatUtils.writeStat(hand, keys.CRIT_DAMAGE, value);
            case "health"      -> ItemStatUtils.writeStat(hand, keys.HEALTH, value);
            case "armor"       -> ItemStatUtils.writeStat(hand, keys.ARMOR, value);
            case "range"       -> ItemStatUtils.writeStat(hand, keys.RANGE, value);
            case "mana", "manamax" -> ItemStatUtils.writeStat(hand, keys.MANA_MAX, value);
            case "manaregen"   -> ItemStatUtils.writeStat(hand, keys.MANA_REGEN, value);
            case "healthregen" -> ItemStatUtils.writeStat(hand, keys.HEALTH_REGEN, value);
            case "attackspeed" -> ItemStatUtils.writeStat(hand, keys.ATTACKSPEED, value);
            case "speed"       -> ItemStatUtils.writeStat(hand, keys.SPEED, value);
            case "strength"    -> ItemStatUtils.writeStat(hand, keys.STRENGTH, value);
            case "dexterity"   -> ItemStatUtils.writeStat(hand, keys.DEXTERITY, value);
            case "intelligence"-> ItemStatUtils.writeStat(hand, keys.INTELLIGENCE, value);
            case "wisdom"      -> ItemStatUtils.writeStat(hand, keys.WISDOM, value);
            case "blockchance" -> ItemStatUtils.writeStat(hand, keys.BLOCK_CHANCE, value);
            case "luck"        -> ItemStatUtils.writeStat(hand, keys.LUCK, value);
            case "miningpower" -> ItemStatUtils.writeStat(hand, keys.BREAKING_POWER, value);
            case "breakingpower" -> ItemStatUtils.writeStat(hand, keys.BREAKING_POWER, value);
            case "miningspeed" -> ItemStatUtils.writeStat(hand, keys.MINING_SPEED, value);
            case "miningluck" -> ItemStatUtils.writeStat(hand, keys.MINING_LUCK, value);
            case "foragingpower" -> ItemStatUtils.writeStat(hand, keys.FORAGING_POWER, value);
            case "foragingspeed" -> ItemStatUtils.writeStat(hand, keys.FORAGING_SPEED, value);
            case "foragingfortune" -> ItemStatUtils.writeStat(hand, keys.FORAGING_FORTUNE, value);
            default -> {
                p.sendMessage("§cUnknown stat " + args[1]
                        + ". Try breakingPower, miningSpeed, or miningLuck.");
                return false;
            }
        }

        ItemStatLore.updateLore(plugin, hand, keys);
        stats.getForaging(p).setItemStats(
                ItemStatUtils.readStat(hand, keys.FORAGING_POWER),
                ItemStatUtils.readStat(hand, keys.FORAGING_SPEED),
                ItemStatUtils.readStat(hand, keys.FORAGING_FORTUNE));
        p.sendMessage("§aStat set.");
        return true;
    }

    private boolean setRange(Player player, ItemStack hand, String key, double min, double max) {
        if (getKeyForName(key) == null) {
            player.sendMessage("§cUnknown stat " + key + ".");
            return false;
        }
        ItemMeta meta = hand.getItemMeta();
        String current = meta.getPersistentDataContainer().get(keys.STAT_RANGES, PersistentDataType.STRING);
        meta.getPersistentDataContainer().set(keys.STAT_RANGES, PersistentDataType.STRING,
                ItemStatRangeUtil.putOrReplace(current, key, min, max));
        hand.setItemMeta(meta);
        ItemStatLore.updateLore(plugin, hand, keys);
        player.sendMessage("§aStat range set: §e" + key + " " + min + "-" + max);
        return true;
    }

    private String normalizeStat(String value) {
        return value.toLowerCase(Locale.ROOT).replace("_", "");
    }

    /**
     * /itemadmin setscaling <attr1,attr2,...|null>
     * Setzt das Weapon-Scaling-Attribut. Beispiel: strength  oder  strength,dexterity
     */
    private boolean handleSetScaling(Player p, String[] args) {
        if (args.length < 2) {
            p.sendMessage("§cUsage: /itemadmin setscaling <attr1,attr2,...|null>");
            return false;
        }
        ItemStack hand = requireHand(p);
        if (hand == null) return false;

        String raw = args[1];
        if ("null".equalsIgnoreCase(raw) || "none".equalsIgnoreCase(raw)) {
            ItemStatUtils.writeWeaponScaling(hand, keys, null);
            rebuildLorePreservingCustom(hand);
            p.sendMessage("§aWeapon scaling removed.");
            return true;
        }

        // Validieren: nur bekannte Attribute
        String[] parts = raw.split(",");
        List<String> valid = Arrays.asList("strength","dexterity","intelligence","wisdom");
        StringBuilder normalized = new StringBuilder();
        for (String part : parts) {
            String attr = part.trim().toLowerCase(java.util.Locale.ROOT);
            if (!valid.contains(attr)) {
                p.sendMessage("§cUnknown attribute: " + attr + ". Allowed: strength, dexterity, intelligence, wisdom");
                return false;
            }
            if (normalized.length() > 0) normalized.append(",");
            normalized.append(attr);
        }

        ItemStatUtils.writeWeaponScaling(hand, keys, normalized.toString());
        rebuildLorePreservingCustom(hand);
        p.sendMessage("§aWeapon scaling set: §e" + normalized);
        return true;
    }

    private TextColor loreColor(String key, String defHex) {
        String path = "lore_colors." + key;
        String hex = plugin.getConfig().getString(path, defHex);
        try {
            return TextColor.fromHexString(hex);
        } catch (Exception e) {
            return TextColor.fromHexString(defHex);
        }
    }

    private boolean handleSetAbility(Player p, String[] args) {
        if (args.length < 2) {
            sendSetAbilityUsage(p);
            return false;
        }
        ItemStack hand = requireHand(p);
        if (hand == null) return false;

        if ("null".equalsIgnoreCase(args[1]) || "none".equalsIgnoreCase(args[1])
                || "clear".equalsIgnoreCase(args[1])) {
            ItemMeta meta = hand.getItemMeta();
            PersistentDataContainer pdc = meta.getPersistentDataContainer();
            pdc.remove(keys.ABILITY);
            pdc.remove(keys.ABILITY_MANA);
            pdc.remove(keys.ABILITY_COOLDOWN);
            pdc.remove(keys.ABILITY_TRIGGER);
            pdc.remove(keys.ABILITY_PASSIVE);
            pdc.remove(keys.ABILITY_REQUIRES_TARGET);
            hand.setItemMeta(meta);
            rebuildLorePreservingCustom(hand);
            p.sendMessage("§aAbility removed.");
            return true;
        }

        if (args.length < 6) {
            sendSetAbilityUsage(p);
            return false;
        }
        Skill skill = skills.get(args[1]);
        if (skill == null) {
            p.sendMessage("§cUnknown skill. Use /skill list to view available skills.");
            return false;
        }

        int manaCost;
        double cooldown;
        try {
            manaCost = Integer.parseInt(args[2]);
            cooldown = Double.parseDouble(args[3]);
        } catch (NumberFormatException ex) {
            p.sendMessage("§cMana and cooldown must be valid numbers.");
            return false;
        }
        if (manaCost < 0 || cooldown < 0) {
            p.sendMessage("§cMana and cooldown cannot be negative.");
            return false;
        }

        SkillTrigger trigger;
        try {
            trigger = SkillTrigger.valueOf(args[4].toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException ex) {
            p.sendMessage("§cTrigger must be LEFT_CLICK, RIGHT_CLICK, BOW_SHOT, ALWAYS, or REPLACE_ATTACK.");
            return false;
        }
        if (!EnumSet.of(SkillTrigger.LEFT_CLICK, SkillTrigger.RIGHT_CLICK, SkillTrigger.BOW_SHOT,
                SkillTrigger.ALWAYS, SkillTrigger.REPLACE_ATTACK).contains(trigger)) {
            p.sendMessage("§cThat trigger cannot be assigned to an item.");
            return false;
        }
        if (!args[5].equalsIgnoreCase("true") && !args[5].equalsIgnoreCase("false")) {
            p.sendMessage("§cneedsTarget must be true or false.");
            return false;
        }
        boolean needsTarget = Boolean.parseBoolean(args[5]);
        boolean passive = trigger == SkillTrigger.ALWAYS || trigger == SkillTrigger.REPLACE_ATTACK;

        ItemMeta meta = hand.getItemMeta();
        PersistentDataContainer pdc = meta.getPersistentDataContainer();
        pdc.set(keys.ABILITY, PersistentDataType.STRING, skill.id());
        pdc.set(keys.ABILITY_MANA, PersistentDataType.INTEGER, manaCost);
        pdc.set(keys.ABILITY_COOLDOWN, PersistentDataType.DOUBLE, cooldown);
        pdc.set(keys.ABILITY_TRIGGER, PersistentDataType.STRING, trigger.name());
        pdc.set(keys.ABILITY_PASSIVE, PersistentDataType.BYTE, passive ? (byte) 1 : (byte) 0);
        pdc.set(keys.ABILITY_REQUIRES_TARGET, PersistentDataType.BYTE, needsTarget ? (byte) 1 : (byte) 0);
        hand.setItemMeta(meta);
        rebuildLorePreservingCustom(hand);
        p.sendMessage("§aAbility set: §e" + skill.displayName() + " §7(Mana §b" + manaCost
                + "§7, CD §a" + cooldown + "s§7, " + trigger + ", target=" + needsTarget + ")");
        return true;
    }

    private void sendSetAbilityUsage(Player player) {
        player.sendMessage("§cUsage: /itemadmin setability <skill|null> <mana> <cooldown> <trigger> <needsTarget>");
        player.sendMessage("§7ALWAYS repeatedly applies a passive. REPLACE_ATTACK replaces the next ready normal attack.");
    }

    private boolean handleClear(Player p) {
        ItemStack hand = requireHand(p); if (hand == null) return false;

        ItemStatUtils.writeStat(hand, keys.DAMAGE, 0);
        ItemStatUtils.writeStat(hand, keys.CRIT_CHANCE, 0);
        ItemStatUtils.writeStat(hand, keys.CRIT_DAMAGE, 0);
        ItemStatUtils.writeStat(hand, keys.HEALTH, 0);
        ItemStatUtils.writeStat(hand, keys.ARMOR, 0);
        ItemStatUtils.writeStat(hand, keys.RANGE, 0);
        ItemStatUtils.writeStat(hand, keys.MANA_MAX, 0);
        ItemStatUtils.writeStat(hand, keys.MANA_REGEN, 0);
        ItemStatUtils.writeStat(hand, keys.HEALTH_REGEN, 0);
        ItemStatUtils.writeStat(hand, keys.ATTACKSPEED, 0);
        ItemStatUtils.writeStat(hand, keys.SPEED,0);

        ItemMeta meta = hand.getItemMeta();
        PersistentDataContainer pdc = meta.getPersistentDataContainer();
        pdc.remove(keys.ABILITY);
        pdc.remove(keys.ABILITY_MANA);
        pdc.remove(keys.ABILITY_COOLDOWN);
        pdc.remove(keys.ABILITY_TRIGGER);
        pdc.remove(keys.ABILITY_PASSIVE);
        pdc.remove(keys.ABILITY_REQUIRES_TARGET);
        hand.setItemMeta(meta);

        rebuildLorePreservingCustom(hand);
        p.sendMessage("§aStats & ability cleared (rarity/custom lore kept).");
        return true;
    }

    private boolean handleSetRarity(Player p, String[] args) {
        if (args.length < 2) { p.sendMessage("§cUsage: /itemadmin setrarity <RARITY|#HEX>"); return false; }
        ItemStack hand = requireHand(p); if (hand == null) return false;

        String token = args[1];
        TextColor color = rarityMgr.get(token); // nur Farbe, ModelData bleibt unabhängig

        ItemMeta meta = hand.getItemMeta();
        PersistentDataContainer pdc = meta.getPersistentDataContainer();
        pdc.set(KEY_RARITY, PersistentDataType.STRING, token);

        String plainName = meta.hasDisplayName()
                ? PlainTextComponentSerializer.plainText().serialize(meta.displayName())
                : hand.getType().name();
        meta.displayName(Component.text(plainName, color)
                .decoration(TextDecoration.ITALIC, false));

        meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES);
        meta.setAttributeModifiers(null);
        hand.setItemMeta(meta);

        rebuildLorePreservingCustom(hand);
        p.sendMessage("§aRarity/hex set: §f" + token);
        return true;
    }

    private boolean handleRename(Player p, String[] args) {
        if (args.length < 2) { p.sendMessage("§cUsage: /itemadmin rename <name...>"); return false; }
        ItemStack hand = requireHand(p); if (hand == null) return false;

        String name = String.join(" ", Arrays.copyOfRange(args, 1, args.length));
        ItemMeta meta = hand.getItemMeta();

        TextColor color = resolveStoredColor(meta.getPersistentDataContainer());
        if (color == null) color = TextColor.fromHexString("#FFFFFF");
        meta.displayName(Component.text(name, color)
                .decoration(TextDecoration.ITALIC, false));

        meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES);
        hand.setItemMeta(meta);

        rebuildLorePreservingCustom(hand);
        p.sendMessage("§aItem renamed.");
        return true;
    }

    private boolean handleAddLore(Player p, String[] args) {
        if (args.length < 2) { p.sendMessage("§cUsage: /itemadmin addlore <text...>"); return false; }
        ItemStack hand = requireHand(p); if (hand == null) return false;

        String line = String.join(" ", Arrays.copyOfRange(args, 1, args.length));

        ItemMeta meta = hand.getItemMeta();
        PersistentDataContainer pdc = meta.getPersistentDataContainer();
        List<String> cur = readCustomLore(pdc);
        cur.add(line);
        writeCustomLore(pdc, cur);
        hand.setItemMeta(meta);

        rebuildLorePreservingCustom(hand);
        p.sendMessage("§aLore line added.");
        return true;
    }

    private boolean handleClearLore(Player p) {
        ItemStack hand = requireHand(p); if (hand == null) return false;

        ItemMeta meta = hand.getItemMeta();
        meta.getPersistentDataContainer().remove(KEY_CUSTOM_LORE);
        hand.setItemMeta(meta);

        rebuildLorePreservingCustom(hand);
        p.sendMessage("§aCustom lore cleared.");
        return true;
    }

    // ⭐ NEU: CustomModelData setzen
    private boolean handleSetModel(Player p, String[] args) {
        if (args.length < 2) {
            p.sendMessage("§cUsage: /itemadmin setmodel <CustomModelData|null>");
            return false;
        }

        ItemStack hand = requireHand(p);
        if (hand == null) return false;

        ItemMeta meta = hand.getItemMeta();

        if ("null".equalsIgnoreCase(args[1]) || "none".equalsIgnoreCase(args[1])) {
            meta.setCustomModelData(null);
            hand.setItemMeta(meta);
            p.sendMessage("§aCustomModelData removed.");
            return true;
        }

        int modelId;
        try {
            modelId = Integer.parseInt(args[1]);
        } catch (NumberFormatException e) {
            p.sendMessage("§cInvalid number: " + args[1]);
            return false;
        }

        meta.setCustomModelData(modelId);
        hand.setItemMeta(meta);

        p.sendMessage("§aCustomModelData set: §f" + modelId);
        return true;
    }

    // ------------ Recalc direkt nach Änderungen ------------

    private void recalcNow(Player p) {
        plugin.getServer().getScheduler().runTask(plugin, () -> {
            int lvl = stats.getLevel(p.getUniqueId()).getLevel();
            double baseMax   = plugin.getConfig().getDouble("mana.base-max", 50.0)
                    + lvl * plugin.getConfig().getDouble("mana.per-level", 5.0);
            double baseRegen = plugin.getConfig().getDouble("mana.base-regen", 1.0)
                    + lvl * plugin.getConfig().getDouble("mana.regen-per-level", 0.1);

            ItemStats total = ItemStats.zero();
            for (ItemStack armor : p.getInventory().getArmorContents()) {
                total = total.add(ItemStatUtils.read(armor, keys));
            }
            total = total.add(ItemStatUtils.read(p.getInventory().getItemInMainHand(), keys));
            ItemStack miningTool = p.getInventory().getItemInMainHand();
            stats.getMining(p).setItemStats(
                    ItemStatUtils.readBreakingPower(miningTool, keys),
                    ItemStatUtils.readStat(miningTool, keys.MINING_SPEED),
                    ItemStatUtils.readStat(miningTool, keys.MINING_LUCK));

            var ps = stats.getStats(p.getUniqueId());
            if (ps != null) {
                ps.clearItemBonuses();
                ps.addItemDamage(total.damage());
                ps.addItemCritChance(total.critChance());
                ps.addItemCritDamage(total.critDamage());
                ps.addItemHealth(total.health());
                ps.addItemArmor(total.armor());
                ps.addItemRange(total.range());
                ps.addItemAttackSpeed(total.attackspeed());
                ps.addItemSpeed(total.speed());
                ps.addItemMana(total.manaMax());
                ps.addItemManaRegen(total.manaRegen());
                ps.addItemHealthRegen(total.healthRegen());
                ps.addItemStrength(total.strength());
                ps.addItemDexterity(total.dexterity());
                ps.addItemIntelligence(total.intelligence());
                ps.addItemWisdom(total.wisdom());
                ps.addItemBlockChance(total.blockChance());
                ps.addItemLuck(total.luck());
            }

            stats.applyHealth(p);
            stats.applySpeed(p);

            mana.setMax(p,   baseMax   + total.manaMax());
            mana.setRegen(p, baseRegen + total.manaRegen());
        });
    }

    // ------------ Lore-Build (Stats + Custom) ------------

    private void rebuildLorePreservingCustom(ItemStack is) {
        if (is == null || !is.hasItemMeta()) return;
        ItemMeta meta = is.getItemMeta();

        // Vanilla-Attribute verstecken
        meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES);
        meta.setAttributeModifiers(null);

        // Stats einlesen
        ItemStats s = ItemStatUtils.read(is, keys);

        // Farben aus Config
        TextColor colDamage      = loreColor("damage",      "#FF5555");
        TextColor colCritChance  = loreColor("critchance",  "#FFFF55");
        TextColor colCritDamage  = loreColor("critdamage",  "#FFAA00");
        TextColor colHealth      = loreColor("health",      "#FF5555");
        TextColor colArmor       = loreColor("armor",       "#AAAAAA");
        TextColor colRange       = loreColor("range",       "#00AAA");
        TextColor colMana        = loreColor("mana",        "#55FFFF");
        TextColor colManaRegen   = loreColor("manaregen",   "#55FFFF");
        TextColor colHealthRegen = loreColor("healthregen", "#FF5555");
        TextColor colAttackspeed = loreColor("attackspeed", "#FF55FF");
        TextColor colSpeed       = loreColor("speed",       "#FFFFFF");
        TextColor colCustom      = loreColor("custom",      "#BFBFBF");
        TextColor colBlau        = loreColor("custom",      "#5555FF");
        TextColor colStrength    = loreColor("strength",    "#FF4500");
        TextColor colDexterity   = loreColor("dexterity",   "#00FF7F");
        TextColor colIntelligence= loreColor("intelligence","#9370DB");
        TextColor colWisdom      = loreColor("wisdom",      "#FFD700");
        TextColor colBlockChance = loreColor("blockchance", "#B0C4DE");
        TextColor colLuck        = loreColor("luck",        "#7CFC00");

        // 1) Stats-Lore in Liste bauen – Reihenfolge & Namen frei anpassbar
        List<Component> statsLore = new ArrayList<>();

        // Weapon Scaling zuerst anzeigen
        String weaponScaling = ItemStatUtils.readWeaponScaling(is, keys);
        if (weaponScaling != null && !weaponScaling.isBlank()) {
            String scalingDisplay = weaponScaling.replace(",", " + ");
            statsLore.add(Component.text("⚔ Scales with: ")
                    .color(TextColor.fromHexString("#FFD166"))
                    .decoration(TextDecoration.ITALIC, false)
                    .append(Component.text(scalingDisplay)
                            .color(TextColor.fromHexString("#FFFF55"))
                            .decoration(TextDecoration.ITALIC, false)));
        }

        addFancyStatLine(statsLore, s.damage(),       ICON_DAMAGE,      colDamage,      "Damage",       NamedTextColor.GRAY, NamedTextColor.BLUE);
        addFancyStatLine(statsLore, s.critChance(),   ICON_CRITCHANCE,  colCritChance,  "Crit Chance",  NamedTextColor.GRAY, NamedTextColor.BLUE);
        addFancyStatLine(statsLore, s.critDamage(),   ICON_CRITDAMAGE,  colCritDamage,  "Crit Damage",  NamedTextColor.GRAY, NamedTextColor.BLUE);
        addFancyStatLine(statsLore, s.attackspeed(),  ICON_ATTACKSPEED, colAttackspeed, "Attackspeed",  NamedTextColor.GRAY, NamedTextColor.BLUE);
        addFancyStatLine(statsLore, s.range(),        ICON_RANGE,       colRange,       "Reach",        NamedTextColor.GRAY, NamedTextColor.BLUE);
        addFancyStatLine(statsLore, s.health(),       ICON_HEALTH,      colHealth,      "Health",       NamedTextColor.GRAY, NamedTextColor.BLUE);
        addFancyStatLine(statsLore, s.healthRegen(),  ICON_HEALTHREGEN, colHealthRegen, "Health Regen", NamedTextColor.GRAY, NamedTextColor.BLUE);
        addFancyStatLine(statsLore, s.armor(),        ICON_ARMOR,       colArmor,       "Armor",        NamedTextColor.GRAY, NamedTextColor.BLUE);
        addFancyStatLine(statsLore, s.manaMax(),      ICON_MANA,        colMana,        "Mana",         NamedTextColor.GRAY, NamedTextColor.BLUE);
        addFancyStatLine(statsLore, s.manaRegen(),    ICON_MANAREGEN,   colManaRegen,   "Mana Regen",   NamedTextColor.GRAY, NamedTextColor.BLUE);
        addFancyStatLine(statsLore, s.speed(),        ICON_SPEED,       colSpeed,       "Speed",        NamedTextColor.GRAY, NamedTextColor.BLUE);
        addFancyStatLine(statsLore, s.strength(),     ICON_DAMAGE,      colStrength,    "Strength",     NamedTextColor.GRAY, NamedTextColor.BLUE);
        addFancyStatLine(statsLore, s.dexterity(),    ICON_ATTACKSPEED, colDexterity,   "Dexterity",    NamedTextColor.GRAY, NamedTextColor.BLUE);
        addFancyStatLine(statsLore, s.intelligence(), ICON_MANA,        colIntelligence,"Intelligence", NamedTextColor.GRAY, NamedTextColor.BLUE);
        addFancyStatLine(statsLore, s.wisdom(),       ICON_MANAREGEN,   colWisdom,      "Wisdom",       NamedTextColor.GRAY, NamedTextColor.BLUE);
        addFancyStatLine(statsLore, s.blockChance(),  ICON_ARMOR,       colBlockChance, "Block Chance", NamedTextColor.GRAY, NamedTextColor.BLUE);
        addFancyStatLine(statsLore, s.luck(),         ICON_CRITCHANCE,  colLuck,        "Luck",         NamedTextColor.GRAY, NamedTextColor.BLUE);


        // 2) Name-Farbe (Rarity/Hex) anwenden
        TextColor nameColor = resolveStoredColor(meta.getPersistentDataContainer());
        if (nameColor != null) {
            String plainName = meta.hasDisplayName()
                    ? PlainTextComponentSerializer.plainText().serialize(meta.displayName())
                    : is.getType().name();
            meta.displayName(Component.text(plainName, nameColor)
                    .decoration(TextDecoration.ITALIC, false));
        }

        // Erstmal NUR Stats als Lore setzen
        meta.lore(statsLore);
        is.setItemMeta(meta);

        // 3) Ability-Lore anhängen (arbeitet direkt auf dem Item)
        de.deinname.statsplugin.abilities.AbilityLore.appendAbilityLore(plugin, is, keys);

        // 4) Custom-Lore (addlore) GANZ UNTEN anhängen

        // Custom-Lore-Strings aus PDC lesen (wie bisher)
        List<String> customLines = readCustomLore(meta.getPersistentDataContainer());

        if (!customLines.isEmpty()) {
            // Aktuelle Lore nach Ability nochmal holen
            meta = is.getItemMeta();
            List<Component> finalLore = meta.hasLore()
                    ? new ArrayList<>(meta.lore())
                    : new ArrayList<>();

            // Leerzeile als Trenner
            finalLore.add(Component.text("").decoration(TextDecoration.ITALIC, false));

            // Custom-Lines farbig + nicht kursiv dranhängen
            for (String line : customLines) {
                finalLore.add(Component.text(line)
                        .color(colCustom)
                        .decoration(TextDecoration.ITALIC, false));
            }

            meta.lore(finalLore);
            is.setItemMeta(meta);
        }
    }


    private void addFancyStatLine(List<Component> lore,
                                  double value,
                                  String iconGlyph,
                                  TextColor iconColor,
                                  String statName,
                                  TextColor nameColor,
                                  TextColor valueColor) {

        if (Math.abs(value) < 1e-9) return;

        boolean isInt = Math.abs(value - Math.rint(value)) < 1e-9;
        String num = isInt
                ? String.valueOf((int) Math.rint(value))
                : String.valueOf(Math.round(value * 10) / 10.0);

        Component line = Component.text()
                // Icon mit eigener Font
                .append(icon(iconGlyph, iconColor))
                .append(Component.text(" ")
                        .decoration(TextDecoration.ITALIC, false))

                // „Damage: “ in Grau
                .append(Component.text(statName + ": ")
                        .color(nameColor)
                        .decoration(TextDecoration.ITALIC, false))

                // „+10“ in Stat-Farbe
                .append(Component.text("+" + num)
                        .color(valueColor)
                        .decoration(TextDecoration.ITALIC, false))
                .build();

        lore.add(line);
    }





    private String formatNumber(double v, String fmt) {
        boolean isInt = Math.abs(v - Math.rint(v)) < 1e-9;
        String num = isInt ? String.valueOf((int) Math.rint(v))
                : String.valueOf(Math.round(v * 10) / 10.0);
        return String.format(fmt, num);
    }

    private ItemStack requireHand(Player p) {
        ItemStack hand = p.getInventory().getItemInMainHand();
        if (hand == null || hand.getType() == Material.AIR) {
            p.sendMessage("§cHold an item in your hand.");
            return null;
        }
        return hand;
    }

    private List<String> readCustomLore(PersistentDataContainer pdc) {
        String raw = pdc.get(KEY_CUSTOM_LORE, PersistentDataType.STRING);
        if (raw == null || raw.isEmpty()) return new ArrayList<>();
        return new ArrayList<>(Arrays.asList(raw.split("\n", -1)));
    }

    private void writeCustomLore(PersistentDataContainer pdc, List<String> lines) {
        String raw = String.join("\n", lines);
        pdc.set(KEY_CUSTOM_LORE, PersistentDataType.STRING, raw);
    }

    private TextColor resolveStoredColor(PersistentDataContainer pdc) {
        String token = pdc.get(KEY_RARITY, PersistentDataType.STRING);
        if (token == null || token.isEmpty()) return null;
        return rarityMgr.get(token);
    }

    // ------------ Tabs ------------

    @Override
    public List<String> onTabComplete(CommandSender sender, Command cmd, String alias, String[] args) {
        if (!(sender instanceof Player)) return List.of();
        List<String> ALL_STATS = Arrays.asList("damage","critchance","critdamage","health","armor","range","mana","manaregen","healthregen","attackspeed","speed","strength","dexterity","intelligence","wisdom","blockchance","luck","breakingPower","miningSpeed","miningLuck","foragingPower","foragingSpeed","foragingFortune");
        List<String> SCALE_ATTRS = Arrays.asList("strength","dexterity","intelligence","wisdom");
        if (args.length == 1) {
            return Arrays.asList("setstat","setability","clear","setrarity","rename","addlore","clearlore","setmodel","setrange","clearrange","setscaling","setlevel");
        }
        if (args.length == 2 && "setrange".equalsIgnoreCase(args[0])) {
            return ALL_STATS;
        }
        if (args.length == 2 && "setstat".equalsIgnoreCase(args[0])) {
            return ALL_STATS;
        }
        if (args.length == 2 && "setscaling".equalsIgnoreCase(args[0])) {
            return new ArrayList<>(SCALE_ATTRS);
        }
        if (args.length == 2 && "setrarity".equalsIgnoreCase(args[0])) {
            return rarityMgr.names().stream().map(String::toLowerCase).collect(Collectors.toList());
        }
        if (args.length == 2 && "setability".equalsIgnoreCase(args[0])) {
            List<String> ids = new ArrayList<>();
            ids.add("null");
            ids.addAll(skills.all().stream().map(Skill::id).toList());
            return ids;
        }
        if ("setability".equalsIgnoreCase(args[0])) {
            if (args.length == 3) return List.of("0", "10", "15", "25", "30");
            if (args.length == 4) return List.of("1", "3", "5", "8", "12");
            if (args.length == 5) return List.of("RIGHT_CLICK", "LEFT_CLICK", "BOW_SHOT", "ALWAYS", "REPLACE_ATTACK");
            if (args.length == 6) return List.of("false", "true");
        }
        return List.of();
    }

    private boolean handleSetRange(Player p, String[] args) {
        if (args.length < 4) { p.sendMessage("§cUsage: /itemadmin setrange <key> <min> <max>"); return false; }
        ItemStack hand = requireHand(p); if (hand == null) return false;

        String key = normalizeStat(args[1]);

        double min, max;
        try {
            min = Double.parseDouble(args[2]);
            max = Double.parseDouble(args[3]);
        } catch (NumberFormatException e) {
            p.sendMessage("§cInvalid number.");
            return false;
        }

        var meta = hand.getItemMeta();
        if (meta == null) return false;

        String current = meta.getPersistentDataContainer().get(keys.STAT_RANGES, PersistentDataType.STRING);
        String updated = ItemStatRangeUtil.putOrReplace(current, key, min, max);
        meta.getPersistentDataContainer().set(keys.STAT_RANGES, PersistentDataType.STRING, updated);
        hand.setItemMeta(meta);
        ItemStatLore.updateLore(plugin, hand, keys);

        p.sendMessage("§aRange set: §e" + key + " §7(" + min + "-" + max + ")");
        return true;
    }

    private boolean handleClearRange(Player p, String[] args) {
        if (args.length < 2) { p.sendMessage("§cUsage: /itemadmin clearrange <key>"); return false; }
        ItemStack hand = requireHand(p); if (hand == null) return false;

        String key = args[1].toLowerCase(Locale.ROOT);
        var meta = hand.getItemMeta();
        if (meta == null) return false;

        String current = meta.getPersistentDataContainer().get(keys.STAT_RANGES, PersistentDataType.STRING);
        String updated = ItemStatRangeUtil.remove(current, key);

        if (updated.isBlank()) meta.getPersistentDataContainer().remove(keys.STAT_RANGES);
        else meta.getPersistentDataContainer().set(keys.STAT_RANGES, PersistentDataType.STRING, updated);

        hand.setItemMeta(meta);
        ItemStatLore.updateLore(plugin, hand, keys);

        p.sendMessage("§aRange removed: §e" + key);
        return true;
    }

    private NamespacedKey getKeyForName(String key) {
        return switch (key) {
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
