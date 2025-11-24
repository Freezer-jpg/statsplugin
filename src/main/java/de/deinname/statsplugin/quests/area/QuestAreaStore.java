package de.deinname.statsplugin.quests.area;

import org.bukkit.Bukkit;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

public final class QuestAreaStore {
    private final JavaPlugin plugin;
    private final File file;

    public QuestAreaStore(JavaPlugin plugin) {
        this.plugin = plugin;
        this.file = new File(plugin.getDataFolder(), "quest_areas.yml");
    }

    public Map<String, QuestArea> load() {
        ensureFile();
        Map<String, QuestArea> result = new LinkedHashMap<>();
        YamlConfiguration yaml = YamlConfiguration.loadConfiguration(file);
        ConfigurationSection root = yaml.getConfigurationSection("areas");
        if (root == null) return result;

        for (String id : root.getKeys(false)) {
            ConfigurationSection section = root.getConfigurationSection(id);
            if (section == null) continue;
            String world = section.getString("world", "world");
            if (Bukkit.getWorld(world) == null) warn(id + ".world", "world '" + world + "' is not loaded");
            QuestArea.Shape shape;
            try {
                shape = QuestArea.Shape.valueOf(section.getString("shape", "CUBOID").toUpperCase(Locale.ROOT));
            } catch (IllegalArgumentException ex) {
                warn(id + ".shape", "unsupported shape; only CUBOID is available");
                continue;
            }
            if (!section.isConfigurationSection("pos1") || !section.isConfigurationSection("pos2")) {
                warn(id, "missing pos1 or pos2");
                continue;
            }
            ConfigurationSection trigger = section.getConfigurationSection("trigger");
            result.put(id.toLowerCase(Locale.ROOT), new QuestArea(
                    id,
                    section.getString("name", readable(id)),
                    world,
                    shape,
                    section.getDouble("pos1.x"), section.getDouble("pos1.y"), section.getDouble("pos1.z"),
                    section.getDouble("pos2.x"), section.getDouble("pos2.y"), section.getDouble("pos2.z"),
                    section.getBoolean("enabled", true),
                    actions(section, "onEnter", id),
                    actions(section, "onExit", id),
                    trigger != null && trigger.getBoolean("oncePerPlayer", false),
                    trigger == null ? 0 : Math.max(0, trigger.getInt("cooldownSeconds", 0))
            ));
        }
        return result;
    }

    public void save(Map<String, QuestArea> areas) {
        YamlConfiguration yaml = new YamlConfiguration();
        yaml.options().setHeader(List.of(
                "Quest area definitions. Use /questarea to manage cuboids.",
                "Quest objectives reference these ids through areaId."
        ));
        for (QuestArea area : areas.values()) {
            String base = "areas." + area.id();
            yaml.set(base + ".name", area.name());
            yaml.set(base + ".world", area.worldName());
            yaml.set(base + ".shape", area.shape().name());
            yaml.set(base + ".pos1.x", area.x1());
            yaml.set(base + ".pos1.y", area.y1());
            yaml.set(base + ".pos1.z", area.z1());
            yaml.set(base + ".pos2.x", area.x2());
            yaml.set(base + ".pos2.y", area.y2());
            yaml.set(base + ".pos2.z", area.z2());
            yaml.set(base + ".enabled", area.enabled());
            yaml.set(base + ".onEnter", rawActions(area.onEnter()));
            yaml.set(base + ".onExit", rawActions(area.onExit()));
            yaml.set(base + ".trigger.oncePerPlayer", area.oncePerPlayer());
            yaml.set(base + ".trigger.cooldownSeconds", area.cooldownSeconds());
        }
        try {
            yaml.save(file);
        } catch (IOException ex) {
            plugin.getLogger().severe("[QuestAreas] Could not save quest_areas.yml: " + ex.getMessage());
        }
    }

    private List<QuestAreaAction> actions(ConfigurationSection section, String path, String areaId) {
        List<QuestAreaAction> result = new ArrayList<>();
        for (Map<?, ?> raw : section.getMapList(path)) {
            Object typeValue = raw.get("type");
            if (typeValue == null) {
                warn(areaId + "." + path, "action missing type");
                continue;
            }
            try {
                QuestAreaAction.Type type = QuestAreaAction.Type.valueOf(String.valueOf(typeValue).toUpperCase(Locale.ROOT));
                Map<String, Object> values = new LinkedHashMap<>();
                raw.forEach((key, value) -> values.put(String.valueOf(key), value));
                QuestAreaAction action = new QuestAreaAction(type, values);
                validateAction(areaId, path, action);
                result.add(action);
            } catch (IllegalArgumentException ex) {
                warn(areaId + "." + path, "invalid action type '" + typeValue + "'");
            }
        }
        return result;
    }

    private List<Map<String, Object>> rawActions(List<QuestAreaAction> actions) {
        return actions.stream()
                .map(action -> (Map<String, Object>) new LinkedHashMap<>(action.values()))
                .toList();
    }

    private void validateAction(String areaId, String path, QuestAreaAction action) {
        Map<String, Object> values = action.values();
        try {
            switch (action.type()) {
                case SOUND -> Sound.valueOf(String.valueOf(values.get("sound")).toUpperCase(Locale.ROOT));
                case PARTICLE -> Particle.valueOf(String.valueOf(values.get("particle")).toUpperCase(Locale.ROOT));
                case POTION_EFFECT -> {
                    if (PotionEffectType.getByName(String.valueOf(values.get("effect")).toUpperCase(Locale.ROOT)) == null) {
                        throw new IllegalArgumentException();
                    }
                }
                case TELEPORT -> {
                    Object world = values.get("world");
                    if (world == null || Bukkit.getWorld(String.valueOf(world)) == null) throw new IllegalArgumentException();
                }
                case GIVE_LOOTBAG -> requireConfigured(values, "lootbagId", "loot.yml", "lootbags.bags.");
                case OPEN_SHOP -> requireConfigured(values, "shopId", "shops.yml", "shops.");
                case UNLOCK_TELEPORTER ->
                        requireConfigured(values, "teleporterId", "teleporters.yml", "teleporters.");
                default -> {
                }
            }
        } catch (RuntimeException ex) {
            warn(areaId + "." + path, "invalid values for action " + action.type());
        }
    }

    private void requireConfigured(Map<String, Object> values, String key, String fileName, String path) {
        Object id = values.get(key);
        if (id == null || String.valueOf(id).isBlank()) throw new IllegalArgumentException();
        org.bukkit.configuration.file.YamlConfiguration yaml =
                org.bukkit.configuration.file.YamlConfiguration.loadConfiguration(
                        new java.io.File(plugin.getDataFolder(), fileName));
        if (!yaml.contains(path + id)) throw new IllegalArgumentException();
    }

    private void ensureFile() {
        if (!file.exists() && plugin.getResource("quest_areas.yml") != null) {
            plugin.saveResource("quest_areas.yml", false);
        }
    }

    private void warn(String path, String message) {
        plugin.getLogger().warning("[StatsPlugin] quest_areas.yml at areas." + path + ": " + message);
    }

    private String readable(String id) {
        String[] parts = id.split("_");
        StringBuilder value = new StringBuilder();
        for (String part : parts) {
            if (part.isBlank()) continue;
            if (!value.isEmpty()) value.append(' ');
            value.append(Character.toUpperCase(part.charAt(0))).append(part.substring(1));
        }
        return value.toString();
    }
}
