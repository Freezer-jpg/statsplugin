package de.deinname.statsplugin.core;

import org.bukkit.NamespacedKey;
import org.bukkit.plugin.java.JavaPlugin;

public class PluginKeys {

    public final NamespacedKey LOOTBAG_ID;
    public final NamespacedKey MOUNT_ID;
    public final NamespacedKey MOUNT_OWNER;
    public final NamespacedKey QUEST_ITEM_ID;
    public final NamespacedKey QUEST_OBJECT_ID;
    public final NamespacedKey ITEM_TEMPLATE_ID;

    public PluginKeys(JavaPlugin plugin) {
        LOOTBAG_ID = new NamespacedKey(plugin, "lootbag_id");
        MOUNT_ID = new NamespacedKey(plugin, "mount_id");
        MOUNT_OWNER = new NamespacedKey(plugin, "mount_owner");
        QUEST_ITEM_ID = new NamespacedKey(plugin, "quest_item_id");
        QUEST_OBJECT_ID = new NamespacedKey(plugin, "quest_object_id");
        ITEM_TEMPLATE_ID = new NamespacedKey(plugin, "item_template_id");
    }
}
