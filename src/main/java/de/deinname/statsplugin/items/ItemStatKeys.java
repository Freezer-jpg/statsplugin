package de.deinname.statsplugin.items;


import org.bukkit.NamespacedKey;
import org.bukkit.plugin.Plugin;


public final class ItemStatKeys {
    public final NamespacedKey DAMAGE;
    public final NamespacedKey CRIT_CHANCE;
    public final NamespacedKey CRIT_DAMAGE;
    public final NamespacedKey HEALTH;
    public final NamespacedKey ARMOR;
    public final NamespacedKey RANGE;
    public final NamespacedKey MANA_MAX;
    public final NamespacedKey MANA_REGEN;
    public final NamespacedKey ABILITY;
    public final NamespacedKey ABILITY_MANA;
    public final NamespacedKey ABILITY_COOLDOWN;// z.B. "damage_boost"
    public final NamespacedKey ABILITY_TRIGGER;
    public final NamespacedKey ABILITY_PASSIVE;
    public final NamespacedKey ABILITY_REQUIRES_TARGET;
    public final NamespacedKey HEALTH_REGEN;
    public final NamespacedKey ATTACKSPEED;
    public final NamespacedKey SPEED;
    public final NamespacedKey STAT_RANGES;
    public final NamespacedKey STAT_RANGE_INFO;
    public final NamespacedKey STRENGTH;
    public final NamespacedKey DEXTERITY;
    public final NamespacedKey INTELLIGENCE;
    public final NamespacedKey WISDOM;
    public final NamespacedKey BLOCK_CHANCE;
    public final NamespacedKey LUCK;
    public final NamespacedKey WEAPON_SCALING; // comma-separated: "strength", "dexterity", etc.
    public final NamespacedKey REQUIRED_LEVEL; // int: required player level to use
    public final NamespacedKey MINING_POWER;
    public final NamespacedKey BREAKING_POWER;
    public final NamespacedKey MINING_SPEED;
    public final NamespacedKey MINING_LUCK;
    public final NamespacedKey FORAGING_POWER;
    public final NamespacedKey FORAGING_SPEED;
    public final NamespacedKey FORAGING_FORTUNE;



    public ItemStatKeys(org.bukkit.plugin.java.JavaPlugin plugin) {
        DAMAGE = new NamespacedKey(plugin, "damage");
        CRIT_CHANCE = new NamespacedKey(plugin, "crit_chance");
        CRIT_DAMAGE = new NamespacedKey(plugin, "crit_damage");
        HEALTH = new NamespacedKey(plugin, "health");
        ARMOR = new NamespacedKey(plugin, "armor");
        RANGE = new NamespacedKey(plugin, "range");
        MANA_MAX = new NamespacedKey(plugin, "mana_max");
        MANA_REGEN = new NamespacedKey(plugin, "mana_regen");
        ABILITY = new NamespacedKey(plugin, "ability");
        ABILITY_MANA = new NamespacedKey(plugin, "ability_mana");
        ABILITY_COOLDOWN = new NamespacedKey(plugin, "ability_cooldown");
        ABILITY_TRIGGER = new NamespacedKey(plugin, "ability_trigger");
        ABILITY_PASSIVE = new NamespacedKey(plugin, "ability_passive");
        ABILITY_REQUIRES_TARGET = new NamespacedKey(plugin, "ability_requires_target");
        HEALTH_REGEN = new NamespacedKey(plugin, "health_regen");
        ATTACKSPEED = new NamespacedKey(plugin, "attackspeed");
        SPEED = new NamespacedKey(plugin, "speed");
        STAT_RANGES = new NamespacedKey(plugin, "stat_ranges");
        STAT_RANGE_INFO = new NamespacedKey(plugin, "stat_range_info");
        STRENGTH = new NamespacedKey(plugin, "strength");
        DEXTERITY = new NamespacedKey(plugin, "dexterity");
        INTELLIGENCE = new NamespacedKey(plugin, "intelligence");
        WISDOM = new NamespacedKey(plugin, "wisdom");
        BLOCK_CHANCE = new NamespacedKey(plugin, "block_chance");
        LUCK = new NamespacedKey(plugin, "luck");
        WEAPON_SCALING = new NamespacedKey(plugin, "weapon_scaling");
        REQUIRED_LEVEL = new NamespacedKey(plugin, "required_level");
        MINING_POWER = new NamespacedKey(plugin, "mining_power");
        BREAKING_POWER = new NamespacedKey(plugin, "breaking_power");
        MINING_SPEED = new NamespacedKey(plugin, "mining_speed");
        MINING_LUCK = new NamespacedKey(plugin, "mining_luck");
        FORAGING_POWER = new NamespacedKey(plugin, "foraging_power");
        FORAGING_SPEED = new NamespacedKey(plugin, "foraging_speed");
        FORAGING_FORTUNE = new NamespacedKey(plugin, "foraging_fortune");
    }
}
