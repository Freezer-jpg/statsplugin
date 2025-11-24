package de.deinname.statsplugin.mobs;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public final class SkeletonAssassinState {

    private SkeletonAssassinState() {}

    // Backstab & Vanish Fenster
    private static final Map<UUID, Long> BACKSTAB_UNTIL = new ConcurrentHashMap<>();
    private static final Map<UUID, Long> VANISH_UNTIL   = new ConcurrentHashMap<>();

    private static final long BACKSTAB_WINDOW_MS = 3000L; // nach Teleport 3s Zeit für Backstab-Hit
    private static final long VANISH_WINDOW_MS   = 4000L; // nach Vanish 4s Zeit für Buff-Hit

    public static void markBackstab(UUID id) {
        BACKSTAB_UNTIL.put(id, System.currentTimeMillis() + BACKSTAB_WINDOW_MS);
    }

    public static void markVanish(UUID id) {
        VANISH_UNTIL.put(id, System.currentTimeMillis() + VANISH_WINDOW_MS);
    }

    /**
     * Wird im DamageListener benutzt.
     * Konsumiert den Buff für diesen Hit (d.h. nach der Anwendung wird er gelöscht).
     */
    public static double consumeDamageMultiplier(UUID id) {
        long now = System.currentTimeMillis();
        double mult = 1.0;

        Long b = BACKSTAB_UNTIL.get(id);
        if (b != null) {
            if (b >= now) {
                mult = Math.max(mult, 2.0); // 200% Damage
            }
            BACKSTAB_UNTIL.remove(id);
        }

        Long v = VANISH_UNTIL.get(id);
        if (v != null) {
            if (v >= now) {
                mult = Math.max(mult, 2.5); // 250% Damage ( +150% )
            }
            VANISH_UNTIL.remove(id);
        }

        return mult;
    }
}
