package de.deinname.statsplugin.mobs;

import de.deinname.statsplugin.combat.AggroManager;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.util.Vector;
import org.bukkit.metadata.FixedMetadataValue;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

public class SkeletonMageLogic {

    private static final String META_MAGE_SPELL = "mage_spell_hit";

    private final JavaPlugin plugin;
    private final CustomMobManager mobManager;
    private final AggroManager aggroManager;

    private final Map<UUID, Long> lastFlameCircle = new HashMap<>();
    private final Map<UUID, Long> lastRanged      = new HashMap<>();

    // CDs
    private static final long FLAME_CIRCLE_CD_MS = 10_000L; // 10s
    private static final long RANGED_CD_MS       = 2_000L;  // 2s

    // Range-Kram
    private static final double MIN_RANGE   = 6.0;   // zu nah -> wegkiten
    private static final double IDEAL_RANGE = 10.0;  // Wunschabstand
    private static final double MAX_RANGE   = 18.0;  // darüber ignoriert er Spieler
    private static final double KITE_SPEED      = 0.35;
    private static final double APPROACH_SPEED  = 0.25;

    public SkeletonMageLogic(JavaPlugin plugin,
                             CustomMobManager mobManager,
                             AggroManager aggroManager) {
        this.plugin = plugin;
        this.mobManager = mobManager;
        this.aggroManager = aggroManager;

        new BukkitRunnable() {
            @Override
            public void run() {
                tickMages();
            }
        }.runTaskTimer(plugin, 40L, 10L); // Start nach 2s, dann alle 0.5s
    }

    private void tickMages() {
        long now = System.currentTimeMillis();

        for (World w : Bukkit.getWorlds()) {
            for (LivingEntity le : w.getLivingEntities()) {
                if (mobManager.getType(le) != CustomMobType.SKELETON_MAGE) continue;
                if (!le.isValid() || le.isDead()) continue;

                UUID id = le.getUniqueId();

                // Ziel nach globalem Threat
                Player target = aggroManager.getTopTarget(le, MAX_RANGE);
                if (target == null) {
                    // Fallback: nächster Survival-Spieler
                    target = findNearestSurvivalPlayer(le, MAX_RANGE);
                }
                if (target == null) continue;

                double dist = le.getLocation().distance(target.getLocation());
                if (dist > MAX_RANGE) continue;

                // Distanz-AI: auf Range bleiben
                if (dist < MIN_RANGE) {
                    kiteAwayFrom(le, target);
                } else if (dist > IDEAL_RANGE && dist < MAX_RANGE) {
                    moveTowards(le, target);
                }

                // Flame Circle alle 10s
                long lastCircle = lastFlameCircle.getOrDefault(id, 0L);
                if (now - lastCircle >= FLAME_CIRCLE_CD_MS) {
                    castFlameCircle(le, target);
                    lastFlameCircle.put(id, now);
                }

                // Fire-Beam alle 2s
                long lastBeam = lastRanged.getOrDefault(id, 0L);
                if (now - lastBeam >= RANGED_CD_MS) {
                    if (doFireBeam(le, target)) {
                        lastRanged.put(id, now);
                    }
                }
            }
        }
    }

    private Player findNearestSurvivalPlayer(LivingEntity mage, double range) {
        Location base = mage.getLocation();
        World w = base.getWorld();
        if (w == null) return null;

        Player best = null;
        double bestSq = range * range;

        for (Player p : w.getPlayers()) {
            if (!p.isOnline() || p.isDead()) continue;
            if (p.getGameMode() != GameMode.SURVIVAL) continue;

            double d2 = p.getLocation().distanceSquared(base);
            if (d2 <= bestSq) {
                bestSq = d2;
                best = p;
            }
        }
        return best;
    }

    private void kiteAwayFrom(LivingEntity mage, Player player) {
        Location nLoc = mage.getLocation();
        Location pLoc = player.getLocation();

        Vector away = nLoc.toVector().subtract(pLoc.toVector());
        away.setY(0);
        if (away.lengthSquared() < 0.0001) {
            return;
        }
        away.normalize().multiply(KITE_SPEED);

        Location nextPos = nLoc.clone().add(away.clone().multiply(0.5));
        if (nextPos.getBlock().getType().isSolid()
                || nextPos.clone().add(0, 1, 0).getBlock().getType().isSolid()) {
            return;
        }

        mage.setVelocity(away);
    }

    private void moveTowards(LivingEntity mage, Player player) {
        Location nLoc = mage.getLocation();
        Location pLoc = player.getLocation();

        Vector dir = pLoc.toVector().subtract(nLoc.toVector());
        dir.setY(0);
        if (dir.lengthSquared() < 0.0001) return;
        dir.normalize().multiply(APPROACH_SPEED);

        Location nextPos = nLoc.clone().add(dir.clone().multiply(0.5));
        if (nextPos.getBlock().getType().isSolid()
                || nextPos.clone().add(0, 1, 0).getBlock().getType().isSolid()) {
            return;
        }

        mage.setVelocity(dir);
    }

    // ----------------- SPELLS -----------------

    // Flame Circle: alle 10s, 5s lang, 1 Tick / Sekunde Schaden, kein Knockback

    private void castFlameCircle(LivingEntity mage, Player centerPlayer) {
        Location center = centerPlayer.getLocation().clone().add(0, 0.05, 0);
        World w = center.getWorld();

        if (!mage.hasLineOfSight(centerPlayer)) {
            return;
        }

        double r = 2.5;
        int points = 40;

        w.playSound(center, Sound.ITEM_FIRECHARGE_USE, 0.7f, 1.3f);

        // 5 Sekunden lang, jede Sekunde:
        //   → Partikelkreis zeichnen
        //   → Schaden ticken
        new BukkitRunnable() {
            int ticks = 0;

            @Override
            public void run() {
                if (!mage.isValid() || mage.isDead()) {
                    cancel();
                    return;
                }
                if (ticks++ >= 5) { // 5 Sekunden
                    cancel();
                    return;
                }

                // --------------------------
                // Partikelkreis zeichnen (jede Sekunde neu)
                // --------------------------
                for (int i = 0; i < points; i++) {
                    double angle = 2 * Math.PI * i / points;
                    double dx = Math.cos(angle) * r;
                    double dz = Math.sin(angle) * r;
                    Location pLoc = center.clone().add(dx, 0, dz);
                    w.spawnParticle(Particle.FLAME, pLoc, 3, 0.05, 0.05, 0.05, 0);
                    w.spawnParticle(Particle.SMOKE, pLoc, 1, 0.05, 0.05, 0.05, 0);
                }

                // --------------------------
                // Schaden auf Spieler innerhalb des Kreises
                // --------------------------
                for (Player p : w.getPlayers()) {
                    if (!p.isOnline() || p.isDead()) continue;
                    if (p.getGameMode() != GameMode.SURVIVAL) continue;

                    if (p.getLocation().distanceSquared(center) <= r * r) {

                        // Spell-Markierung → DamageListener macht den richtigen Mage-Schaden
                        mage.setMetadata(META_MAGE_SPELL, new FixedMetadataValue(plugin, true));
                        p.damage(1.0, mage);
                    }
                }
            }
        }.runTaskTimer(plugin, 0L, 20L); // sofort starten, dann alle 1s
    }


    // Fire-Beam, wie Necro-Strahl, nur in Feuer-Optik

    private boolean doFireBeam(LivingEntity mage, Player target) {
        if (!mage.hasLineOfSight(target)) return false;

        if (!mage.hasLineOfSight(target)) {
            return false;
        }

        lookAtEntity(mage, target);

        Location eye = mage.getEyeLocation();
        Location tEye = target.getEyeLocation();
        World w = mage.getWorld();

        Vector diff = tEye.toVector().subtract(eye.toVector());
        double dist = diff.length();
        if (dist < 0.5) return false;
        Vector step = diff.clone().normalize().multiply(0.5);

        Location current = eye.clone();

        int maxSteps = (int) (dist / 0.5);
        for (int i = 0; i < maxSteps; i++) {
            current.add(step);
            w.spawnParticle(Particle.FLAME, current, 2, 0.05, 0.05, 0.05, 0);
            w.spawnParticle(Particle.SMOKE, current, 1, 0.03, 0.03, 0.03, 0);
        }

        w.playSound(eye, Sound.ENTITY_BLAZE_SHOOT, 0.7f, 1.6f);

        // Damage-Event triggern -> DamageListener macht "richtigen" Mage-Schaden
        mage.setMetadata(META_MAGE_SPELL, new FixedMetadataValue(plugin, true));
        target.damage(1.0, mage);

        return true;
    }

    private void lookAtEntity(LivingEntity from, Entity to) {
        Location loc = from.getLocation();
        Vector dir = to.getLocation().toVector().subtract(loc.toVector());
        dir.setY(0);
        if (dir.lengthSquared() < 0.0001) return;

        loc.setDirection(dir);
        from.teleport(loc); // nur Rotation ändert sich, Position bleibt
    }

    // für DamageListener: Key exportieren (optional, falls du ihn dort nutzen willst)
    public static String getMageSpellMetaKey() {
        return META_MAGE_SPELL;
    }
}
