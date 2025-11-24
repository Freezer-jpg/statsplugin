package de.deinname.statsplugin.mobs;

import de.deinname.statsplugin.combat.AggroManager;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.World;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

public class SkeletonAssassinLogic {

    private final JavaPlugin plugin;
    private final CustomMobManager mobManager;

    private final Map<UUID, Long> lastBackstab = new HashMap<>();
    private final Map<UUID, Long> lastVanish   = new HashMap<>();

    private static final long BACKSTAB_CD_MS = 6000L;
    private static final long VANISH_CD_MS   = 10000L;
    private static final double MAX_RANGE    = 24.0;

    private final AggroManager aggroManager;

    public SkeletonAssassinLogic(JavaPlugin plugin, CustomMobManager mobManager, AggroManager aggroManager) {
        this.plugin = plugin;
        this.mobManager = mobManager;
        this.aggroManager = aggroManager;

        new BukkitRunnable() {
            @Override
            public void run() {
                tickAssassins();
            }
        }.runTaskTimer(plugin, 40L, 10L); // Start nach 2s, dann alle 0.5s
    }

    private void tickAssassins() {
        long now = System.currentTimeMillis();

        for (World w : Bukkit.getWorlds()) {
            for (LivingEntity le : w.getLivingEntities()) {
                if (mobManager.getType(le) != CustomMobType.SKELETON_ASSASSIN) continue;
                if (le.isDead() || !le.isValid()) continue;

                Player target = findAssassinTarget(le);
                if (target == null) continue;

                UUID id = le.getUniqueId();

                // Backstab: alle 6s → Teleport hinter weitesten Spieler + Backstab-Buff
                long lastB = lastBackstab.getOrDefault(id, 0L);
                if (now - lastB >= BACKSTAB_CD_MS) {
                    if (doBackstabTeleport(le, target)) {
                        lastBackstab.put(id, now);
                        SkeletonAssassinState.markBackstab(id);
                    }
                }

                // Vanish: alle 10s → Unsichtbar + Speed + starker nächster Hit
                long lastV = lastVanish.getOrDefault(id, 0L);
                if (now - lastV >= VANISH_CD_MS) {
                    if (!le.hasPotionEffect(PotionEffectType.INVISIBILITY)) {
                        doVanish(le);
                        lastVanish.put(id, now);
                        SkeletonAssassinState.markVanish(id);
                    }
                }
            }
        }
    }

    private Player findAssassinTarget(LivingEntity assassin) {
        Player target = aggroManager.getTopTarget(assassin, MAX_RANGE);
        if (target != null) {
            return target;
        }
        // Fallback: weitester Survival-Spieler in Range
        Location base = assassin.getLocation();
        World w = base.getWorld();
        if (w == null) return null;

        Player best = null;
        double bestDistSq = 0.0;
        double maxSq = MAX_RANGE * MAX_RANGE;

        for (Player p : w.getPlayers()) {
            if (!p.isOnline() || p.isDead()) continue;
            if (p.getGameMode() != org.bukkit.GameMode.SURVIVAL) continue;

            double d2 = p.getLocation().distanceSquared(base);
            if (d2 > maxSq) continue;

            if (best == null || d2 > bestDistSq) {
                best = p;
                bestDistSq = d2;
            }
        }
        return best;
    }




    private boolean doBackstabTeleport(LivingEntity assassin, Player target) {
        Location tLoc = target.getLocation().clone();
        var dir = tLoc.getDirection();
        dir.setY(0);
        if (dir.lengthSquared() < 0.0001) {
            dir.setX(1); // Fallback
        }
        dir.normalize();

        // Standard-Ziel: 2 Blöcke hinter dem Spieler
        Location destBehind = tLoc.clone().add(dir.multiply(-2.0));
        destBehind.setY(tLoc.getY());

        boolean wallBehind = hasWallBehindPlayer(target);
        boolean safeBehind = !wallBehind && isLocationSafeForEntity(destBehind);

        Location finalDest;
        if (safeBehind) {
            // Normale Backstab-Position
            finalDest = destBehind;
        } else {
            // Fallback: in den Spieler rein (leicht versetzt nach hinten/unten)
            Location inPlayer = tLoc.clone();
            inPlayer.setY(tLoc.getY());
            // Ganz minimal nach hinten versetzen, damit Hitbox etwas Platz hat
            inPlayer.add(dir.multiply(-0.3));

            if (!isLocationSafeForEntity(inPlayer)) {
                // Wenn selbst das nicht sicher ist → kein Teleport in diesem Tick
                return false;
            }
            finalDest = inPlayer;
        }

        assassin.teleport(finalDest);

        var w = assassin.getWorld();
        w.spawnParticle(
                org.bukkit.Particle.SMOKE,
                finalDest.clone().add(0, assassin.getHeight() * 0.5, 0),
                10, 0.2, 0.2, 0.2, 0.01
        );
        w.playSound(
                finalDest,
                org.bukkit.Sound.ENTITY_ENDERMAN_TELEPORT,
                0.4f, 1.3f
        );

        return true;
    }


    private boolean isLocationSafeForEntity(Location loc) {
        if (loc.getWorld() == null) return false;

        // Füße
        if (loc.getBlock().getType().isSolid()) {
            return false;
        }
        // Kopf
        Location head = loc.clone().add(0, 1, 0);
        if (head.getBlock().getType().isSolid()) {
            return false;
        }
        return true;
    }

    /**
     * Checkt, ob direkt hinter dem Spieler eine Wand steht.
     */
    private boolean hasWallBehindPlayer(Player player) {
        Location base = player.getLocation();
        var dir = base.getDirection();
        dir.setY(0);
        if (dir.lengthSquared() < 0.0001) {
            dir.setX(1);
        }
        dir.normalize();

        // Ein Block hinter dem Spieler (in Blickrichtung);
        // für "Rücken zur Wand" steht die Wand *gegenüber* der Blickrichtung.
        Location behind1 = base.clone().add(dir.multiply(-1.0));
        return behind1.getBlock().getType().isSolid()
                || behind1.clone().add(0, 1, 0).getBlock().getType().isSolid();
    }



    private void doVanish(LivingEntity assassin) {
        assassin.addPotionEffect(new PotionEffect(
                PotionEffectType.INVISIBILITY,
                40, // 2 Sekunden
                0,
                false, false, true
        ));
        assassin.addPotionEffect(new PotionEffect(
                PotionEffectType.SPEED,
                40,
                1, // Speed x1.5 ungefähr
                false, false, true
        ));

        var w = assassin.getWorld();
        var loc = assassin.getLocation().add(0, assassin.getHeight() * 0.5, 0);
        w.spawnParticle(org.bukkit.Particle.CLOUD, loc, 15, 0.3, 0.4, 0.3, 0.02);
        w.playSound(loc, org.bukkit.Sound.ENTITY_PHANTOM_FLAP, 0.5f, 1.4f);
    }
}
