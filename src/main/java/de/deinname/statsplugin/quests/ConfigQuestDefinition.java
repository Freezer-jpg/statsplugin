package de.deinname.statsplugin.quests;

import java.util.List;

public final class ConfigQuestDefinition implements QuestDefinition {
    private final String id;
    private final String name;
    private final List<String> description;
    private final String startNpc;
    private final String endNpc;
    private final boolean repeatable;
    private final boolean autoTrackOnAccept;
    private final int requiredLevel;
    private final QuestRequirements requirements;
    private final List<QuestObjectiveDefinition> objectives;
    private final List<QuestStageDefinition> stages;
    private final QuestRewardDefinition rewards;
    private final List<QuestStartTrigger> startTriggers;

    public ConfigQuestDefinition(
            String id,
            String name,
            List<String> description,
            String startNpc,
            String endNpc,
            boolean repeatable,
            boolean autoTrackOnAccept,
            int requiredLevel,
            QuestRequirements requirements,
            List<QuestObjectiveDefinition> objectives,
            List<QuestStageDefinition> stages,
            List<QuestStartTrigger> startTriggers,
            QuestRewardDefinition rewards
    ) {
        this.id = id;
        this.name = name == null || name.isBlank() ? id : name;
        this.description = description == null ? List.of() : List.copyOf(description);
        this.startNpc = startNpc;
        this.endNpc = endNpc;
        this.repeatable = repeatable;
        this.autoTrackOnAccept = autoTrackOnAccept;
        this.requiredLevel = Math.max(1, requiredLevel);
        this.requirements = requirements == null
                ? QuestRequirements.defaults(this.requiredLevel)
                : requirements;
        List<QuestObjectiveDefinition> simpleObjectives = objectives == null ? List.of() : List.copyOf(objectives);
        this.stages = stages == null || stages.isEmpty()
                ? List.of(new QuestStageDefinition("main", endNpc, List.of(), simpleObjectives, null, true))
                : List.copyOf(stages);
        this.objectives = this.stages.stream().flatMap(stage -> stage.objectives().stream()).toList();
        this.startTriggers = startTriggers == null ? List.of() : List.copyOf(startTriggers);
        this.rewards = rewards == null ? QuestRewardDefinition.empty() : rewards;
    }

    @Override public String id() { return id; }
    @Override public String title() { return name; }
    @Override public String description() { return String.join(" ", description); }
    public List<String> descriptionLines() { return description; }
    @Override public int goalAmount() {
        return primaryObjective() == null ? 1 : primaryObjective().requiredAmount();
    }
    @Override public double dropChance() { return 0.0; }
    @Override public List<QuestObjectiveDefinition> objectives() { return objectives; }
    @Override public QuestRewardDefinition rewards() { return rewards; }
    @Override public String startNpc() { return startNpc; }
    @Override public String endNpc() { return endNpc; }
    @Override public boolean repeatable() { return repeatable; }
    @Override public boolean autoTrackOnAccept() { return autoTrackOnAccept; }
    @Override public int requiredLevel() { return requiredLevel; }
    @Override public QuestRequirements requirements() { return requirements; }
    @Override public boolean isConfigBacked() { return true; }
    @Override public List<QuestStageDefinition> stages() { return stages; }
    @Override public List<QuestStartTrigger> startTriggers() { return startTriggers; }

    public QuestObjectiveDefinition primaryObjective() {
        return objectives.stream()
                .filter(objective -> objective.type() == QuestObjectiveDefinition.Type.COLLECT_ITEM)
                .findFirst()
                .orElseGet(() -> objectives.isEmpty() ? null : objectives.get(0));
    }
}
