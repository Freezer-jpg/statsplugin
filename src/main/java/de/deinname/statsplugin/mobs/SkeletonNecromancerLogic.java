package de.deinname.statsplugin.mobs;

import org.bukkit.*;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.util.Vector;
import org.bukkit.event.entity.EntityTargetLivingEntityEvent;
import org.bukkit.entity.Player;
import org.bukkit.metadata.FixedMetadataValue;
import org.bukkit.FluidCollisionMode;
import org.bukkit.util.RayTraceResult;
import org.bukkit.util.Vector;


import java.util.*;

public class SkeletonNecromancerLogic implements Listener {

    private final JavaPlugin plugin;
    private final CustomMobManager mobManager;

    private final Map<UUID, Long> lastSummon = new HashMap<>();
    private static final long SUMMON_CD_MS = 8000L; // 8 Sekunden

    private final NamespacedKey KEY_MINION_PARENT;
    private final Random random = new Random();

    private final Map<UUID, Integer> activeMinions = new HashMap<>();
    private static final int MAX_MINIONS_PER_NECRO = 6;

    private final Map<UUID, Long> lastRanged = new HashMap<>();
    private static final long RANGED_CD_MS = 3000L; // 3 Sekunden
    private static final double RANGED_RANGE = 10.5;

    private static final double DESIRED_RANGE = 10.0; // angenehme Spell-Distanz
    private static final double MIN_RANGE = 6.0;      // unterhalb davon versucht er zu fliehen
    private static final double KITE_SPEED = 0.35;    // wie stark er weggeschubst wird

    private static final double IDEAL_RANGE = 10.0;   // Zielbereich
    private static final double MAX_RANGE = 18.0;     // darüber macht er nix mehr
    private static final double APPROACH_SPEED = 0.25;

    private final Map<UUID, Long> lookUntil = new HashMap<>();




    public SkeletonNecromancerLogic(JavaPlugin plugin, CustomMobManager mobManager) {
        this.plugin = plugin;
        this.mobManager = mobManager;
        this.KEY_MINION_PARENT = new NamespacedKey(plugin, "necromancer_parent");

        // Periodischer Tick für alle Necromancer
        new BukkitRunnable() {
            @Override
            public void run() {
                tickNecromancers();
            }
        }.runTaskTimer(plugin, 40L, 20L); // Start nach 2s, dann alle 1s
    }



    private boolean hasNearbyPlayer(LivingEntity necro, double radius) {
        Location loc = necro.getLocation();
        World w = loc.getWorld();
        if (w == null) return false;

        double r2 = radius * radius;

        for (Player p : w.getPlayers()) {
            if (!p.isOnline() || p.isDead()) continue;
            if (p.getGameMode() != org.bukkit.GameMode.SURVIVAL) continue; // <-- nur Survival
            if (p.getLocation().distanceSquared(loc) <= r2) {
                return true;
            }
        }
        return false;
    }



    private void summonMinions(LivingEntity necro) {
        Location base = necro.getLocation();
        World w = base.getWorld();
        if (w == null) return;

        int level = mobManager.getLevel(necro);
        if (level <= 0) level = 1;

        UUID id = necro.getUniqueId();
        int current = activeMinions.getOrDefault(id, 0);
        int slotsLeft = MAX_MINIONS_PER_NECRO - current;
        if (slotsLeft <= 0) {
            return; // schon am Limit
        }

        int toSpawn = 2 + random.nextInt(3); // 2–4
        if (toSpawn > slotsLeft) {
            toSpawn = slotsLeft;
        }
        if (toSpawn <= 0) return;

        int spawnedNow = 0;
        double spawnRadius = 10.0; // hier einstellbar, wie "gespreaded"

        for (int i = 0; i < toSpawn; i++) {
            Location spawnLoc = findMinionSpawnLocation(necro, spawnRadius);
            if (spawnLoc == null) continue;

            LivingEntity minion = mobManager.spawnMob(
                    CustomMobType.SKELETON_MINION,
                    Math.max(1, level - 1),
                    spawnLoc
            );
            if (minion == null) continue;

            PersistentDataContainer pdc = minion.getPersistentDataContainer();
            pdc.set(KEY_MINION_PARENT,
                    PersistentDataType.STRING,
                    necro.getUniqueId().toString());

            spawnedNow++;
        }

        if (spawnedNow > 0) {
            activeMinions.put(id, current + spawnedNow);

            w.playSound(base, org.bukkit.Sound.ENTITY_WITHER_SPAWN, 0.6f, 1.6f);
            w.spawnParticle(
                    org.bukkit.Particle.SOUL,
                    base.add(0, necro.getHeight() * 0.5, 0),
                    20, 0.5, 0.5, 0.5, 0.02
            );
        }

    }


    private void tickNecromancers() {
        long now = System.currentTimeMillis();

        for (World world : Bukkit.getWorlds()) {
            for (LivingEntity le : world.getLivingEntities()) {
                CustomMobType type = mobManager.getType(le);
                if (type != CustomMobType.SKELETON_NECROMANCER) continue;
                if (le.isDead() || !le.isValid()) continue;

                UUID id = le.getUniqueId();

                // Nächsten Survival-Spieler in Reichweite finden
                Player nearest = findNearestSurvivalPlayer(le, 24.0);
                if (nearest == null) {
                    continue;
                }

                double dist = le.getLocation().distance(nearest.getLocation());

                // Kiting: wenn der Spieler zu nah kommt → Necro flieht
                if (dist < MIN_RANGE) {
                    // zu nah → wegkiten
                    kiteAwayFrom(le, nearest);
                } else if (dist > IDEAL_RANGE && dist < MAX_RANGE) {
                    // zu weit draußen, aber noch im Kampfbereich → leicht Richtung Spieler gehen
                    moveTowards(le, nearest);
                }

                // Summon-CD
                long last = lastSummon.getOrDefault(id, 0L);
                if (now - last >= SUMMON_CD_MS) {
                    lastSummon.put(id, now);
                    summonMinions(le);
                }

                // Ranged-Angriff per DamageListener
                long lastR = lastRanged.getOrDefault(id, 0L);
                if (now - lastR >= RANGED_CD_MS && dist <= RANGED_RANGE) {
                    if (doRangedAttack(le)) {
                        lastRanged.put(id, now);
                    }
                }

                Long t = lookUntil.get(le.getUniqueId());
                if (t != null && t > now) {
                    if (nearest != null) {
                        lookAtEntity(le, nearest);
                    }
                }

            }
        }
    }

    private void moveTowards(LivingEntity necro, Player player) {
        Location nLoc = necro.getLocation();
        Location pLoc = player.getLocation();

        Vector dir = pLoc.toVector().subtract(nLoc.toVector());
        dir.setY(0);
        if (dir.lengthSquared() < 0.0001) return;
        dir.normalize().multiply(APPROACH_SPEED);

        Location nextPos = nLoc.clone().add(dir.clone().multiply(0.5));
        if (nextPos.getBlock().getType().isSolid()
                || nextPos.clone().add(0, 1, 0).getBlock().getType().isSolid()) {
            return; // lieber stehen bleiben als in Wand laufen
        }

        necro.setVelocity(dir);
    }


    private void kiteAwayFrom(LivingEntity necro, Player player) {
        Location nLoc = necro.getLocation();
        Location pLoc = player.getLocation();

        Vector away = nLoc.toVector().subtract(pLoc.toVector());
        away.setY(0);
        if (away.lengthSquared() < 0.0001) {
            return;
        }
        away.normalize().multiply(KITE_SPEED);

        // kleiner Check, ob er sich direkt in eine Wand katapultieren würde
        Location nextPos = nLoc.clone().add(away.clone().multiply(0.5));
        if (nextPos.getBlock().getType().isSolid()
                || nextPos.clone().add(0, 1, 0).getBlock().getType().isSolid()) {
            return; // lieber stehen bleiben als in Wand rennen
        }

        necro.setVelocity(away);
    }



    private Player findNearestSurvivalPlayer(LivingEntity necro, double range) {
        Location base = necro.getLocation();
        World w = base.getWorld();
        if (w == null) return null;

        Player best = null;
        double bestDistSq = range * range;

        for (Player p : w.getPlayers()) {
            if (!p.isOnline() || p.isDead()) continue;
            if (p.getGameMode() != org.bukkit.GameMode.SURVIVAL) continue;

            double d2 = p.getLocation().distanceSquared(base);
            if (d2 <= bestDistSq) {
                bestDistSq = d2;
                best = p;
            }
        }
        return best;
    }

    private static final String META_NECRO_RANGED = "necro_ranged";

    private boolean doRangedAttack(LivingEntity necro) {
        Player target = findNearestSurvivalPlayer(necro, RANGED_RANGE);
        if (target == null) return false;

        if (!necro.hasLineOfSight(target)) {
            return false;
        }

        lookAtEntity(necro, target);
        lookUntil.put(necro.getUniqueId(), System.currentTimeMillis() + 600);


        Location eye = necro.getEyeLocation();
        Location tEye = target.getEyeLocation();
        World w = necro.getWorld();

        int points = 10;
        Vector step = tEye.toVector().subtract(eye.toVector()).multiply(1.0 / points);
        Location current = eye.clone();

        for (int i = 0; i < points; i++) {
            w.spawnParticle(
                    Particle.SOUL,
                    current,
                    2, 0.05, 0.05, 0.05, 0
            );
            current.add(step);
        }

        w.playSound(eye, org.bukkit.Sound.ENTITY_WITHER_SHOOT, 0.3f, 1.6f);

        // >>>>> WICHTIG: diesen Hit als Ranged markieren
        necro.setMetadata(META_NECRO_RANGED, new FixedMetadataValue(plugin, true));

        // Event auslösen – echter Damage kommt aus dem DamageListener
        target.damage(1.0, necro);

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



    /**
     * Wenn ein Necromancer stirbt → seine Minions im gleichen World suchen,
     * deren parentId vergleichen und töten.
     */
    @EventHandler
    public void onNecromancerDeath(EntityDeathEvent e) {
        Entity dead = e.getEntity();
        if (!(dead instanceof LivingEntity le)) return;

        CustomMobType type = mobManager.getType(le);
        if (type != CustomMobType.SKELETON_NECROMANCER) return;

        // Counter für diesen Necro aufräumen
        activeMinions.remove(le.getUniqueId());

        World w = le.getWorld();
        String parentId = le.getUniqueId().toString();

        for (LivingEntity other : w.getLivingEntities()) {
            if (mobManager.getType(other) != CustomMobType.SKELETON_MINION) continue;

            PersistentDataContainer pdc = other.getPersistentDataContainer();
            String stored = pdc.get(KEY_MINION_PARENT, PersistentDataType.STRING);
            if (stored != null && stored.equals(parentId)) {
                other.setHealth(0.0);
            }
        }
    }


    @EventHandler
    public void onMinionDeath(EntityDeathEvent e) {
        Entity dead = e.getEntity();
        if (!(dead instanceof LivingEntity le)) return;

        if (mobManager.getType(le) != CustomMobType.SKELETON_MINION) return;

        PersistentDataContainer pdc = le.getPersistentDataContainer();
        String parentStr = pdc.get(KEY_MINION_PARENT, PersistentDataType.STRING);
        if (parentStr == null) return;

        try {
            UUID parentId = UUID.fromString(parentStr);
            activeMinions.computeIfPresent(parentId, (uuid, count) -> {
                int newVal = count - 1;
                return newVal <= 0 ? null : newVal;
            });
        } catch (IllegalArgumentException ex) {
            // falls mal was komisches im String ist: ignorieren
        }
    }

    @EventHandler
    public void onNecromancerTarget(EntityTargetLivingEntityEvent e) {
        if (!(e.getEntity() instanceof LivingEntity le)) return;

        if (mobManager.getType(le) != CustomMobType.SKELETON_NECROMANCER) return;

        // Falls er einen Spieler anvisiert → Target entfernen
        if (e.getTarget() instanceof Player) {
            e.setCancelled(true);
            e.setTarget(null);
        }
    }

    private boolean isSafeMinionLocation(Location loc) {
        if (loc.getWorld() == null) return false;

        // Füße
        if (loc.getBlock().getType().isSolid()) return false;
        // Kopf
        if (loc.clone().add(0, 1, 0).getBlock().getType().isSolid()) return false;

        return true;
    }

    private boolean hasLineOfSightToSpawn(LivingEntity necro, Location loc) {
        var world = necro.getWorld();
        if (world == null) return false;

        Location eye = necro.getEyeLocation();
        Location target = loc.clone().add(0, 1, 0); // grob auf Kopfhöhe

        double dist = eye.distance(target);
        if (dist < 0.5) return true;

        Vector dir = target.toVector().subtract(eye.toVector()).normalize();

        RayTraceResult rt = world.rayTraceBlocks(
                eye,
                dir,
                dist,
                FluidCollisionMode.NEVER,
                true
        );

        // Wenn nix dazwischen → OK
        return rt == null || rt.getHitBlock() == null;
    }

    /**
     * Sucht eine zufällige, aber "sichere" Spawnposition für einen Minion
     * in einem Kreis um den Necromancer.
     */
    private Location findMinionSpawnLocation(LivingEntity necro, double radius) {
        Location base = necro.getLocation();
        var world = base.getWorld();
        if (world == null) return null;

        double baseY = base.getY();

        for (int attempt = 0; attempt < 15; attempt++) {
            double angle = random.nextDouble() * Math.PI * 2;
            double distance = radius * Math.sqrt(random.nextDouble());

            double dx = Math.cos(angle) * distance;
            double dz = Math.sin(angle) * distance;

            // Startpunkt auf gleicher Ebene wie der Necro
            Location loc = base.clone().add(dx, 0, dz);

            // kleine vertikale Suche um den Necro herum, damit wir z.B. 1 Block höher/tiefer finden
            Location candidate = null;
            for (int dy = -1; dy <= 2; dy++) {
                Location test = loc.clone().add(0, dy, 0);
                if (isSafeMinionLocation(test)) {
                    candidate = test;
                    break;
                }
            }

            if (candidate == null) continue;
            if (!hasLineOfSightToSpawn(necro, candidate)) continue;

            return candidate;
        }
        return null; // nichts Passendes gefunden
    }



}
