package de.deinname.statsplugin.combat;

import org.bukkit.NamespacedKey;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.UUID;

public final class LastHitTracker {

    private final NamespacedKey keyUuid;
    private final NamespacedKey keyTime;

    public LastHitTracker(JavaPlugin plugin) {
        this.keyUuid = new NamespacedKey(plugin, "last_hit_uuid");
        this.keyTime = new NamespacedKey(plugin, "last_hit_time");
    }

    public void mark(Entity e, Player p) {
        e.getPersistentDataContainer().set(keyUuid, PersistentDataType.STRING, p.getUniqueId().toString());
        e.getPersistentDataContainer().set(keyTime, PersistentDataType.LONG, System.currentTimeMillis());
    }

    public Player resolve(Entity e, JavaPlugin plugin, long maxAgeMs) {
        String u = e.getPersistentDataContainer().get(keyUuid, PersistentDataType.STRING);
        Long t = e.getPersistentDataContainer().get(keyTime, PersistentDataType.LONG);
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
