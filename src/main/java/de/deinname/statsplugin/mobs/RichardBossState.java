package de.deinname.statsplugin.mobs;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

public class RichardBossState {

    private static final Map<UUID, Boolean> phase2 = new HashMap<>();
    private static final Map<UUID, Integer> comboHits = new HashMap<>();

    public static void setPhase2(UUID id, boolean value) {
        if (value) phase2.put(id, true);
        else phase2.remove(id);
    }

    public static boolean isPhase2(UUID id) {
        return phase2.getOrDefault(id, false);
    }

    public static void addComboHits(UUID id, int count) {
        comboHits.merge(id, count, Integer::sum);
    }

    public static int consumeComboBonus(UUID id) {
        int current = comboHits.getOrDefault(id, 0);
        if (current <= 0) return 0;
        current--;
        if (current <= 0) comboHits.remove(id);
        else comboHits.put(id, current);
        return 1;
    }
}
