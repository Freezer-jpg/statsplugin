package de.deinname.statsplugin.combat;

import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Simple combat-tag tracker.
 * A player is considered "in combat" for N seconds after dealing or receiving damage (EntityDamageByEntityEvent).
 */
public final class CombatTagService {

    private final JavaPlugin plugin;
    private final Map<UUID, Long> lastCombat = new ConcurrentHashMap<>();

    public CombatTagService(JavaPlugin plugin) {
        this.plugin = plugin;
    }

    public void tag(Player p) {
        if (p == null) return;
        lastCombat.put(p.getUniqueId(), System.currentTimeMillis());
    }

    public void clear(Player p) {
        if (p == null) return;
        lastCombat.remove(p.getUniqueId());
    }

    public boolean isInCombat(Player p) {
        if (p == null) return false;
        Long t = lastCombat.get(p.getUniqueId());
        if (t == null) return false;
        long now = System.currentTimeMillis();
        return now - t < timeoutMs();
    }

    public int secondsLeft(Player p) {
        if (p == null) return 0;
        Long t = lastCombat.get(p.getUniqueId());
        if (t == null) return 0;
        long now = System.currentTimeMillis();
        long left = timeoutMs() - (now - t);
        if (left <= 0) return 0;
        return (int) Math.ceil(left / 1000.0);
    }

    public long timeoutMs() {
        int seconds = plugin.getConfig().getInt("teleporters.out_of_combat_seconds", 10);
        if (seconds < 0) seconds = 0;
        return seconds * 1000L;
    }
}
