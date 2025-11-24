package de.deinname.statsplugin.skills;

import de.deinname.statsplugin.PlayerStats;
import de.deinname.statsplugin.StatsManager;
import de.deinname.statsplugin.abilities.DamageBoostState;
import de.deinname.statsplugin.combat.AggroManager;
import de.deinname.statsplugin.combat.LastHitTracker;
import de.deinname.statsplugin.mobs.CustomMobManager;
import de.deinname.statsplugin.util.DamageNumbers;
import org.bukkit.Location;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.concurrent.ThreadLocalRandom;

public final class SkillDamageManager {
    private final JavaPlugin plugin;
    private final StatsManager stats;
    private final CustomMobManager mobs;
    private final DamageNumbers numbers;
    private final LastHitTracker lastHits;
    private final AggroManager aggro;
    private final SkillTargetFilter targets;

    public SkillDamageManager(JavaPlugin plugin, StatsManager stats, CustomMobManager mobs,
                              DamageNumbers numbers, LastHitTracker lastHits, AggroManager aggro,
                              SkillTargetFilter targets) {
        this.plugin = plugin;
        this.stats = stats;
        this.mobs = mobs;
        this.numbers = numbers;
        this.lastHits = lastHits;
        this.aggro = aggro;
        this.targets = targets;
    }

    public double damage(Player caster, LivingEntity target, double baseDamage, double multiplier, String skillId) {
        if (!targets.isValidTarget(caster, target)) return 0.0;
        PlayerStats attacker = stats.getStats(caster);
        double damage = Math.max(0.0, baseDamage * multiplier);
        boolean crit = ThreadLocalRandom.current().nextDouble(100.0) < Math.max(0.0, attacker.getCritChance());
        if (crit) damage *= Math.max(1.0, attacker.getCritDamage() / 100.0);
        if (DamageBoostState.isActive(caster.getUniqueId())) damage *= DamageBoostState.getMultiplier(caster.getUniqueId());

        if (mobs != null && mobs.getType(target) != null) {
            double armor = Math.max(0.0, mobs.getArmor(target));
            damage *= 1.0 - armor / (armor + 1000.0);
            double current = mobs.getCurrentHp(target);
            double max = Math.max(1.0, mobs.getMaxHp(target));
            if (current <= 0 || current > max) current = max;
            double next = current - damage;
            mobs.setCurrentHp(target, Math.max(0.0, next));
            if (next <= 0) target.setHealth(0.0);
            else target.playHurtAnimation(1.0f);
            mobs.updateHpName(target);
        } else {
            target.setHealth(Math.max(0.0, target.getHealth() - damage));
            target.playHurtAnimation(1.0f);
        }

        if (lastHits != null) lastHits.mark(target, caster);
        if (aggro != null) aggro.addThreat(caster, damage);
        if (numbers != null) {
            Location at = target.getLocation().add(0, target.getHeight(), 0);
            numbers.show(target.getWorld(), at, damage, crit);
        }
        if (plugin.getConfig().getBoolean("debug.skills", false)) {
            plugin.getLogger().info("[Skill] hit player=" + caster.getName() + " skill=" + skillId
                    + " target=" + target.getUniqueId() + " damage=" + String.format(java.util.Locale.US, "%.2f", damage));
        }
        return damage;
    }
}
