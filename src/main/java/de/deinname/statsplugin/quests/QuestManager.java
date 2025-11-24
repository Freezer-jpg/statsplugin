package de.deinname.statsplugin.quests;

import de.deinname.statsplugin.StatsManager;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.ToIntBiFunction;

public final class QuestManager {

    private static final int MAX_TRACKED_QUESTS = 3;

    private final Map<UUID, Map<String, QuestProgress>> progress = new HashMap<>();
    private final Map<UUID, LinkedHashSet<String>> tracked = new HashMap<>();
    private final Map<UUID, Long> revisions = new HashMap<>();
    private final Map<String, QuestDefinition> definitions = new HashMap<>();
    private List<QuestItemDropDefinition> itemDrops = List.of();
    private Consumer<UUID> visualUpdater = ignored -> {};
    private Runnable persistenceSaver = () -> {};
    private Consumer<Player> itemObjectiveRefresher = ignored -> {};
    private Consumer<Player> persistentObjectiveRefresher = ignored -> {};
    private ToIntBiFunction<Player, QuestObjectiveDefinition> itemObjectiveCounter = (player, objective) -> -1;
    private de.deinname.statsplugin.quests.integration.QuestIntegrationService integrations;
    private JavaPlugin plugin;
    private StatsManager statsManager;

    public void setAvailabilityServices(JavaPlugin plugin, StatsManager statsManager) {
        this.plugin = plugin;
        this.statsManager = statsManager;
    }

    public void setVisualUpdater(Consumer<UUID> visualUpdater) {
        this.visualUpdater = visualUpdater == null ? ignored -> {} : visualUpdater;
    }

    public void setPersistenceSaver(Runnable persistenceSaver) {
        this.persistenceSaver = persistenceSaver == null ? () -> {} : persistenceSaver;
    }

    public void setItemObjectiveServices(Consumer<Player> refresher,
                                         ToIntBiFunction<Player, QuestObjectiveDefinition> counter) {
        this.itemObjectiveRefresher = refresher == null ? ignored -> {} : refresher;
        this.itemObjectiveCounter = counter == null ? (player, objective) -> -1 : counter;
    }

    public void setIntegrations(de.deinname.statsplugin.quests.integration.QuestIntegrationService integrations) {
        this.integrations = integrations;
        this.persistentObjectiveRefresher = integrations == null
                ? ignored -> {}
                : integrations::refreshPersistentObjectives;
    }

    public de.deinname.statsplugin.quests.integration.QuestIntegrationService integrations() {
        return integrations;
    }

    public void register(QuestDefinition definition) {
        definitions.put(definition.id(), definition);
    }

    public void clearConfigDefinitions() {
        definitions.entrySet().removeIf(entry -> entry.getValue().isConfigBacked());
    }

    public QuestDefinition def(String id) {
        return definitions.get(id);
    }

    public Collection<QuestDefinition> allDefs() {
        return definitions.values();
    }

    public void setItemDrops(List<QuestItemDropDefinition> drops) {
        itemDrops = drops == null ? List.of() : List.copyOf(drops);
    }

    public List<QuestItemDropDefinition> itemDrops() {
        return itemDrops;
    }

    public boolean hasQuest(UUID playerId, String questId) {
        return progress.getOrDefault(playerId, Map.of()).containsKey(questId);
    }

    public QuestProgress getOrCreate(UUID playerId, String questId) {
        return progress.computeIfAbsent(playerId, ignored -> new HashMap<>())
                .computeIfAbsent(questId, ignored -> new QuestProgress());
    }

    public QuestProgress get(UUID playerId, String questId) {
        return progress.getOrDefault(playerId, Map.of()).get(questId);
    }

    public QuestAvailability checkAvailability(Player player, QuestDefinition definition) {
        if (definition == null) return QuestAvailability.unavailable(QuestAvailability.Reason.UNKNOWN_QUEST);

        UUID playerId = player.getUniqueId();
        QuestProgress existing = get(playerId, definition.id());
        boolean active = existing != null && existing.status() != QuestProgress.Status.COMPLETED;
        boolean completed = existing != null && existing.completed();
        if (active) {
            return debugAvailability(player, definition,
                    QuestAvailability.unavailable(QuestAvailability.Reason.ALREADY_ACTIVE), active, completed);
        }
        if (completed && !definition.repeatable()) {
            return debugAvailability(player, definition,
                    QuestAvailability.unavailable(QuestAvailability.Reason.ALREADY_COMPLETED), active, completed);
        }

        for (String requiredQuestId : definition.requirements().completedQuests()) {
            if (!isCompleted(playerId, requiredQuestId)) {
                QuestAvailability result = new QuestAvailability(
                        false,
                        QuestAvailability.Reason.MISSING_COMPLETED_QUEST,
                        requiredQuestId,
                        0
                );
                return debugAvailability(player, definition, result, active, completed);
            }
        }

        int requiredLevel = definition.requirements().requiredLevel();
        int playerLevel = statsManager == null ? 1 : statsManager.getLevel(player).getLevel();
        if (playerLevel < requiredLevel) {
            QuestAvailability result = new QuestAvailability(
                    false,
                    QuestAvailability.Reason.LEVEL_TOO_LOW,
                    null,
                    requiredLevel
            );
            return debugAvailability(player, definition, result, active, completed);
        }
        return debugAvailability(player, definition, QuestAvailability.allowed(), active, completed);
    }

    public QuestAvailability accept(Player player, String questId) {
        QuestDefinition definition = def(questId);
        QuestAvailability availability = checkAvailability(player, definition);
        if (!availability.available()) return availability;

        UUID playerId = player.getUniqueId();
        QuestProgress existing = get(playerId, questId);

        QuestProgress questProgress = getOrCreate(playerId, questId);
        questProgress.setStatus(QuestProgress.Status.ACTIVE);
        questProgress.setAmount(0);
        questProgress.objectiveProgress().clear();
        questProgress.setCurrentStageId(firstStageId(definition));
        for (QuestObjectiveDefinition objective : currentObjectives(playerId, questId)) {
            questProgress.setObjectiveAmount(objective.id(), 0);
        }

        if (definition.autoTrackOnAccept()) {
            track(playerId, questId);
        }
        touch(playerId);
        itemObjectiveRefresher.accept(player);
        persistentObjectiveRefresher.accept(player);
        return QuestAvailability.allowed();
    }

    public void complete(UUID playerId, String questId) {
        QuestProgress questProgress = getOrCreate(playerId, questId);
        questProgress.setStatus(QuestProgress.Status.COMPLETED);
        untrack(playerId, questId);
        touch(playerId);
        persistenceSaver.run();
    }

    public boolean isCompleted(UUID playerId, String questId) {
        QuestProgress questProgress = get(playerId, questId);
        return questProgress != null && questProgress.completed();
    }

    public boolean isReadyToClaim(UUID playerId, String questId) {
        QuestProgress questProgress = get(playerId, questId);
        return questProgress != null && questProgress.readyToClaim();
    }

    public boolean isActive(UUID playerId, String questId) {
        QuestProgress questProgress = get(playerId, questId);
        return questProgress != null && questProgress.status() == QuestProgress.Status.ACTIVE;
    }

    public void saveProgress() {
        persistenceSaver.run();
    }

    public void refreshItemObjectives(Player player) {
        itemObjectiveRefresher.accept(player);
    }

    public void refreshVisuals(Player player) {
        if (player != null) visualUpdater.accept(player.getUniqueId());
    }

    public void refreshPersistentObjectives(Player player) {
        persistentObjectiveRefresher.accept(player);
    }

    public QuestStageDefinition currentStage(UUID playerId, String questId) {
        QuestDefinition definition = def(questId);
        QuestProgress questProgress = get(playerId, questId);
        if (definition == null || questProgress == null) return null;

        String currentStageId = questProgress.currentStageId();
        if (currentStageId == null) {
            currentStageId = firstStageId(definition);
            questProgress.setCurrentStageId(currentStageId);
        }

        for (QuestStageDefinition stage : definition.stages()) {
            if (stage.id().equalsIgnoreCase(currentStageId)) return stage;
        }
        return definition.stages().isEmpty() ? null : definition.stages().get(0);
    }

    public List<QuestObjectiveDefinition> currentObjectives(UUID playerId, String questId) {
        QuestStageDefinition stage = currentStage(playerId, questId);
        return stage == null ? List.of() : stage.objectives();
    }

    public boolean isObjectiveInCurrentStage(UUID playerId, String questId, String objectiveId) {
        return currentObjectives(playerId, questId).stream()
                .anyMatch(objective -> objective.id().equalsIgnoreCase(objectiveId));
    }

    public int getAmount(UUID playerId, String questId) {
        QuestObjectiveDefinition primary = currentObjectives(playerId, questId).stream().findFirst().orElse(null);
        if (primary != null) return getObjectiveAmount(playerId, questId, primary.id());
        QuestProgress questProgress = get(playerId, questId);
        return questProgress == null ? 0 : questProgress.amount();
    }

    public void setAmount(UUID playerId, String questId, int amount) {
        QuestProgress questProgress = getOrCreate(playerId, questId);
        questProgress.setAmount(amount);
        QuestObjectiveDefinition primary = currentObjectives(playerId, questId).stream().findFirst().orElse(null);
        if (primary != null) questProgress.setObjectiveAmount(primary.id(), amount);
        touch(playerId);
    }

    public int getObjectiveAmount(UUID playerId, String questId, String objectiveId) {
        QuestProgress questProgress = get(playerId, questId);
        return questProgress == null ? 0 : questProgress.objectiveAmount(objectiveId);
    }

    public void setObjectiveAmount(UUID playerId, String questId, String objectiveId, int amount) {
        QuestProgress questProgress = getOrCreate(playerId, questId);
        questProgress.setObjectiveAmount(objectiveId, amount);
        touch(playerId);
    }

    public boolean incrementObjective(UUID playerId, String questId, String objectiveId, int amount, int max) {
        QuestProgress questProgress = get(playerId, questId);
        if (questProgress == null || questProgress.status() != QuestProgress.Status.ACTIVE) return false;
        if (!isObjectiveInCurrentStage(playerId, questId, objectiveId)) return false;

        int current = getObjectiveAmount(playerId, questId, objectiveId);
        if (current >= max) return false;
        setObjectiveAmount(playerId, questId, objectiveId, Math.min(max, current + Math.max(1, amount)));
        return true;
    }

    public boolean advanceStageIfComplete(Player player, String questId, QuestItemService questItems) {
        return checkStageCompletionAndAdvance(player, questId, questItems) == StageCompletionResult.ADVANCED;
    }

    public StageCompletionResult checkStageCompletionAndAdvance(Player player, String questId,
                                                                 QuestItemService questItems) {
        QuestProgress questProgress = get(player.getUniqueId(), questId);
        if (questProgress == null || questProgress.status() != QuestProgress.Status.ACTIVE) {
            return StageCompletionResult.NONE;
        }
        QuestStageDefinition stage = currentStage(player.getUniqueId(), questId);
        if (stage == null || !areObjectivesComplete(player, questId, stage.objectives(), questItems)) {
            return StageCompletionResult.NONE;
        }
        if (stage.complete() || stage.nextStage() == null || stage.nextStage().isBlank()) {
            questProgress.setStatus(QuestProgress.Status.READY_TO_CLAIM);
            untrack(player.getUniqueId(), questId);
            touch(player.getUniqueId());
            persistenceSaver.run();
            QuestDefinition definition = def(questId);
            player.sendMessage("§aQuest ready to claim: §f"
                    + (definition == null ? questId : definition.title()));
            return StageCompletionResult.READY_TO_CLAIM;
        }

        questProgress.setCurrentStageId(stage.nextStage());
        for (QuestObjectiveDefinition objective : currentObjectives(player.getUniqueId(), questId)) {
            questProgress.setObjectiveAmount(objective.id(), 0);
        }
        touch(player.getUniqueId());
        persistenceSaver.run();
        itemObjectiveRefresher.accept(player);
        persistentObjectiveRefresher.accept(player);
        return StageCompletionResult.ADVANCED;
    }

    public boolean isReadyToTurnIn(UUID playerId, String questId, Player player, QuestItemService questItems) {
        return isReadyToClaim(playerId, questId);
    }

    public boolean isCurrentStageComplete(Player player, String questId, QuestItemService questItems) {
        QuestStageDefinition stage = currentStage(player.getUniqueId(), questId);
        return stage != null && areObjectivesComplete(player, questId, stage.objectives(), questItems);
    }

    public boolean removeTurnInItems(Player player, String questId, QuestItemService questItems) {
        QuestDefinition definition = def(questId);
        if (definition == null) return false;

        for (QuestObjectiveDefinition objective : definition.objectives()) {
            if (objective.type() != QuestObjectiveDefinition.Type.COLLECT_ITEM) continue;
            if (questItems.countQuestItems(player, objective.questItemId()) < objective.requiredAmount()) return false;
        }
        for (QuestObjectiveDefinition objective : definition.objectives()) {
            if (objective.type() == QuestObjectiveDefinition.Type.COLLECT_ITEM) {
                questItems.removeQuestItems(player, objective.questItemId(), objective.requiredAmount());
            }
        }
        return true;
    }

    public int getDisplayObjectiveAmount(Player player, String questId, QuestObjectiveDefinition objective) {
        int actual = itemObjectiveCounter.applyAsInt(player, objective);
        if (actual >= 0) return Math.min(objective.requiredAmount(), actual);
        if (objective.type() == QuestObjectiveDefinition.Type.COLLECT_ITEM) {
            QuestItemService questItems = new QuestItemService(
                    org.bukkit.plugin.java.JavaPlugin.getProvidingPlugin(QuestManager.class)
            );
            return Math.min(objective.requiredAmount(), questItems.countQuestItems(player, objective.questItemId()));
        }
        return Math.min(objective.requiredAmount(), getObjectiveAmount(player.getUniqueId(), questId, objective.id()));
    }

    public List<String> getTracked(UUID playerId) {
        LinkedHashSet<String> set = tracked.get(playerId);
        if (set == null) return List.of();
        set.removeIf(questId -> !hasQuest(playerId, questId)
                || isCompleted(playerId, questId) || isReadyToClaim(playerId, questId));
        return new ArrayList<>(set);
    }

    public boolean isTracked(UUID playerId, String questId) {
        return tracked.getOrDefault(playerId, new LinkedHashSet<>()).contains(questId);
    }

    public boolean track(UUID playerId, String questId) {
        if (!hasQuest(playerId, questId) || isCompleted(playerId, questId) || isReadyToClaim(playerId, questId)) return false;
        LinkedHashSet<String> set = tracked.computeIfAbsent(playerId, ignored -> new LinkedHashSet<>());
        if (set.contains(questId)) return true;
        if (set.size() >= MAX_TRACKED_QUESTS) return false;
        set.add(questId);
        touch(playerId);
        return true;
    }

    public void untrack(UUID playerId, String questId) {
        LinkedHashSet<String> set = tracked.get(playerId);
        if (set == null) return;
        if (set.remove(questId)) touch(playerId);
        if (set.isEmpty()) tracked.remove(playerId);
    }

    public void resetAll(UUID playerId) {
        progress.remove(playerId);
        tracked.remove(playerId);
        touch(playerId);
    }

    public void resetQuest(UUID playerId, String questId) {
        Map<String, QuestProgress> playerProgress = progress.get(playerId);
        if (playerProgress != null) {
            playerProgress.remove(questId);
            if (playerProgress.isEmpty()) progress.remove(playerId);
        }
        untrack(playerId, questId);
        touch(playerId);
    }

    public long revision(UUID playerId) {
        return revisions.getOrDefault(playerId, 0L);
    }

    public Set<UUID> getAllPlayersWithProgress() { return progress.keySet(); }
    public Map<String, QuestProgress> getProgressMap(UUID playerId) { return progress.getOrDefault(playerId, Map.of()); }
    public Set<UUID> getAllPlayersWithTracked() { return tracked.keySet(); }
    public Map<String, QuestProgress> getProgressMapUnsafe(UUID playerId) { return progress.getOrDefault(playerId, Map.of()); }

    private boolean areObjectivesComplete(Player player, String questId, List<QuestObjectiveDefinition> objectives,
                                          QuestItemService questItems) {
        for (QuestObjectiveDefinition objective : objectives) {
            int actual = itemObjectiveCounter.applyAsInt(player, objective);
            if (actual >= 0) {
                if (actual < objective.requiredAmount()) return false;
            } else if (objective.type() == QuestObjectiveDefinition.Type.COLLECT_ITEM) {
                if (questItems.countQuestItems(player, objective.questItemId()) < objective.requiredAmount()) return false;
            } else if (getObjectiveAmount(player.getUniqueId(), questId, objective.id()) < objective.requiredAmount()) {
                return false;
            }
        }
        return true;
    }

    private String firstStageId(QuestDefinition definition) {
        return definition.stages().isEmpty() ? "main" : definition.stages().get(0).id();
    }

    private void touch(UUID playerId) {
        revisions.merge(playerId, 1L, Long::sum);
        visualUpdater.accept(playerId);
    }

    private QuestAvailability debugAvailability(Player player, QuestDefinition definition,
                                                QuestAvailability result, boolean active, boolean completed) {
        if (plugin != null && plugin.getConfig().getBoolean("debug.questAvailability", false)) {
            int level = statsManager == null ? 1 : statsManager.getLevel(player).getLevel();
            plugin.getLogger().info("[QuestAvailability] quest=" + definition.id()
                    + " player=" + player.getName()
                    + " active=" + active
                    + " completed=" + completed
                    + " repeatable=" + definition.repeatable()
                    + " completedRequirements=" + definition.requirements().completedQuests()
                    + " level=" + level + "/" + definition.requirements().requiredLevel()
                    + " result=" + result.reason());
        }
        return result;
    }

    public enum StageCompletionResult {
        NONE,
        ADVANCED,
        READY_TO_CLAIM
    }
}
