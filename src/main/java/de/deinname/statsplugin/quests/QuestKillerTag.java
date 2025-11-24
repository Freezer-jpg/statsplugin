package de.deinname.statsplugin.quests;

import org.bukkit.NamespacedKey;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.UUID;

public final class QuestKillerTag {

    private final NamespacedKey keyUuid;
    private final NamespacedKey keyTime;

    public QuestKillerTag(JavaPlugin plugin) {
        this.keyUuid = new NamespacedKey(plugin, "quest_killer_uuid");
        this.keyTime = new NamespacedKey(plugin, "quest_killer_time");
    }

    public void mark(Entity mob, Player player) {
        mob.getPersistentDataContainer().set(keyUuid, PersistentDataType.STRING, player.getUniqueId().toString());
        mob.getPersistentDataContainer().set(keyTime, PersistentDataType.LONG, System.currentTimeMillis());
    }

    public Player resolve(Entity mob, JavaPlugin plugin, long maxAgeMs) {
        String u = mob.getPersistentDataContainer().get(keyUuid, PersistentDataType.STRING);
        Long t = mob.getPersistentDataContainer().get(keyTime, PersistentDataType.LONG);
        if (u == null || t == null) return null;
        if (System.currentTimeMillis() - t > maxAgeMs) return null;

        try {
            UUID uuid = UUID.fromString(u);
            return plugin.getServer().getPlayer(uuid);
        } catch (Exception ex) {
            return null;
        }
    }
}
