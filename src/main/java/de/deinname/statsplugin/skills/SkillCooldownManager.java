package de.deinname.statsplugin.skills;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

public final class SkillCooldownManager {
    private final Map<UUID, Map<String, Long>> cooldowns = new HashMap<>();

    public double remaining(UUID player, String skillId) {
        long end = cooldowns.getOrDefault(player, Map.of()).getOrDefault(skillId, 0L);
        return Math.max(0.0, (end - System.currentTimeMillis()) / 1000.0);
    }

    public void start(UUID player, String skillId, double seconds) {
        if (seconds <= 0) return;
        cooldowns.computeIfAbsent(player, ignored -> new HashMap<>())
                .put(skillId, System.currentTimeMillis() + (long) (seconds * 1000.0));
    }

    public void clear() { cooldowns.clear(); }
}
