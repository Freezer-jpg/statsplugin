package de.deinname.statsplugin.quests;

public record QuestStartTrigger(Type type, String areaId, String objectId) {
    public enum Type {
        ENTER_AREA,
        INTERACT_OBJECT
    }
}
