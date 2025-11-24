package de.deinname.statsplugin.quests;

public record QuestAvailability(
        boolean available,
        Reason reason,
        String missingQuestId,
        int requiredLevel
) {
    public enum Reason {
        AVAILABLE,
        UNKNOWN_QUEST,
        ALREADY_ACTIVE,
        ALREADY_COMPLETED,
        MISSING_COMPLETED_QUEST,
        LEVEL_TOO_LOW
    }

    public static QuestAvailability allowed() {
        return new QuestAvailability(true, Reason.AVAILABLE, null, 0);
    }

    public static QuestAvailability unavailable(Reason reason) {
        return new QuestAvailability(false, reason, null, 0);
    }

    public String message() {
        return switch (reason) {
            case ALREADY_ACTIVE -> "You already have this quest active.";
            case ALREADY_COMPLETED -> "You have already completed this quest.";
            case MISSING_COMPLETED_QUEST -> "You must complete " + missingQuestId + " first.";
            case LEVEL_TOO_LOW -> "You need level " + requiredLevel + " to accept this quest.";
            case UNKNOWN_QUEST -> "Unknown quest.";
            case AVAILABLE -> "";
        };
    }
}
