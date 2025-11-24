package de.deinname.statsplugin;

import org.bukkit.Sound;
import org.bukkit.entity.Player;

public class PlayerLevel {
    private final Player player;
    private final PlayerStats stats;

    private int level;
    private double xp;
    private int skillPoints;

    // Level-Konstanten
    private static int MAX_LEVEL = 100;
    private static double XP_BASE = 100.0;
    private static double XP_MULTIPLIER = 1.15; // 15% mehr XP pro Level

    public static void configure(int maxLevel, double base, double multiplier) {
        MAX_LEVEL = maxLevel;
        XP_BASE = base;
        XP_MULTIPLIER = multiplier;
    }

    public PlayerLevel(Player player, PlayerStats stats) {
        this.player = player;
        this.stats = stats;
        this.level = 1;
        this.xp = 0;
        this.skillPoints = 0;
    }

    // Getter
    public int getLevel() { return level; }
    public double getXP() { return xp; }
    public int getSkillPoints() { return skillPoints; }

    // Setter
    public void setLevel(int level) {
        this.level = Math.min(level, MAX_LEVEL);
        updateXPBar();
    }

    public void setXP(double xp) {
        this.xp = Math.max(0, xp);
        updateXPBar();
    }

    public void setSkillPoints(int points) {
        this.skillPoints = Math.max(0, points);
    }

    // Berechnet benötigte XP für nächstes Level
    public double getRequiredXP() {
        return XP_BASE * Math.pow(XP_MULTIPLIER, level - 1);
    }

    // Berechnet benötigte XP für ein bestimmtes Level
    public static double getRequiredXPForLevel(int level) {
        return XP_BASE * Math.pow(XP_MULTIPLIER, level - 1);
    }

    // Fügt XP hinzu
    public void addXP(double amount) {
        if (level >= MAX_LEVEL) {
            return;
        }

        xp += amount;

        // Level-Up Check
        while (xp >= getRequiredXP() && level < MAX_LEVEL) {
            levelUp();
        }

        updateXPBar();
    }

    // Level-Up!
    private void levelUp() {
        xp -= getRequiredXP();
        level++;
        skillPoints += 2; // 2 Skill Points pro Level

        // Effekte
        player.playSound(player.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 1.0f, 1.0f);
        player.getWorld().spawnParticle(
                org.bukkit.Particle.TOTEM_OF_UNDYING,
                player.getLocation().add(0, 1, 0),
                50, 0.5, 1, 0.5, 0.1
        );

        player.sendMessage("§aLevel Up! §eYou are now Level " + level + "§a. §7(+2 Attribute Points)");

        updateXPBar();
    }

    // Aktualisiert die XP-Bar (Vanilla XP Bar)
    public void updateXPBar() {
        if (level >= MAX_LEVEL) {
            player.setLevel(level);
            player.setExp(1.0f);
            return;
        }

        player.setLevel(level);
        float progress = (float) (xp / getRequiredXP());
        player.setExp(Math.min(1.0f, Math.max(0.0f, progress)));
    }

    // Spend attribute points
    public boolean allocateSkillPoint(String statType, int amount) {
        if (amount <= 0) return false;
        if (skillPoints < amount) {
            player.sendMessage("§cNot enough attribute points! You have: " + skillPoints);
            return false;
        }

        switch (statType.toLowerCase()) {
            case "strength", "str" -> stats.setBaseStrength(stats.getBaseStrength() + amount);
            case "dexterity", "dex" -> stats.setBaseDexterity(stats.getBaseDexterity() + amount);
            case "intelligence", "int" -> stats.setBaseIntelligence(stats.getBaseIntelligence() + amount);
            case "wisdom", "wis" -> stats.setBaseWisdom(stats.getBaseWisdom() + amount);
            default -> {
                player.sendMessage("§cUnknown attribute! Available: strength, dexterity, intelligence, wisdom");
                return false;
            }
        }

        skillPoints -= amount;
        player.sendMessage("§aAllocated §e" + amount + "§a point(s). §7Remaining: §e" + skillPoints);
        return true;
    }

    /**
     * Resets only spent attribute points (STR/DEX/INT/WIS) and refunds them back into the pool.
     * Level and XP stay unchanged.
     */
    public int resetAttributePoints() {
        int spent = (int) Math.round(stats.getBaseStrength() + stats.getBaseDexterity() + stats.getBaseIntelligence() + stats.getBaseWisdom());
        if (spent <= 0) return 0;

        stats.setBaseStrength(0);
        stats.setBaseDexterity(0);
        stats.setBaseIntelligence(0);
        stats.setBaseWisdom(0);

        skillPoints += spent;
        return spent;
    }

    @Override
    public String toString() {
        return String.format(
                "§6=== Level & XP ===\n" +
                        "§eLevel: §f%d §7/ §f%d\n" +
                        "§eXP: §f%.0f §7/ §f%.0f §7(%.1f%%)\n" +
                        "§eSkill Points: §f%d",
                level, MAX_LEVEL, xp, getRequiredXP(), (xp / getRequiredXP() * 100), skillPoints
        );
    }
}