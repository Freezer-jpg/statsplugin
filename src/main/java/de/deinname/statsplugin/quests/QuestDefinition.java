package de.deinname.statsplugin.quests;

import java.util.List;

public interface QuestDefinition {
    String id();
    String title();
    String description();
    int goalAmount(); // 3
    double dropChance(); // 0.50

    default List<QuestObjectiveDefinition> objectives() { return List.of(); }
    default QuestRewardDefinition rewards() { return QuestRewardDefinition.empty(); }
    default String startNpc() { return null; }
    default String endNpc() { return null; }
    default boolean repeatable() { return false; }
    default boolean autoTrackOnAccept() { return true; }
    default int requiredLevel() { return 1; }
    default QuestRequirements requirements() { return QuestRequirements.defaults(requiredLevel()); }
    default boolean isConfigBacked() { return false; }
    default List<QuestStageDefinition> stages() {
        return List.of(new QuestStageDefinition("main", endNpc(), List.of(), objectives(), null, true));
    }
    default List<QuestStartTrigger> startTriggers() { return List.of(); }
}
