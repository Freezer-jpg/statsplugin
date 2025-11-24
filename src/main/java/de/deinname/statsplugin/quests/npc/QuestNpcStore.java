package de.deinname.statsplugin.quests.npc;

import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.EntityType;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.Map;

public final class QuestNpcStore {

    private final JavaPlugin plugin;
    private final File file;

    public QuestNpcStore(JavaPlugin plugin) {
        this.plugin = plugin;
        this.file = new File(plugin.getDataFolder(), "quest_npcs.yml");
    }

    public Map<String, QuestNpcDefinition> load() {
        Map<String, QuestNpcDefinition> result = new LinkedHashMap<>();
        YamlConfiguration yaml = YamlConfiguration.loadConfiguration(file);
        ConfigurationSection section = yaml.getConfigurationSection("npcs");
        if (section == null) return result;

        for (String npcId : section.getKeys(false)) {
            ConfigurationSection npc = section.getConfigurationSection(npcId);
            if (npc == null) continue;
            if (result.containsKey(npcId)) {
                plugin.getLogger().warning("[QuestNPC] Duplicate stored npcId: " + npcId);
                continue;
            }
            EntityType type;
            try {
                type = EntityType.valueOf(npc.getString("entityType", "VILLAGER").toUpperCase());
            } catch (IllegalArgumentException ex) {
                plugin.getLogger().warning("[QuestNPC] Invalid entityType for " + npcId + "; using VILLAGER.");
                type = EntityType.VILLAGER;
            }
            result.put(npcId, new QuestNpcDefinition(
                    npcId,
                    npc.getString("logicalNpc", npcId),
                    npc.getString("name", readable(npcId)),
                    type,
                    npc.getString("world", "world"),
                    npc.getDouble("x"),
                    npc.getDouble("y"),
                    npc.getDouble("z"),
                    (float) npc.getDouble("yaw"),
                    (float) npc.getDouble("pitch")
            ));
        }
        return result;
    }

    public void save(Map<String, QuestNpcDefinition> definitions) {
        YamlConfiguration yaml = new YamlConfiguration();
        yaml.options().setHeader(java.util.List.of(
                "Physical quest NPC locations. Quest logic and visibility remain in quests.yml.",
                "Managed through /questnpc; edit manually only while the server is stopped."
        ));
        for (QuestNpcDefinition definition : definitions.values()) {
            String base = "npcs." + definition.npcId();
            yaml.set(base + ".logicalNpc", definition.logicalNpc());
            yaml.set(base + ".name", definition.name());
            yaml.set(base + ".entityType", definition.entityType().name());
            yaml.set(base + ".world", definition.worldName());
            yaml.set(base + ".x", definition.x());
            yaml.set(base + ".y", definition.y());
            yaml.set(base + ".z", definition.z());
            yaml.set(base + ".yaw", definition.yaw());
            yaml.set(base + ".pitch", definition.pitch());
        }
        try {
            if (!plugin.getDataFolder().exists()) plugin.getDataFolder().mkdirs();
            yaml.save(file);
        } catch (IOException ex) {
            plugin.getLogger().severe("[QuestNPC] Could not save quest_npcs.yml: " + ex.getMessage());
        }
    }

    private static String readable(String id) {
        StringBuilder result = new StringBuilder();
        for (String part : id.split("_")) {
            if (part.isBlank()) continue;
            if (!result.isEmpty()) result.append(' ');
            result.append(Character.toUpperCase(part.charAt(0))).append(part.substring(1));
        }
        return result.toString();
    }
}
