package de.deinname.statsplugin.foraging;

import org.bukkit.Material;

import java.util.List;
import java.util.Set;

public record ForagingResource(
        String id,
        String name,
        boolean enabled,
        Set<Material> logBlocks,
        Set<Material> leafBlocks,
        Set<String> requiredToolTypes,
        int requiredForagingLevel,
        double requiredForagingPower,
        double seconds,
        double foragingXp,
        double playerXp,
        int maxLogs,
        int maxLeaves,
        int logSearchRadius,
        int leafSearchRadius,
        int leafSeedRadius,
        int maxLeafRadiusFromClickedLog,
        int maxDistanceFromAnyDetectedLog,
        boolean requireLeavesNearby,
        boolean includeLeavesInRespawn,
        boolean removeLeavesOnHarvest,
        boolean preferNaturalLeaves,
        boolean useMinecraftLeafDistanceIfAvailable,
        int maxMinecraftLeafDistance,
        int respawnSeconds,
        List<Drop> drops
) {
    public record Drop(Type type, Material material, String templateId,
                       int minAmount, int maxAmount, double chance) {
        public Drop {
            minAmount = Math.max(1, minAmount);
            maxAmount = Math.max(minAmount, maxAmount);
        }

        public enum Type { VANILLA, ITEM_TEMPLATE }
    }
}
