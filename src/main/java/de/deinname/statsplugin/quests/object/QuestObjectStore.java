package de.deinname.statsplugin.quests.object;

import de.deinname.statsplugin.quests.area.QuestAreaAction;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

public final class QuestObjectStore {
    private final JavaPlugin plugin;
    private final File file;

    public QuestObjectStore(JavaPlugin plugin) {
        this.plugin = plugin;
        this.file = new File(plugin.getDataFolder(), "quest_objects.yml");
    }

    public Map<String, QuestObject> load() {
        ensureFile();
        YamlConfiguration yaml = YamlConfiguration.loadConfiguration(file);
        ConfigurationSection root = yaml.getConfigurationSection("objects");
        Map<String, QuestObject> result = new LinkedHashMap<>();
        if (root == null) return result;
        for (String id : root.getKeys(false)) {
            ConfigurationSection section = root.getConfigurationSection(id);
            if (section == null) continue;
            QuestObject object = parse(id, section);
            if (object != null) result.put(id.toLowerCase(Locale.ROOT), object);
        }
        return result;
    }

    public void save(Map<String, QuestObject> objects) {
        YamlConfiguration yaml = new YamlConfiguration();
        for (QuestObject object : objects.values()) {
            String base = "objects." + object.id();
            yaml.set(base + ".name", object.name());
            yaml.set(base + ".type", object.type().name());
            yaml.set(base + ".world", object.worldName());
            yaml.set(base + ".x", object.x());
            yaml.set(base + ".y", object.y());
            yaml.set(base + ".z", object.z());
            yaml.set(base + ".yaw", object.yaw());
            yaml.set(base + ".pitch", object.pitch());
            yaml.set(base + ".enabled", object.enabled());
            yaml.set(base + ".display.itemTemplateId", object.display().itemTemplateId());
            yaml.set(base + ".display.material", object.display().material());
            yaml.set(base + ".display.item", object.display().exactItem());
            yaml.set(base + ".display.scale", object.display().scale());
            yaml.set(base + ".display.glowing", object.display().glowing());
            yaml.set(base + ".interaction.range", object.interaction().range());
            yaml.set(base + ".interaction.rightClick", object.interaction().rightClick());
            yaml.set(base + ".interaction.leftClick", object.interaction().leftClick());
            yaml.set(base + ".gather.enabled", object.gather().enabled());
            yaml.set(base + ".gather.respawnSeconds", object.gather().respawnSeconds());
            yaml.set(base + ".gather.mode", object.gather().mode().name());
            yaml.set(base + ".gather.questOnly", object.gather().questOnly());
            yaml.set(base + ".visibility.mode", object.visibility().mode().name());
            yaml.set(base + ".visibility.quest", object.visibility().questId());
            yaml.set(base + ".visibility.stage", object.visibility().stageId());
            yaml.set(base + ".onInteract", rawActions(object.onInteract()));
            yaml.set(base + ".onGather", rawActions(object.onGather()));
        }
        try {
            String guide = resourceGuide();
            String body = yaml.saveToString();
            Files.writeString(file.toPath(), guide + body, StandardCharsets.UTF_8);
        } catch (IOException ex) {
            plugin.getLogger().severe("[QuestObjects] Could not save quest_objects.yml: " + ex.getMessage());
        }
    }

    private QuestObject parse(String id, ConfigurationSection section) {
        String world = section.getString("world", "world");
        if (Bukkit.getWorld(world) == null) warn(id + ".world", "world '" + world + "' is not loaded");
        QuestObject.Type type;
        try {
            type = QuestObject.Type.valueOf(section.getString("type", "ITEM_DISPLAY").toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException ex) {
            warn(id + ".type", "unsupported object type");
            return null;
        }
        ConfigurationSection display = section.getConfigurationSection("display");
        if (display == null) {
            warn(id + ".display", "missing display section. Falling back to STONE");
        }
        String materialName = display == null ? null : display.getString("material");
        if (materialName != null && materialName.toLowerCase(Locale.ROOT).startsWith("template:")) {
            if (display != null && !display.contains("itemTemplateId")) {
                display.set("itemTemplateId", materialName.substring("template:".length()));
            }
            materialName = null;
        }
        Material material = materialName == null ? null : Material.matchMaterial(materialName);
        if (material == null && materialName != null && !materialName.isBlank()) {
            warn(id + ".display.material", "invalid material '" + materialName + "'. Falling back to STONE");
        }
        materialName = material == null ? "STONE" : material.name();
        ConfigurationSection interaction = section.getConfigurationSection("interaction");
        ConfigurationSection gather = section.getConfigurationSection("gather");
        ConfigurationSection visibility = section.getConfigurationSection("visibility");
        QuestObject.GatherMode gatherMode = enumValue(QuestObject.GatherMode.class,
                gather == null ? null : gather.getString("mode"), QuestObject.GatherMode.PER_PLAYER,
                id + ".gather.mode");
        QuestObject.VisibilityMode visibilityMode = enumValue(QuestObject.VisibilityMode.class,
                visibility == null ? null : visibility.getString("mode"), QuestObject.VisibilityMode.ALWAYS,
                id + ".visibility.mode");
        int respawnSeconds = gather == null ? 30 : gather.getInt("respawnSeconds", 30);
        if (respawnSeconds < 0) {
            warn(id + ".gather.respawnSeconds", "must not be negative");
            respawnSeconds = 0;
        }
        double configuredScale = display == null ? 1.0 : display.getDouble("scale", 1.0);
        if (configuredScale <= 0) {
            warn(id + ".display.scale", "must be greater than 0. Using 1.0");
            configuredScale = 1.0;
        }
        return new QuestObject(
                id, section.getString("name", readable(id)), type, world,
                section.getDouble("x"), section.getDouble("y"), section.getDouble("z"),
                (float) section.getDouble("yaw"), (float) section.getDouble("pitch"),
                section.getBoolean("enabled", true),
                new QuestObject.Display(
                        display == null ? null : display.getString("itemTemplateId"),
                        materialName,
                        display == null ? null : display.getItemStack("item"),
                        (float) configuredScale,
                        display != null && display.getBoolean("glowing", false)),
                new QuestObject.Interaction(
                        interaction == null ? 3.0 : Math.max(0.5, interaction.getDouble("range", 3.0)),
                        interaction == null || interaction.getBoolean("rightClick", true),
                        interaction != null && interaction.getBoolean("leftClick", false)),
                new QuestObject.Gather(
                        gather != null && gather.getBoolean("enabled", false),
                        respawnSeconds, gatherMode,
                        gather != null && gather.getBoolean("questOnly", false)),
                new QuestObject.Visibility(
                        visibilityMode,
                        visibility == null ? null : visibility.getString("quest"),
                        visibility == null ? null : visibility.getString("stage")),
                actions(section, "onInteract", id),
                actions(section, "onGather", id)
        );
    }

    private List<QuestAreaAction> actions(ConfigurationSection section, String path, String objectId) {
        List<QuestAreaAction> result = new ArrayList<>();
        for (Map<?, ?> raw : section.getMapList(path)) {
            Object typeValue = raw.get("type");
            if (typeValue == null) {
                warn(objectId + "." + path, "action missing type");
                continue;
            }
            try {
                QuestAreaAction.Type type = QuestAreaAction.Type.valueOf(
                        String.valueOf(typeValue).toUpperCase(Locale.ROOT));
                Map<String, Object> values = new LinkedHashMap<>();
                raw.forEach((key, value) -> values.put(String.valueOf(key), value));
                QuestAreaAction action = new QuestAreaAction(type, values);
                validateIntegrationAction(objectId, path, action);
                result.add(action);
            } catch (IllegalArgumentException ex) {
                warn(objectId + "." + path, "invalid action type '" + typeValue + "'");
            }
        }
        return result;
    }

    private void validateIntegrationAction(String objectId, String path, QuestAreaAction action) {
        switch (action.type()) {
            case GIVE_LOOTBAG -> validateConfigured(objectId, path, action, "lootbagId",
                    "loot.yml", "lootbags.bags.");
            case OPEN_SHOP -> validateConfigured(objectId, path, action, "shopId",
                    "shops.yml", "shops.");
            case UNLOCK_TELEPORTER -> validateConfigured(objectId, path, action, "teleporterId",
                    "teleporters.yml", "teleporters.");
            default -> {
            }
        }
    }

    private void validateConfigured(String objectId, String path, QuestAreaAction action, String key,
                                    String fileName, String configPath) {
        Object id = action.values().get(key);
        org.bukkit.configuration.file.YamlConfiguration yaml =
                org.bukkit.configuration.file.YamlConfiguration.loadConfiguration(
                        new java.io.File(plugin.getDataFolder(), fileName));
        if (id == null || String.valueOf(id).isBlank() || !yaml.contains(configPath + id)) {
            warn(objectId + "." + path, action.type() + " has missing or unknown " + key + ": " + id);
        }
    }

    private List<Map<String, Object>> rawActions(List<QuestAreaAction> actions) {
        return actions.stream()
                .map(action -> (Map<String, Object>) new LinkedHashMap<>(action.values()))
                .toList();
    }

    private <T extends Enum<T>> T enumValue(Class<T> type, String value, T fallback, String path) {
        if (value == null) return fallback;
        try {
            return Enum.valueOf(type, value.toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException ex) {
            warn(path, "invalid value '" + value + "'");
            return fallback;
        }
    }

    private void ensureFile() {
        if (!file.exists() && plugin.getResource("quest_objects.yml") != null) {
            plugin.saveResource("quest_objects.yml", false);
        }
    }

    private String resourceGuide() {
        try (var input = plugin.getResource("quest_objects.yml")) {
            if (input == null) return "";
            String text = new String(input.readAllBytes(), StandardCharsets.UTF_8);
            int objectsIndex = text.indexOf("\nobjects:");
            return objectsIndex < 0 ? text + "\n" : text.substring(0, objectsIndex + 1);
        } catch (IOException ex) {
            return "";
        }
    }

    private void warn(String path, String message) {
        plugin.getLogger().warning("[StatsPlugin] quest_objects.yml at objects." + path + ": " + message);
    }

    private String readable(String id) {
        StringBuilder result = new StringBuilder();
        for (String part : id.split("_")) {
            if (part.isBlank()) continue;
            if (!result.isEmpty()) result.append(' ');
            result.append(Character.toUpperCase(part.charAt(0))).append(part.substring(1));
        }
        return result.toString();
    }
}
