package de.deinname.statsplugin.quests;

import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.io.IOException;
import java.util.*;

public final class QuestStorage {

    private final JavaPlugin plugin;
    private final File legacyQuestFile;
    private final File progressFile;

    public QuestStorage(JavaPlugin plugin) {
        this.plugin = plugin;
        this.legacyQuestFile = new File(plugin.getDataFolder(), "quests.yml");
        this.progressFile = new File(plugin.getDataFolder(), "quest-progress.yml");
    }

    public void load(QuestManager qm) {
        QuestConfigLoader loader = new QuestConfigLoader(plugin);
        loader.loadDefinitions(qm);
        qm.setItemDrops(loader.loadDrops());
        File source = progressFile.exists() ? progressFile : legacyQuestFile;
        if (!source.exists()) return;
        YamlConfiguration yml = YamlConfiguration.loadConfiguration(source);

        // progress
        if (yml.isConfigurationSection("progress")) {
            for (String uuidStr : Objects.requireNonNull(yml.getConfigurationSection("progress")).getKeys(false)) {
                UUID uuid;
                try { uuid = UUID.fromString(uuidStr); } catch (Exception ex) { continue; }

                var sec = yml.getConfigurationSection("progress." + uuidStr);
                if (sec == null) continue;

                for (String qid : sec.getKeys(false)) {
                    int amount = sec.getInt(qid + ".amount", 0);
                    boolean completed = sec.getBoolean(qid + ".completed", false);
                    String statusText = sec.getString(qid + ".status");

                    QuestProgress qp = qm.getOrCreate(uuid, qid);
                    qp.setAmount(amount);
                    if (statusText != null) {
                        try {
                            qp.setStatus(QuestProgress.Status.valueOf(statusText.toUpperCase(Locale.ROOT)));
                        } catch (IllegalArgumentException ex) {
                            qp.setCompleted(completed);
                        }
                    } else {
                        qp.setCompleted(completed);
                    }
                    qp.setCurrentStageId(sec.getString(qid + ".currentStage"));

                    var objectives = sec.getConfigurationSection(qid + ".objectives");
                    if (objectives != null) {
                        for (String objectiveId : objectives.getKeys(false)) {
                            qp.setObjectiveAmount(objectiveId, objectives.getInt(objectiveId, 0));
                        }
                    } else {
                        QuestObjectiveDefinition primary = primaryObjective(qm.def(qid));
                        if (primary != null && amount > 0) {
                            qp.setObjectiveAmount(primary.id(), amount);
                        }
                    }
                }
            }
        }

        // tracked (max 3)
        if (yml.isConfigurationSection("tracked")) {
            for (String uuidStr : Objects.requireNonNull(yml.getConfigurationSection("tracked")).getKeys(false)) {
                UUID uuid;
                try { uuid = UUID.fromString(uuidStr); } catch (Exception ex) { continue; }
                List<String> list = yml.getStringList("tracked." + uuidStr);
                for (String q : list) qm.track(uuid, q);
            }
        }
    }

    public void save(QuestManager qm) {
        YamlConfiguration yml = new YamlConfiguration();
        yml.options().setHeader(List.of(
                "This file is managed by the plugin.",
                "Do not edit while the server is running."
        ));

        // progress
        for (UUID uuid : qm.getAllPlayersWithProgress()) {
            for (var entry : qm.getProgressMap(uuid).entrySet()) {
                String qid = entry.getKey();
                QuestProgress qp = entry.getValue();
                String base = "progress." + uuid + "." + qid;
                yml.set(base + ".amount", qp.amount());
                yml.set(base + ".completed", qp.completed());
                yml.set(base + ".status", qp.status().name());
                yml.set(base + ".currentStage", qp.currentStageId());
                for (var objective : qp.objectiveProgress().entrySet()) {
                    yml.set(base + ".objectives." + objective.getKey(), objective.getValue());
                }
            }
        }

        // tracked
        for (UUID uuid : qm.getAllPlayersWithTracked()) {
            yml.set("tracked." + uuid, qm.getTracked(uuid));
        }

        try {
            if (!plugin.getDataFolder().exists()) plugin.getDataFolder().mkdirs();
            yml.save(progressFile);
        } catch (IOException e) {
            plugin.getLogger().severe("Could not save quest-progress.yml: " + e.getMessage());
        }
    }

    public void reloadDefinitions(QuestManager qm) {
        QuestConfigLoader loader = new QuestConfigLoader(plugin);
        loader.loadDefinitions(qm);
        qm.setItemDrops(loader.loadDrops());
    }

    private QuestObjectiveDefinition primaryObjective(QuestDefinition def) {
        if (def instanceof ConfigQuestDefinition config) return config.primaryObjective();
        return null;
    }
}
