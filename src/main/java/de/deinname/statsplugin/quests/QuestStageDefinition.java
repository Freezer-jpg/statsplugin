package de.deinname.statsplugin.quests;

import java.util.List;

public record QuestStageDefinition(
        String id,
        String npcId,
        List<QuestDialogueLine> dialogue,
        List<QuestObjectiveDefinition> objectives,
        String nextStage,
        boolean complete
) {
    public QuestStageDefinition {
        dialogue = dialogue == null ? List.of() : List.copyOf(dialogue);
        objectives = objectives == null ? List.of() : List.copyOf(objectives);
    }
}
