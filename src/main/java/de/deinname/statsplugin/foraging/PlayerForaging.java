package de.deinname.statsplugin.foraging;

import org.bukkit.Sound;
import org.bukkit.entity.Player;

public final class PlayerForaging {
    private final Player player;
    private int level = 1;
    private double xp;
    private double foragingPowerBonus;
    private double foragingSpeedBonus;
    private double foragingFortuneBonus;
    private double itemForagingPower;
    private double itemForagingSpeed;
    private double itemForagingFortune;

    private static int maxLevel = 100;
    private static double xpBase = 50.0;
    private static double xpMultiplier = 1.12;
    private static double baseForagingPower = 1.0;
    private static double baseForagingSpeed = 1.0;
    private static double baseForagingFortune = 0.0;

    public PlayerForaging(Player player) {
        this.player = player;
    }

    public static void configure(int configuredMaxLevel, double configuredXpBase, double configuredXpMultiplier) {
        maxLevel = Math.max(1, configuredMaxLevel);
        xpBase = Math.max(1.0, configuredXpBase);
        xpMultiplier = Math.max(1.0, configuredXpMultiplier);
    }

    public static void configureStats(double power, double speed, double fortune) {
        baseForagingPower = Math.max(0.0, power);
        baseForagingSpeed = Math.max(0.1, speed);
        baseForagingFortune = Math.max(0.0, fortune);
    }

    public int getLevel() { return level; }
    public double getXP() { return xp; }
    public double getRequiredXP() { return xpBase * Math.pow(xpMultiplier, level - 1); }
    public void setLevel(int value) { level = Math.max(1, Math.min(maxLevel, value)); }
    public void setXP(double value) { xp = Math.max(0.0, value); }
    public int addXP(double amount) {
        if (amount <= 0 || level >= maxLevel) return 0;
        xp += amount;
        int levelUps = 0;
        while (level < maxLevel && xp >= getRequiredXP()) {
            xp -= getRequiredXP();
            level++;
            levelUps++;
        }
        if (levelUps > 0) {
            player.playSound(player.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 0.6f, 1.6f);
            player.sendMessage("§aForaging Level Up! §eForaging " + level + "§a.");
        }
        return levelUps;
    }
    public double finalForagingPower(double base) { return Math.max(0.0, base + foragingPowerBonus + itemForagingPower); }
    public double finalForagingSpeed(double base) { return Math.max(0.1, base + foragingSpeedBonus + itemForagingSpeed); }
    public double finalForagingFortune(double base) { return Math.max(0.0, base + foragingFortuneBonus + itemForagingFortune); }
    public double getFinalForagingPower() { return finalForagingPower(baseForagingPower); }
    public double getFinalForagingSpeed() { return finalForagingSpeed(baseForagingSpeed); }
    public double getFinalForagingFortune() { return finalForagingFortune(baseForagingFortune); }
    public double getForagingPowerBonus() { return foragingPowerBonus; }
    public double getForagingSpeedBonus() { return foragingSpeedBonus; }
    public double getForagingFortuneBonus() { return foragingFortuneBonus; }
    public void setForagingPowerBonus(double value) { foragingPowerBonus = Math.max(0.0, value); }
    public void setForagingSpeedBonus(double value) { foragingSpeedBonus = Math.max(-0.9, value); }
    public void setForagingFortuneBonus(double value) { foragingFortuneBonus = Math.max(0.0, value); }
    public void setItemStats(double power, double speed, double fortune) {
        itemForagingPower = Math.max(0.0, power);
        itemForagingSpeed = Math.max(-0.9, speed);
        itemForagingFortune = Math.max(0.0, fortune);
    }
    public Player player() { return player; }
}
