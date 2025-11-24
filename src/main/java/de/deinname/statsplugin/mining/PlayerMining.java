package de.deinname.statsplugin.mining;

import org.bukkit.Sound;
import org.bukkit.entity.Player;

public final class PlayerMining {
    private final Player player;

    private int level;
    private double xp;
    private double breakingPowerBonus;
    private double miningSpeedBonus;
    private double miningLuckBonus;
    private double itemBreakingPower;
    private double itemMiningSpeed;
    private double itemMiningLuck;

    private static int MAX_LEVEL = 100;
    private static double XP_BASE = 50.0;
    private static double XP_MULTIPLIER = 1.12;
    private static double BASE_BREAKING_POWER = 1.0;
    private static double BASE_MINING_SPEED = 1.0;
    private static double BASE_MINING_LUCK = 0.0;

    public static void configure(int maxLevel, double base, double multiplier) {
        MAX_LEVEL = maxLevel;
        XP_BASE = base;
        XP_MULTIPLIER = multiplier;
    }

    public static void configureStats(double breakingPower, double miningSpeed, double miningLuck) {
        BASE_BREAKING_POWER = breakingPower;
        BASE_MINING_SPEED = miningSpeed;
        BASE_MINING_LUCK = miningLuck;
    }

    public PlayerMining(Player player) {
        this.player = player;
        this.level = 1;
        this.xp = 0.0;
    }

    public int getLevel() { return level; }
    public double getXP() { return xp; }
    public double getBreakingPowerBonus() { return breakingPowerBonus; }
    public double getMiningSpeedBonus() { return miningSpeedBonus; }
    public double getMiningLuckBonus() { return miningLuckBonus; }
    public double getItemBreakingPower() { return itemBreakingPower; }
    public double getItemMiningSpeed() { return itemMiningSpeed; }
    public double getItemMiningLuck() { return itemMiningLuck; }

    public void setLevel(int level) { this.level = Math.max(1, Math.min(level, MAX_LEVEL)); }
    public void setXP(double xp) { this.xp = Math.max(0.0, xp); }
    public void setBreakingPowerBonus(double value) { breakingPowerBonus = Math.max(0.0, value); }
    public void setMiningSpeedBonus(double value) { miningSpeedBonus = Math.max(-0.9, value); }
    public void setMiningLuckBonus(double value) { miningLuckBonus = Math.max(0.0, value); }
    public void setItemStats(double breakingPower, double miningSpeed, double miningLuck) {
        itemBreakingPower = Math.max(0.0, breakingPower);
        itemMiningSpeed = Math.max(-0.9, miningSpeed);
        itemMiningLuck = Math.max(0.0, miningLuck);
    }

    public double finalBreakingPower(double base) {
        return Math.max(0.0, base + breakingPowerBonus + itemBreakingPower);
    }

    public double finalMiningSpeed(double base) {
        return Math.max(0.1, base + miningSpeedBonus + itemMiningSpeed);
    }

    public double finalMiningLuck(double base) {
        return Math.max(0.0, base + miningLuckBonus + itemMiningLuck);
    }
    public double getFinalBreakingPower() { return finalBreakingPower(BASE_BREAKING_POWER); }
    public double getFinalMiningSpeed() { return finalMiningSpeed(BASE_MINING_SPEED); }
    public double getFinalMiningLuck() { return finalMiningLuck(BASE_MINING_LUCK); }

    public double getRequiredXP() {
        return XP_BASE * Math.pow(XP_MULTIPLIER, level - 1);
    }

    /**
     * Adds mining XP. Returns how many level-ups occurred.
     */
    public int addXP(double amount) {
        if (amount <= 0) return 0;
        if (level >= MAX_LEVEL) return 0;

        int levelUps = 0;
        xp += amount;

        while (xp >= getRequiredXP() && level < MAX_LEVEL) {
            xp -= getRequiredXP();
            level++;
            levelUps++;
        }

        if (levelUps > 0) {
            player.playSound(player.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 0.6f, 1.6f);
            player.sendMessage("§aMining Level Up! §eMining " + level + "§a.");
        }

        return levelUps;
    }
}
