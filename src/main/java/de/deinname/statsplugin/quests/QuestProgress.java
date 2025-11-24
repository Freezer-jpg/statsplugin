package de.deinname.statsplugin.quests;

import java.util.HashMap;
import java.util.Map;

public final class QuestProgress {
    public enum Status {
        ACTIVE,
        READY_TO_CLAIM,
        COMPLETED
    }

    private int amount;
    private Status status = Status.ACTIVE;
    private String currentStageId;
    private final Map<String, Integer> objectiveProgress = new HashMap<>();

    public int amount() { return amount; }
    public void setAmount(int amount) { this.amount = amount; }

    public Status status() { return status; }
    public void setStatus(Status status) { this.status = status == null ? Status.ACTIVE : status; }
    public boolean completed() { return status == Status.COMPLETED; }
    public void setCompleted(boolean completed) { status = completed ? Status.COMPLETED : Status.ACTIVE; }
    public boolean readyToClaim() { return status == Status.READY_TO_CLAIM; }

    public String currentStageId() { return currentStageId; }
    public void setCurrentStageId(String currentStageId) { this.currentStageId = currentStageId; }

    public int objectiveAmount(String objectiveId) {
        if (objectiveId == null || objectiveId.isBlank()) return 0;
        return objectiveProgress.getOrDefault(objectiveId, 0);
    }

    public void setObjectiveAmount(String objectiveId, int amount) {
        if (objectiveId == null || objectiveId.isBlank()) return;
        objectiveProgress.put(objectiveId, Math.max(0, amount));
    }

    public Map<String, Integer> objectiveProgress() {
        return objectiveProgress;
    }
}
