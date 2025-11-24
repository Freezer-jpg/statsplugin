package de.deinname.statsplugin.quests;

import java.util.List;

public record QuestItemDropDefinition(
        String questItemId,
        List<String> mobIds,
        List<String> entityTypes,
        double chance,
        boolean onlyIfQuestActive,
        String relatedQuest,
        String objectiveId
) {
    public boolean matchesMob(String mobId) {
        if (mobId == null) return false;
        return mobIds.stream().anyMatch(id -> id.equalsIgnoreCase(mobId));
    }

    public boolean matchesEntityType(String entityType) {
        if (entityType == null) return false;
        return entityTypes.stream().anyMatch(id -> id.equalsIgnoreCase(entityType));
    }
}
