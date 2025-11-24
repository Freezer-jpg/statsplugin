package de.deinname.statsplugin.combat;

import org.bukkit.GameMode;
import org.bukkit.World;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.Location;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

public class AggroManager {

    private static class ThreatEntry {
        double threat;
        long lastUpdate;
    }

    // globaler Threat pro Spieler
    private final Map<UUID, ThreatEntry> playerThreat = new HashMap<>();

    private static final long COMBAT_TIMEOUT_MS = 10_000L; // 10 Sekunden out of combat
    private static final double DECAY_FACTOR = 0.98;       // leichter Decay

    public void addThreat(Player player, double amount) {
        if (amount <= 0) return;

        UUID id = player.getUniqueId();
        long now = System.currentTimeMillis();

        ThreatEntry entry = playerThreat.get(id);
        if (entry == null) {
            entry = new ThreatEntry();
            entry.threat = 0.0;
            entry.lastUpdate = now;
            playerThreat.put(id, entry);
        }

        // Out-of-Combat? → Threat resetten
        if (now - entry.lastUpdate > COMBAT_TIMEOUT_MS) {
            entry.threat = 0.0;
        } else {
            entry.threat *= DECAY_FACTOR; // kleiner natürlicher Verfall
        }

        entry.threat += amount;
        entry.lastUpdate = now;
    }

    /**
     * Welcher Spieler in Reichweite hat aktuell am meisten Threat?
     * -> wird von einem Mob als Target benutzt.
     */
    public Player getTopTarget(LivingEntity mob, double maxRange) {
        Location mobLoc = mob.getLocation();
        World w = mob.getWorld();
        long now = System.currentTimeMillis();

        Player best = null;
        double bestThreat = 0.0;
        double maxRangeSq = maxRange * maxRange;

        for (Player p : w.getPlayers()) {
            if (!p.isOnline() || p.isDead()) continue;
            if (p.getGameMode() != GameMode.SURVIVAL) continue;

            double d2 = p.getLocation().distanceSquared(mobLoc);
            if (d2 > maxRangeSq) continue;

            ThreatEntry entry = playerThreat.get(p.getUniqueId());
            if (entry == null) continue;

            // Out-of-Combat -> ignorieren
            if (now - entry.lastUpdate > COMBAT_TIMEOUT_MS) {
                continue;
            }

            if (entry.threat <= 0.0) continue;

            if (entry.threat > bestThreat) {
                bestThreat = entry.threat;
                best = p;
            }
        }

        return best;
    }

    public void clearPlayer(Player p) {
        playerThreat.remove(p.getUniqueId());
    }

    public void clearAll() {
        playerThreat.clear();
    }
}
