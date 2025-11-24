package de.deinname.statsplugin.mobs;

import de.deinname.statsplugin.combat.AggroManager;
import org.bukkit.*;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.util.RayTraceResult;
import org.bukkit.util.Vector;
import org.bukkit.metadata.FixedMetadataValue;

import java.util.*;

public class RichardBossLogic {

    private static final String META_ATTACK = "richard_attack_type";

    private final JavaPlugin plugin;
    private final CustomMobManager mobManager;
    private final AggroManager aggroManager;
    private final Random random = new Random();

    private final Map<UUID, Long> lastDagger    = new HashMap<>();
    private final Map<UUID, Long> lastSummon    = new HashMap<>();
    private final Map<UUID, Long> lastExecution = new HashMap<>();
    private final Map<UUID, Long> lastDash      = new HashMap<>();
    private final Map<UUID, Long> phaseSwapTime = new HashMap<>();

    private static final long DAGGER_CD_MS    = 2_000L;
    private static final long SUMMON_CD_MS    = 20_000L;
    private static final long EXECUTE_CD_MS   = 10_000L;
    private static final long DASH_CD_MS      = 12_000L;

    private static final long PHASE_SWAP_INVULN_MS = 2_000L;

    private static final double MAX_RANGE = 30.0;

    private final Map<UUID, Boolean> inCombat = new HashMap<>();

    private static final String META_EXECUTING = "RICHARD_EXECUTING";


    private static final List<CustomMobType> ADD_POOL = List.of(
            CustomMobType.SKELETON_ARCHER,
            CustomMobType.SKELETON_ASSASSIN,
            CustomMobType.SKELETON_WARRIOR,
            CustomMobType.SKELETON_NECROMANCER,
            CustomMobType.SKELETON_MAGE,
            CustomMobType.SKELETON_TANK
    );

    public RichardBossLogic(JavaPlugin plugin, CustomMobManager mobManager, AggroManager aggroManager) {
        this.plugin = plugin;
        this.mobManager = mobManager;
        this.aggroManager = aggroManager;

        new BukkitRunnable() {
            @Override
            public void run() {
                tickBosses();
            }
        }.runTaskTimer(plugin, 40L, 10L); // alle 0.5s
    }

    public static String getAttackMetaKey() {
        return META_ATTACK;
    }

    public boolean isInPhase2(LivingEntity boss) {
        return RichardBossState.isPhase2(boss.getUniqueId());
    }

    public boolean isPhaseSwapInvulnerable(LivingEntity boss) {
        Long t = phaseSwapTime.get(boss.getUniqueId());
        if (t == null) return false;
        return System.currentTimeMillis() - t <= PHASE_SWAP_INVULN_MS;
    }

    private void tickBosses() {
        long now = System.currentTimeMillis();

        for (World w : Bukkit.getWorlds()) {
            for (LivingEntity le : w.getLivingEntities()) {
                if (mobManager.getType(le) != CustomMobType.SKELETON_PRINCE) continue;
                if (!le.isValid() || le.isDead()) continue;

                if (le.hasMetadata(META_EXECUTING)) {
                    // Während Execution macht er keine anderen Abilities
                    continue;
                }


                UUID id = le.getUniqueId();

                // Phase check – HP unter 25%?
                double maxHp = mobManager.getMaxHp(le);
                double curHp = mobManager.getCurrentHp(le);
                if (!RichardBossState.isPhase2(id) && maxHp > 0 && curHp <= maxHp * 0.25) {
                    enterPhase2(le);
                    phaseSwapTime.put(id, now);
                }

                Player target = aggroManager.getTopTarget(le, MAX_RANGE);
                if (target == null) target = findNearestSurvivalPlayer(le, MAX_RANGE);
                if (target == null){
                    inCombat.remove(id); // reset combat state, damit bei neuer Aggro die CDs neu gesetzt werden
                    continue;
                }

                double dist = le.getLocation().distance(target.getLocation());
                if (dist > MAX_RANGE) continue;



                boolean wasInCombat = inCombat.getOrDefault(id, false);
                if (!wasInCombat) {
                    // Er bekommt JETZT zum ersten Mal Aggro → CDs starten ab jetzt
                    inCombat.put(id, true);

                    long nowMs = System.currentTimeMillis();
                    lastDagger.put(id, nowMs);
                    lastSummon.put(id, nowMs);
                    lastExecution.put(id, nowMs);
                    lastDash.put(id, nowMs);

                    // Diesen Tick keine Abilities casten
                    continue;
                }


                // --- Dagger Throw alle 2s auf random Ranged-Target ---
                long lastD = lastDagger.getOrDefault(id, 0L);
                if (now - lastD >= DAGGER_CD_MS) {
                    if (throwDagger(le)) {
                        lastDagger.put(id, now);
                    }
                }

                // --- Summon Adds alle 20s ---
                long lastS = lastSummon.getOrDefault(id, 0L);
                if (now - lastS >= SUMMON_CD_MS) {
                    summonAdds(le);
                    lastSummon.put(id, now);
                }

                // --- Execution (Cone) alle 10s ---
                long lastE = lastExecution.getOrDefault(id, 0L);
                if (now - lastE >= EXECUTE_CD_MS) {
                    if (doExecution(le)) {
                        lastExecution.put(id, now);
                    }
                }

                // --- Phase2: Bone Dash ---
                if (RichardBossState.isPhase2(id)) {
                    long lastDa = lastDash.getOrDefault(id, 0L);
                    if (now - lastDa >= DASH_CD_MS) {
                        if (doBoneDash(le)) {
                            lastDash.put(id, now);
                        }
                    }
                }
            }
        }
    }

    private void enterPhase2(LivingEntity boss) {
        UUID id = boss.getUniqueId();
        RichardBossState.setPhase2(id, true);

        World w = boss.getWorld();
        Location loc = boss.getLocation().add(0, 0.1, 0);

        // Visuelle Explosion + AoE-Schaden beim Wechsel
        w.playSound(loc, Sound.ENTITY_WITHER_SPAWN, 1.0f, 0.5f);
        w.spawnParticle(Particle.EXPLOSION_EMITTER, loc, 1, 0, 0, 0, 0);
        w.spawnParticle(Particle.SOUL_FIRE_FLAME, loc, 60, 1.5, 1.0, 1.5, 0.02);

        // kurz Unverwundbar – DamageListener liest das
        phaseSwapTime.put(id, System.currentTimeMillis());
        // kurz Unverwundbar – DamageListener liest das über Metadata
        long invulnUntil = System.currentTimeMillis() + PHASE_SWAP_INVULN_MS;
        boss.setMetadata("RICHARD_INVULN_UNTIL", new FixedMetadataValue(plugin, invulnUntil));


        // AoE-Schaden beim Phasenwechsel (z.B. 200% Damage)
        double radius = 6.0;
        for (Player p : w.getPlayers()) {
            if (!p.isOnline() || p.isDead()) continue;
            if (p.getGameMode() != GameMode.SURVIVAL) continue;
            if (p.getLocation().distanceSquared(loc) > radius * radius) continue;

            boss.setMetadata(META_ATTACK, new FixedMetadataValue(plugin, "PHASE_EXPLOSION"));
            p.damage(1.0, boss);
            // leichter Knockup
            Vector v = p.getVelocity();
            v.setY(Math.max(v.getY(), 0.7));
            p.setVelocity(v);
        }

        // +50% Damage + 25% Speed (Damage in DamageListener, Speed hier)
        var move = boss.getAttribute(org.bukkit.attribute.Attribute.MOVEMENT_SPEED);
        if (move != null) {
            move.setBaseValue(move.getBaseValue() * 1.25);
        }

        // dunkle Aura
        w.spawnParticle(Particle.SOUL, loc, 40, 0.8, 1.2, 0.8, 0.03);
    }

    // -------- Utilities --------

    private Player findNearestSurvivalPlayer(LivingEntity mob, double range) {
        Location base = mob.getLocation();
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

    private boolean hasLineOfSight(LivingEntity from, Location to) {
        World w = from.getWorld();
        Location eye = from.getEyeLocation();
        Vector dir = to.toVector().subtract(eye.toVector());
        double dist = dir.length();
        if (dist < 0.5) return true;
        dir.normalize();

        RayTraceResult rt = w.rayTraceBlocks(eye, dir, dist, FluidCollisionMode.NEVER, true);
        return rt == null || rt.getHitBlock() == null;
    }

    private Location findSafeSpawnAround(LivingEntity boss, double radius) {
        Location base = boss.getLocation();
        World w = base.getWorld();
        if (w == null) return null;

        for (int attempt = 0; attempt < 15; attempt++) {
            double angle = random.nextDouble() * Math.PI * 2;
            double distance = radius * Math.sqrt(random.nextDouble());

            double dx = Math.cos(angle) * distance;
            double dz = Math.sin(angle) * distance;

            Location loc = base.clone().add(dx, 0, dz);

            Location candidate = null;
            for (int dy = -1; dy <= 2; dy++) {
                Location test = loc.clone().add(0, dy, 0);
                if (isLocationSafe(test) && hasLineOfSight(boss, test.clone().add(0, 1, 0))) {
                    candidate = test;
                    break;
                }
            }

            if (candidate != null) return candidate;
        }
        return null;
    }

    private boolean isLocationSafe(Location loc) {
        if (loc.getWorld() == null) return false;
        if (loc.getBlock().getType().isSolid()) return false;
        if (loc.clone().add(0, 1, 0).getBlock().getType().isSolid()) return false;
        return true;
    }

    // -------- Abilities --------

    // 1) Dagger Throw – random Ranged-Target, 2s CD
    private boolean throwDagger(LivingEntity boss) {
        World w = boss.getWorld();

        List<Player> candidates = new ArrayList<>();
        for (Player p : w.getPlayers()) {
            if (!p.isOnline() || p.isDead()) continue;
            if (p.getGameMode() != GameMode.SURVIVAL) continue;

            double dist = p.getLocation().distance(boss.getLocation());
            if (dist >= 8.0 && dist <= MAX_RANGE) {
                // nur Kandidaten mit Line-of-Sight
                if (hasLineOfSight(boss, p.getEyeLocation())) {
                    candidates.add(p);
                }
            }
        }
        if (candidates.isEmpty()) return false;

        Player target = candidates.get(random.nextInt(candidates.size()));

        Location eye = boss.getEyeLocation();
        Location tEye = target.getEyeLocation();

        // zur Sicherheit nochmal direkt checken
        if (!hasLineOfSight(boss, tEye)) {
            return false;
        }

        Vector dir = tEye.toVector().subtract(eye.toVector()).normalize().multiply(1.2);

        int steps = 10;
        Location current = eye.clone();
        for (int i = 0; i < steps; i++) {
            current.add(dir.clone().multiply(0.5));
            w.spawnParticle(Particle.CRIT, current, 3, 0.05, 0.05, 0.05, 0);
        }
        w.playSound(eye, Sound.ENTITY_ARROW_SHOOT, 0.7f, 1.8f);

        boss.setMetadata(META_ATTACK, new FixedMetadataValue(plugin, "DAGGER"));
        target.damage(1.0, boss);

        return true;
    }


    // 2) Summon Adds – 4 random Mobs, 20s CD
    private void summonAdds(LivingEntity boss) {
        World w = boss.getWorld();
        Location loc = boss.getLocation();

        w.playSound(loc, Sound.ENTITY_WITHER_AMBIENT, 0.8f, 1.8f);
        w.spawnParticle(Particle.SOUL, loc, 40, 1.5, 1.0, 1.5, 0.02);

        int count = 4;
        double radius = 6.0;

        for (int i = 0; i < count; i++) {
            CustomMobType type = ADD_POOL.get(random.nextInt(ADD_POOL.size()));
            Location spawnLoc = findSafeSpawnAround(boss, radius);
            if (spawnLoc == null) continue;

            LivingEntity add = mobManager.spawnMob(type, mobManager.getLevel(boss), spawnLoc);
            if (add == null) continue;

            add.getWorld().spawnParticle(Particle.SOUL_FIRE_FLAME, spawnLoc.clone().add(0, 0.5, 0),
                    20, 0.4, 0.5, 0.4, 0.03);
        }
    }

    // 3) Execution – Cone vor Boss, 500% Damage, 20% Lifesteal, Knockup
    private boolean doExecution(LivingEntity boss) {
        Player target = aggroManager.getTopTarget(boss, MAX_RANGE);
        if (target == null) target = findNearestSurvivalPlayer(boss, MAX_RANGE);
        if (target == null) return false;

        Location bLoc = boss.getLocation().clone();
        Location tLoc = target.getLocation().clone();
        World w = boss.getWorld();

        Vector dir = tLoc.toVector().subtract(bLoc.toVector());
        dir.setY(0);
        if (dir.lengthSquared() < 0.0001) return false;
        dir.normalize();

        // Boss schaut zum Ziel
        bLoc.setDirection(dir);
        boss.teleport(bLoc);

// Execution-Cast: Boss rooten (AI aus) + Flag
        boss.setAI(false);
        boss.setMetadata(META_EXECUTING, new FixedMetadataValue(plugin, true));


        // Telegraph Cone (ca. 60°)
        double radius = 8.0;
        double halfAngle = Math.toRadians(30.0);

        for (double r = 1.5; r <= radius; r += 0.7) {
            for (double a = -halfAngle; a <= halfAngle; a += Math.toRadians(5)) {
                Vector rot = rotateVector(dir.clone(), a).multiply(r);
                Location pLoc = bLoc.clone().add(rot.getX(), 0.1, rot.getZ());
                w.spawnParticle(Particle.DUST, pLoc, 1, 0, 0, 0, 0,
                        new Particle.DustOptions(Color.fromRGB(255, 64, 64), 1.2f));
            }
        }

        w.playSound(bLoc, Sound.BLOCK_BEACON_DEACTIVATE, 1.0f, 0.5f);

        // Nach 2.0s zuschlagen
        new BukkitRunnable() {
            @Override
            public void run() {
                try {
                    if (!boss.isValid() || boss.isDead()) return;

                    // zur Sicherheit: Velocity nullen, damit er beim Schlag nicht slidet
                    boss.setVelocity(new Vector(0, 0, 0));

                    List<Player> hit = new ArrayList<>();
                    for (Player p : w.getPlayers()) {
                        if (!p.isOnline() || p.isDead()) continue;
                        if (p.getGameMode() != GameMode.SURVIVAL) continue;

                        Vector toPlayer = p.getLocation().toVector().subtract(bLoc.toVector());
                        double dist = toPlayer.length();
                        if (dist > radius) continue;

                        Vector dirNorm = dir.clone();
                        dirNorm.setY(0).normalize();
                        toPlayer.setY(0);
                        if (toPlayer.lengthSquared() < 0.0001) continue;
                        toPlayer.normalize();

                        double angle = Math.acos(dirNorm.dot(toPlayer));
                        if (angle <= halfAngle) {
                            hit.add(p);
                        }
                    }

                    if (hit.isEmpty()) {
                        // Whiff-Sound
                        w.playSound(bLoc, Sound.ENTITY_ZOMBIE_ATTACK_IRON_DOOR, 0.7f, 0.5f);
                        return;
                    }

                    w.playSound(bLoc, Sound.ENTITY_WITHER_BREAK_BLOCK, 1.0f, 0.6f);
                    w.spawnParticle(Particle.EXPLOSION_EMITTER, bLoc.clone().add(0, 1.0, 0), 1, 0, 0, 0, 0);

                    boss.setMetadata(META_ATTACK, new FixedMetadataValue(plugin, "EXECUTION"));
                    for (Player p : hit) {
                        p.damage(1.0, boss);
                        Vector v = p.getVelocity();
                        v.setY(Math.max(v.getY(), 1.0));
                        p.setVelocity(v);
                    }

                    // Bloodied Combo: 2 verstärkte Melee-Hits
                    RichardBossState.addComboHits(boss.getUniqueId(), 2);
                } finally {
                    // Egal was passiert: AI wieder aktivieren + Flag löschen
                    boss.setAI(true);
                    boss.removeMetadata(META_EXECUTING, plugin);
                }
            }
        }.runTaskLater(plugin, 40L); // 20 Ticks = 1 Sekunde Delay

        return true;
    }

    private Vector rotateVector(Vector v, double angle) {
        double cos = Math.cos(angle);
        double sin = Math.sin(angle);
        double x = v.getX() * cos - v.getZ() * sin;
        double z = v.getX() * sin + v.getZ() * cos;
        return new Vector(x, v.getY(), z);
    }

    // 4) Bone Dash – bis 10 Blöcke, 200% Damage + Slow, Bone Shards (100% Damage)
    private boolean doBoneDash(LivingEntity boss) {
        World w = boss.getWorld();
        Player target = aggroManager.getTopTarget(boss, MAX_RANGE);
        if (target == null) target = findNearestSurvivalPlayer(boss, MAX_RANGE);
        if (target == null) return false;

        Location start = boss.getLocation().clone();
        Location tLoc = target.getLocation().clone();

        Vector dir = tLoc.toVector().subtract(start.toVector());
        dir.setY(0);
        if (dir.lengthSquared() < 1) return false;
        double fullDist = dir.length();
        dir.normalize();

        double dashDist = Math.min(10.0, fullDist);
        Location end = start.clone().add(dir.clone().multiply(dashDist));

        // Wall-Check
        if (!hasLineOfSight(boss, end.clone().add(0, 1, 0))) {
            return false;
        }

        // kurze Pre-Dash Partikel
        w.playSound(start, Sound.ENTITY_ENDERMAN_AMBIENT, 0.8f, 0.4f);
        w.spawnParticle(Particle.SOUL, start.clone().add(0, 0.8, 0), 40, 0.4, 0.6, 0.4, 0.02);

        // Dash & Hits
        new BukkitRunnable() {
            @Override
            public void run() {
                if (!boss.isValid() || boss.isDead()) return;

                // Linie visualisieren
                Location current = start.clone();
                int steps = 10;
                Vector step = dir.clone().multiply(dashDist / steps);
                Set<UUID> alreadyHit = new HashSet<>();

                for (int i = 0; i < steps; i++) {
                    current.add(step);
                    w.spawnParticle(Particle.SOUL_FIRE_FLAME, current, 3, 0.1, 0.1, 0.1, 0.01);

                    for (Player p : w.getPlayers()) {
                        if (!p.isOnline() || p.isDead()) continue;
                        if (p.getGameMode() != GameMode.SURVIVAL) continue;
                        if (alreadyHit.contains(p.getUniqueId())) continue;

                        if (p.getLocation().distanceSquared(current) <= 1.5 * 1.5) {
                            alreadyHit.add(p.getUniqueId());
                            boss.setMetadata(META_ATTACK, new FixedMetadataValue(plugin, "DASH"));
                            p.damage(1.0, boss);
                            p.addPotionEffect(new org.bukkit.potion.PotionEffect(
                                    PotionEffectType.SLOWNESS, 100, 1, false, true, true
                            ));
                        }
                    }
                }

                boss.teleport(end);

                // Bone Shards am Endpunkt
                spawnBoneShards(boss, end);
            }
        }.runTaskLater(plugin, 6L); // mini Verzögerung
        return true;
    }

    private void spawnBoneShards(LivingEntity boss, Location center) {
        World w = center.getWorld();
        double radius = 3.0;
        int shards = 5;

        List<Location> shardLocs = new ArrayList<>();
        for (int i = 0; i < shards; i++) {
            double angle = random.nextDouble() * Math.PI * 2;
            double dist = radius * random.nextDouble();
            double dx = Math.cos(angle) * dist;
            double dz = Math.sin(angle) * dist;
            Location l = center.clone().add(dx, 0.1, dz);
            shardLocs.add(l);

            w.spawnParticle(Particle.BLOCK, l, 15, 0.2, 0.2, 0.2, 0.02, Material.BONE_MEAL);
        }

        // 2s später Explosion + 100% Schaden
        new BukkitRunnable() {
            @Override
            public void run() {
                for (Location l : shardLocs) {
                    w.spawnParticle(Particle.BLOCK, l, 20, 0.4, 0.4, 0.4, 0,
                            Material.BONE_BLOCK.createBlockData());
                    w.playSound(l, Sound.ENTITY_SKELETON_DEATH, 0.8f, 1.4f);

                    for (Player p : w.getPlayers()) {
                        if (!p.isOnline() || p.isDead()) continue;
                        if (p.getGameMode() != GameMode.SURVIVAL) continue;
                        if (p.getLocation().distanceSquared(l) > 2.5 * 2.5) continue;

                        boss.setMetadata(META_ATTACK, new FixedMetadataValue(plugin, "SHARD"));
                        p.damage(1.0, boss);
                    }
                }
            }
        }.runTaskLater(plugin, 40L); // 2s
    }
}
