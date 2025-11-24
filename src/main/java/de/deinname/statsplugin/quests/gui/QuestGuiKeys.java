package de.deinname.statsplugin.quests.gui;

import org.bukkit.NamespacedKey;
import org.bukkit.plugin.java.JavaPlugin;

public final class QuestGuiKeys {
    public final NamespacedKey questIdKey;

    public QuestGuiKeys(JavaPlugin plugin) {
        this.questIdKey = new NamespacedKey(plugin, "quest_gui_id");
    }
}
