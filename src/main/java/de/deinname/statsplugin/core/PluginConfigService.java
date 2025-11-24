package de.deinname.statsplugin.core;

import org.bukkit.Material;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public final class PluginConfigService {

    private record SplitFile(String name, List<String> sections, String header) {}

    private final JavaPlugin plugin;
    private final Map<String, YamlConfiguration> loaded = new LinkedHashMap<>();
    private final List<SplitFile> splitFiles = List.of(
            new SplitFile("progression.yml", List.of("xp", "mana", "respec", "mining"),
                    "Progression settings: player XP, mana growth, respec costs, and mining progression."),
            new SplitFile("stats.yml", List.of("rarities", "lore_colors", "stats_display"),
                    "Stat presentation settings: rarity colors, lore colors, labels, and display order."),
            new SplitFile("combat.yml", List.of("combat", "ability"),
                    "Combat settings: knockback and configurable ability costs, durations, and cooldowns."),
            new SplitFile("mobs.yml", List.of("custom_mobs", "spawnpoints"),
                    "Global custom mob and spawnpoint runtime settings. Physical spawnpoints remain in mobspawns.yml."),
            new SplitFile("loot.yml", List.of("loot", "lootbags", "quest-rewards"),
                    "Loot tables, mob-to-table mappings, lootbags, and legacy quest reward mappings.")
    );

    public PluginConfigService(JavaPlugin plugin) {
        this.plugin = plugin;
    }

    public void loadAll() {
        loaded.clear();
        ensureEditableResource("quests.yml");
        ensureEditableResource("shops.yml");
        ensureEditableResource("recipes.yml");
        ensureEditableResource("mobspawns.yml");
        ensureEditableResource("quest_npcs.yml");
        ensureEditableResource("quest_areas.yml");
        ensureEditableResource("quest_objects.yml");
        ensureEditableResource("teleporters.yml");
        ensureEditableResource("mining.yml");

        for (SplitFile split : splitFiles) {
            File file = new File(plugin.getDataFolder(), split.name());
            if (!file.exists()) createSplitFile(split, file);
            YamlConfiguration yaml = YamlConfiguration.loadConfiguration(file);
            loaded.put(split.name(), yaml);
            overlay(split, yaml);
        }
        validate();
    }

    public YamlConfiguration file(String name) {
        return loaded.computeIfAbsent(name,
                ignored -> YamlConfiguration.loadConfiguration(new File(plugin.getDataFolder(), name)));
    }

    private void ensureEditableResource(String name) {
        File file = new File(plugin.getDataFolder(), name);
        if (file.exists() || plugin.getResource(name) == null) return;
        plugin.saveResource(name, false);
    }

    private void createSplitFile(SplitFile split, File file) {
        boolean hasLegacy = split.sections().stream().anyMatch(plugin.getConfig()::contains);
        if (!hasLegacy && plugin.getResource(split.name()) != null) {
            plugin.saveResource(split.name(), false);
            return;
        }

        YamlConfiguration migrated = new YamlConfiguration();
        for (String section : split.sections()) {
            copySection(plugin.getConfig(), migrated, section);
            if (plugin.getConfig().contains(section)) {
                plugin.getLogger().warning("[Config] Migrated legacy config.yml." + section
                        + " to " + split.name() + ". The old path remains supported.");
            }
        }
        String text = "# ============================================================\n"
                + "# " + split.name() + "\n"
                + "# ============================================================\n"
                + "# " + split.header() + "\n"
                + "# Generated once from your existing config.yml values.\n"
                + "# This file is not rewritten automatically on normal startup.\n\n"
                + migrated.saveToString();
        try {
            file.getParentFile().mkdirs();
            Files.writeString(file.toPath(), text, StandardCharsets.UTF_8);
        } catch (IOException ex) {
            plugin.getLogger().severe("[Config] Could not create " + split.name() + ": " + ex.getMessage());
        }
    }

    private void overlay(SplitFile split, YamlConfiguration source) {
        for (String section : split.sections()) {
            if (source.contains(section)) {
                plugin.getConfig().set(section, null);
                copySection(source, plugin.getConfig(), section);
            } else if (plugin.getConfig().contains(section)) {
                plugin.getLogger().warning("[Config] Using legacy config path config.yml." + section
                        + ". Please move this section to " + split.name() + ".");
            }
        }
    }

    private void copySection(ConfigurationSection source, ConfigurationSection target, String path) {
        ConfigurationSection section = source.getConfigurationSection(path);
        if (section == null) {
            Object value = source.get(path);
            if (value != null) target.set(path, value);
            return;
        }
        for (Map.Entry<String, Object> entry : section.getValues(true).entrySet()) {
            if (entry.getValue() instanceof ConfigurationSection) continue;
            target.set(path + "." + entry.getKey(), entry.getValue());
        }
    }

    private void validate() {
        validateColors(file("stats.yml"), "stats.yml", "rarities");
        validateColors(file("stats.yml"), "stats.yml", "lore_colors");
        validateLoot(file("loot.yml"));
        validateModules();
    }

    private void validateColors(YamlConfiguration yaml, String fileName, String path) {
        ConfigurationSection section = yaml.getConfigurationSection(path);
        if (section == null) return;
        for (String key : section.getKeys(false)) {
            String value = section.getString(key);
            if (value == null || !value.matches("#[0-9a-fA-F]{6}")) {
                warn(fileName, path + "." + key, "invalid color hex '" + value + "'");
            }
        }
    }

    private void validateLoot(YamlConfiguration yaml) {
        ConfigurationSection tables = yaml.getConfigurationSection("loot.tables");
        if (tables == null) return;
        for (String tableId : tables.getKeys(false)) {
            List<Map<?, ?>> entries = tables.getMapList(tableId + ".entries");
            for (int index = 0; index < entries.size(); index++) {
                Map<?, ?> entry = entries.get(index);
                int weight = number(entry.get("weight"), 1);
                int min = number(entry.get("min"), 1);
                int max = number(entry.get("max"), min);
                if (weight <= 0) warn("loot.yml", "loot.tables." + tableId + ".entries[" + index + "].weight",
                        "weight must be positive");
                if (min < 0 || max < min) warn("loot.yml", "loot.tables." + tableId + ".entries[" + index + "]",
                        "invalid min/max amount");
                Object material = entry.get("item");
                if (material != null && Material.matchMaterial(String.valueOf(material)) == null) {
                    warn("loot.yml", "loot.tables." + tableId + ".entries[" + index + "].item",
                            "invalid material '" + material + "'");
                }
            }
        }
    }

    private void validateModules() {
        ConfigurationSection modules = plugin.getConfig().getConfigurationSection("modules");
        if (modules == null) return;
        for (String key : modules.getKeys(false)) {
            Object value = modules.get(key);
            if (!(value instanceof Boolean)) warn("config.yml", "modules." + key, "expected true or false");
        }
    }

    private int number(Object value, int fallback) {
        return value instanceof Number number ? number.intValue() : fallback;
    }

    private void warn(String file, String path, String message) {
        plugin.getLogger().warning("[StatsPlugin] " + file + " at " + path + ": " + message);
    }
}
