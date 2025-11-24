package de.deinname.statsplugin.combat;

import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Tracks which players have interacted with a mob in combat.
 * Requirement: Everyone who attacked the mob OR got attacked by the mob within the last N ms gets XP.
 */
public final class CombatParticipationTracker {

    private final Map<UUID, Map<UUID, Long>> byMob = new ConcurrentHashMap<>();

    public void mark(Entity mob, Player player) {
        if (mob == null || player == null) return;
        byMob.computeIfAbsent(mob.getUniqueId(), k -> new ConcurrentHashMap<>())
                .put(player.getUniqueId(), System.currentTimeMillis());
    }

    public Set<UUID> participants(Entity mob, long maxAgeMs) {
        if (mob == null) return Collections.emptySet();
        Map<UUID, Long> map = byMob.get(mob.getUniqueId());
        if (map == null || map.isEmpty()) return Collections.emptySet();

        long now = System.currentTimeMillis();
        Set<UUID> out = new HashSet<>();
        for (var e : map.entrySet()) {
            if (now - e.getValue() <= maxAgeMs) out.add(e.getKey());
        }
        return out;
    }

    public void clear(Entity mob) {
        if (mob == null) return;
        byMob.remove(mob.getUniqueId());
    }
}
