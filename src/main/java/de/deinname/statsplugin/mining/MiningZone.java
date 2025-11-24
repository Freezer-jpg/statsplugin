package de.deinname.statsplugin.mining;

import org.bukkit.Location;

import java.util.Set;

public record MiningZone(
        String id,
        String name,
        boolean enabled,
        String world,
        int x1, int y1, int z1,
        int x2, int y2, int z2,
        Set<String> allowedResources,
        boolean allowOnlyListedResources,
        boolean requireZone,
        double respawnMultiplier,
        double miningXpMultiplier,
        double breakTimeMultiplier,
        int requiredPlayerLevel,
        int requiredMiningLevel,
        String requiredQuest,
        String requiredQuestState
) {
    public int requiredLevel() {
        return requiredPlayerLevel;
    }

    public long volume() {
        return (long) (Math.abs(x2 - x1) + 1)
                * (Math.abs(y2 - y1) + 1)
                * (Math.abs(z2 - z1) + 1);
    }

    public boolean contains(Location location) {
        if (!enabled || location.getWorld() == null || !world.equalsIgnoreCase(location.getWorld().getName())) {
            return false;
        }
        return location.getBlockX() >= Math.min(x1, x2) && location.getBlockX() <= Math.max(x1, x2)
                && location.getBlockY() >= Math.min(y1, y2) && location.getBlockY() <= Math.max(y1, y2)
                && location.getBlockZ() >= Math.min(z1, z2) && location.getBlockZ() <= Math.max(z1, z2);
    }
}
