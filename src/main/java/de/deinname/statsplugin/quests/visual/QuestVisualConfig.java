package de.deinname.statsplugin.quests.visual;

import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.util.HashMap;
import java.util.Map;

public record QuestVisualConfig(
        boolean creativeSeesAll,
        boolean markersEnabled,
        String availableMarker,
        String readyMarker,
        String activeMarker,
        boolean showActiveNotReady,
        Map<String, NpcVisualDefinition> npcs
) {
    public static QuestVisualConfig load(JavaPlugin plugin) {
        File file = new File(plugin.getDataFolder(), "quests.yml");
        YamlConfiguration yaml = YamlConfiguration.loadConfiguration(file);
        ConfigurationSection visibilitySection = yaml.getConfigurationSection("npcVisibility");
        ConfigurationSection markerSection = yaml.getConfigurationSection("questMarkers");
        ConfigurationSection npcSection = yaml.getConfigurationSection("npcs");

        Map<String, NpcVisualDefinition> definitions = new HashMap<>();
        if (npcSection != null) {
            for (String npcId : npcSection.getKeys(false)) {
                ConfigurationSection section = npcSection.getConfigurationSection(npcId);
                if (section == null) continue;
                ConfigurationSection visibility = section.getConfigurationSection("visibility");
                definitions.put(npcId, new NpcVisualDefinition(
                        npcId,
                        section.getString("logicalNpc", npcId),
                        visibility == null || visibility.getBoolean("default", true),
                        condition(visibility == null ? null : visibility.getConfigurationSection("showWhen")),
                        condition(visibility == null ? null : visibility.getConfigurationSection("hideWhen"))
                ));
            }
        }

        String available = markerSection == null ? "?" : markerSection.getString("available", "?");
        String ready = markerSection == null ? "?" : markerSection.getString("ready", "?");
        String active = markerSection == null ? "!" : markerSection.getString("active", "!");
        if (available == null || available.isBlank()) {
            plugin.getLogger().warning("[QuestMarkers] Invalid available marker; using '?'.");
            available = "?";
        }
        if (ready == null || ready.isBlank()) {
            plugin.getLogger().warning("[QuestMarkers] Invalid ready marker; using '?'.");
            ready = "?";
        }
        if (active == null || active.isBlank()) {
            plugin.getLogger().warning("[QuestMarkers] Invalid active marker; using '!'.");
            active = "!";
        }

        return new QuestVisualConfig(
                visibilitySection == null || visibilitySection.getBoolean("creativeSeesAll", true),
                markerSection == null || markerSection.getBoolean("enabled", true),
                available,
                ready,
                active,
                markerSection != null && markerSection.getBoolean("showActiveNotReady", false),
                Map.copyOf(definitions)
        );
    }

    public NpcVisualDefinition npc(String npcId) {
        return npcs.getOrDefault(npcId, NpcVisualDefinition.defaultVisible(npcId));
    }

    private static QuestStateCondition condition(ConfigurationSection section) {
        if (section == null) return null;
        String questId = section.getString("quest");
        if (questId == null || questId.isBlank()) return null;
        return new QuestStateCondition(questId, section.getString("stage"));
    }

    public record NpcVisualDefinition(
            String npcId,
            String logicalNpc,
            boolean defaultVisible,
            QuestStateCondition showWhen,
            QuestStateCondition hideWhen
    ) {
        private static NpcVisualDefinition defaultVisible(String npcId) {
            return new NpcVisualDefinition(npcId, npcId, true, null, null);
        }
    }

    public record QuestStateCondition(String questId, String stageId) {
    }
}
