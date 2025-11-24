package de.deinname.statsplugin.skills;

import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.plugin.java.JavaPlugin;
import java.io.File;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;

public final class SkillConfigLoader {
    private final JavaPlugin plugin;
    private final File file;

    public SkillConfigLoader(JavaPlugin plugin) {
        this.plugin = plugin;
        this.file = new File(plugin.getDataFolder(), "skills.yml");
    }

    public YamlConfiguration load() {
        if (!file.exists()) plugin.saveResource("skills.yml", false);
        YamlConfiguration yaml = YamlConfiguration.loadConfiguration(file);
        boolean migrateExplosiveArrow = !yaml.contains("skills.explosive_shot", true)
                && yaml.isConfigurationSection("skills.explosive_arrow");
        java.util.Map<String, Object> oldExplosiveValues = migrateExplosiveArrow
                ? yaml.getConfigurationSection("skills.explosive_arrow").getValues(true)
                : java.util.Map.of();
        try (InputStream stream = plugin.getResource("skills.yml")) {
            if (stream != null) {
                YamlConfiguration defaults = YamlConfiguration.loadConfiguration(
                        new InputStreamReader(stream, StandardCharsets.UTF_8));
                yaml.setDefaults(defaults);
                for (String path : defaults.getKeys(true)) {
                    if (!yaml.contains(path, true)) yaml.set(path, defaults.get(path));
                }
                if (migrateExplosiveArrow) {
                    for (var entry : oldExplosiveValues.entrySet()) {
                        if (entry.getKey().equals("trigger") || entry.getKey().equals("displayName")
                                || entry.getKey().equals("description") || entry.getValue() instanceof java.util.Map) continue;
                        yaml.set("skills.explosive_shot." + entry.getKey(), entry.getValue());
                    }
                }
            }
        } catch (Exception exception) {
            plugin.getLogger().warning("[Skills] Could not load bundled defaults: " + exception.getMessage());
        }
        return yaml;
    }
}
