package de.deinname.statsplugin.mining;

import org.bukkit.Material;

import java.util.List;
import java.util.Set;

public record MiningResource(
        String id,
        String name,
        boolean enabled,
        Set<Material> blocks,
        Material displayBlock,
        List<Drop> drops,
        double mainXp,
        double miningXp,
        int respawnSeconds,
        double requiredBreakingPower,
        int requiredMiningLevel,
        Set<String> requiredToolTypes,
        Material replacementBlock,
        double miningSeconds
) {
    public double requiredMiningPower() {
        return requiredBreakingPower;
    }

    public Material placeholder() {
        return replacementBlock;
    }

    public record Drop(Type type, Material material, String templateId,
                       int minAmount, int maxAmount, double chance) {
        public Drop {
            minAmount = Math.max(1, minAmount);
            maxAmount = Math.max(minAmount, maxAmount);
        }

        public int amount() {
            return minAmount;
        }

        public enum Type { VANILLA, ITEM_TEMPLATE }
    }
}
