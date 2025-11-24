package de.deinname.statsplugin.quests;

import java.util.List;

public record QuestRequirements(int requiredLevel, List<String> completedQuests) {
    public QuestRequirements {
        requiredLevel = Math.max(1, requiredLevel);
        completedQuests = completedQuests == null ? List.of() : List.copyOf(completedQuests);
    }

    public static QuestRequirements defaults(int requiredLevel) {
        return new QuestRequirements(requiredLevel, List.of());
    }
}
