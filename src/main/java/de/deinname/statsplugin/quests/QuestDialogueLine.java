package de.deinname.statsplugin.quests;

import java.util.List;

public record QuestDialogueLine(String speaker, List<String> text) {
    public QuestDialogueLine {
        text = text == null ? List.of() : List.copyOf(text);
    }
}
