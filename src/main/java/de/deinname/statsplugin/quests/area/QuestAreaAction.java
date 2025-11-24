package de.deinname.statsplugin.quests.area;

import java.util.Map;

public record QuestAreaAction(Type type, Map<String, Object> values) {
    public enum Type {
        MESSAGE,
        TITLE,
        SOUND,
        PARTICLE,
        POTION_EFFECT,
        TELEPORT,
        START_QUEST,
        COMPLETE_OBJECTIVE,
        GIVE_ITEM_TEMPLATE,
        GIVE_QUEST_ITEM,
        GIVE_LOOTBAG,
        OPEN_SHOP,
        GIVE_XP,
        GIVE_CURRENCY,
        SET_SPAWNPOINT_ENABLED,
        UNLOCK_TELEPORTER,
        RUN_CONSOLE_COMMAND,
        RUN_PLAYER_COMMAND
    }

    public QuestAreaAction {
        values = values == null ? Map.of() : Map.copyOf(values);
    }
}
