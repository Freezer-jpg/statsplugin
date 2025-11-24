package de.deinname.statsplugin.mobs.mobspawnpoint;

import de.deinname.statsplugin.core.LifecycleService;
import de.deinname.statsplugin.mobs.CustomMobManager;
import de.deinname.statsplugin.mobs.CustomMobType;
import org.bukkit.Chunk;
import org.bukkit.Location;
import org.bukkit.NamespacedKey;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.block.Block;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Mob;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.entity.EntityTargetLivingEntityEvent;
import org.bukkit.event.player.PlayerChangedWorldEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.world.ChunkLoadEvent;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitTask;

import java.util.*;
import java.util.concurrent.ThreadLocalRandom;

public class MobSpawnManager implements Listener, LifecycleService {

    private final JavaPlugin plugin;
    private final MobSpawnStore store;
    private final CustomMobManager customMobManager;

    // PDC keys
    private final NamespacedKey KEY_SPAWNPOINT_ID;
    private final NamespacedKey KEY_AI_PROFILE;              // "vanilla" | "wild_boar"
    private final NamespacedKey KEY_RETURNING_SINCE_MS;      // long
    private final NamespacedKey KEY_ALLOWED_TARGET;          // uuid string
    private final NamespacedKey KEY_ENGAGED_UNTIL_MS;        // long
    private final NamespacedKey KEY_NEXT_ATTACK_MS;          // long

    // alive tracking
    private final Map<String, Set<UUID>> aliveBySpawnId = new HashMap<>();
    private final Map<UUID, String> spawnIdByEntity = new HashMap<>();

    // stable respawn: next spawn time per spawnpoint
    private final Map<String, Long> nextSpawnAtMs = new HashMap<>();
    private BukkitTask respawnTask;
    private BukkitTask leashTask;
    private BukkitTask boarCombatTask;
    private BukkitTask reconcileTask;
    private static final int MIN_RESPAWN_DELAY_SECONDS = 1;
    private static final int DEFAULT_MAX_SPAWNS_PER_TICK = 3;
    private static final int DEFAULT_SPAWN_ATTEMPTS = 10;
    private static final double DEFAULT_SPAWN_ACTIVATION_RANGE = 80.0;

    // engage window (how long the boar is allowed to keep targeting the attacker, refreshed on damage)
    private static final long ENGAGED_MS = 8000L;

    // returning failsafe: if not back home after this, teleport to center and finish returning
    private static final long RETURN_TELEPORT_MS = 30_000L;
    private static final long WILD_BOAR_ATTACK_COOLDOWN_MS = 1000L;
    private static final double WILD_BOAR_MELEE_RANGE = 1.8;
    private static final double BABY_WILD_BOAR_MELEE_RANGE = 1.3;
    private static final boolean DEBUG_BOAR_ENGAGE = false;

    public MobSpawnManager(JavaPlugin plugin, MobSpawnStore store, CustomMobManager customMobManager) {
        this.plugin = plugin;
        this.store = store;
        this.customMobManager = customMobManager;

        this.KEY_SPAWNPOINT_ID = new NamespacedKey(plugin, "mobspawn_id");
        this.KEY_AI_PROFILE = new NamespacedKey(plugin, "mobspawn_ai");
        this.KEY_RETURNING_SINCE_MS = new NamespacedKey(plugin, "mobspawn_returning_since_ms");

        this.KEY_ALLOWED_TARGET = new NamespacedKey(plugin, "mobspawn_allowed_target");
        this.KEY_ENGAGED_UNTIL_MS = new NamespacedKey(plugin, "mobspawn_engaged_until_ms");
        this.KEY_NEXT_ATTACK_MS = new NamespacedKey(plugin, "mobspawn_next_attack_ms");
    }

    // ------------------------------------------------------------
    // LIFECYCLE
    // ------------------------------------------------------------

    public void start() {
        cancelTasks();

        aliveBySpawnId.clear();
        spawnIdByEntity.clear();
        nextSpawnAtMs.clear();

        for (MobSpawnPoint sp : store.all()) {
            aliveBySpawnId.put(sp.id(), new HashSet<>());
            nextSpawnAtMs.put(sp.id(), 0L);
        }

        rebuildAliveTrackingFromWorlds();

        // One stable tick that respects delay and never bursts
        respawnTask = plugin.getServer().getScheduler().runTaskTimer(plugin, this::tickRespawns, 20L, 20L);

        // leash/home/return logic
        leashTask = plugin.getServer().getScheduler().runTaskTimer(plugin, this::tickLeashHome, 20L, 20L);

        // custom wild boar combat for pig-based mobs
        boarCombatTask = plugin.getServer().getScheduler().runTaskTimer(plugin, this::tickWildBoarCombat, 5L, 5L);

        // cleanup dead references periodically
        reconcileTask = plugin.getServer().getScheduler().runTaskTimer(plugin, this::reconcileMissingMobs, 20L * 60L, 20L * 60L);
    }

    public void shutdown() {
        cancelTasks();
        aliveBySpawnId.clear();
        spawnIdByEntity.clear();
        nextSpawnAtMs.clear();
    }

    private void cancelTasks() {
        if (respawnTask != null) {
            respawnTask.cancel();
            respawnTask = null;
        }
        if (leashTask != null) {
            leashTask.cancel();
            leashTask = null;
        }
        if (boarCombatTask != null) {
            boarCombatTask.cancel();
            boarCombatTask = null;
        }
        if (reconcileTask != null) {
            reconcileTask.cancel();
            reconcileTask = null;
        }
    }

    private void rebuildAliveTrackingFromWorlds() {
        for (World world : plugin.getServer().getWorlds()) {
            for (Mob mob : world.getEntitiesByClass(Mob.class)) {
                String spId = mob.getPersistentDataContainer().get(KEY_SPAWNPOINT_ID, PersistentDataType.STRING);
                if (spId == null) continue;

                MobSpawnPoint sp = store.get(spId).orElse(null);
                if (sp == null || mob.isDead() || !mob.isValid()) {
                    removeTrackedMob(mob);
                    continue;
                }

                mob.setRemoveWhenFarAway(false);
                aliveBySpawnId.computeIfAbsent(spId, k -> new HashSet<>()).add(mob.getUniqueId());
                spawnIdByEntity.put(mob.getUniqueId(), spId);
            }
        }

        enforceMaxAliveOnStartup();
    }

    private void enforceMaxAliveOnStartup() {
        for (MobSpawnPoint sp : store.all()) {
            Set<UUID> alive = aliveBySpawnId.computeIfAbsent(sp.id(), k -> new HashSet<>());
            cleanupDead(alive);

            int maxAlive = Math.max(0, sp.maxAlive());
            if (alive.size() <= maxAlive) continue;

            List<Mob> mobs = trackedMobsFor(alive);
            Location center = sp.centerOrNull();

            if (center != null) {
                mobs.sort(Comparator.comparingDouble(mob -> distanceSquaredSameWorld(mob, center)));
            }

            for (int i = maxAlive; i < mobs.size(); i++) {
                removeTrackedMob(mobs.get(i));
            }

            cleanupDead(alive);
        }
    }

    private List<Mob> trackedMobsFor(Set<UUID> uuids) {
        List<Mob> mobs = new ArrayList<>();
        for (UUID uuid : uuids) {
            Entity entity = plugin.getServer().getEntity(uuid);
            if (entity instanceof Mob mob && !mob.isDead() && mob.isValid()) {
                mobs.add(mob);
            }
        }
        return mobs;
    }

    private double distanceSquaredSameWorld(Mob mob, Location center) {
        if (!mob.getWorld().equals(center.getWorld())) return Double.MAX_VALUE;
        return mob.getLocation().distanceSquared(center);
    }

    private void removeTrackedMob(Mob mob) {
        String spId = mob.getPersistentDataContainer().get(KEY_SPAWNPOINT_ID, PersistentDataType.STRING);
        if (spId != null) {
            Set<UUID> alive = aliveBySpawnId.get(spId);
            if (alive != null) {
                alive.remove(mob.getUniqueId());
            }
        }
        spawnIdByEntity.remove(mob.getUniqueId());
        mob.remove();
    }

    public void despawnAllSpawnpointMobs() {
        for (World w : plugin.getServer().getWorlds()) {
            for (Mob mob : w.getEntitiesByClass(Mob.class)) {
                String spId = mob.getPersistentDataContainer().get(KEY_SPAWNPOINT_ID, PersistentDataType.STRING);
                if (spId != null) {
                    mob.remove();
                }
            }
        }

        aliveBySpawnId.clear();
        spawnIdByEntity.clear();
        nextSpawnAtMs.clear();
    }

    public int cleanupLoadedSpawnpointMobs(boolean includeOldHoglinBoars) {
        int removed = 0;

        for (World world : plugin.getServer().getWorlds()) {
            for (Mob mob : world.getEntitiesByClass(Mob.class)) {
                String spId = mob.getPersistentDataContainer().get(KEY_SPAWNPOINT_ID, PersistentDataType.STRING);
                String mobId = mob.getPersistentDataContainer().get(customMobManager.keyId(), PersistentDataType.STRING);

                boolean spawnpointMob = spId != null;
                boolean oldHoglinBoar = includeOldHoglinBoars
                        && mob.getType() == EntityType.HOGLIN
                        && ("wild_boar".equalsIgnoreCase(mobId) || "baby_wild_boar".equalsIgnoreCase(mobId));

                if (!spawnpointMob && !oldHoglinBoar) continue;

                String trackedSpawnId = spawnIdByEntity.remove(mob.getUniqueId());
                String removalSpawnId = spId != null ? spId : trackedSpawnId;
                if (removalSpawnId != null) {
                    Set<UUID> alive = aliveBySpawnId.get(removalSpawnId);
                    if (alive != null) alive.remove(mob.getUniqueId());
                }

                mob.remove();
                removed++;
            }
        }

        return removed;
    }

    // ------------------------------------------------------------
    // RESPAWN (stable, no recursion, no burst)
    // ------------------------------------------------------------

    private void tickRespawns() {
        long now = System.currentTimeMillis();
        int spawnBudget = maxSpawnsPerTick();

        for (MobSpawnPoint sp : store.all()) {
            if (spawnBudget <= 0) break;
            if (!sp.enabled()) continue;

            Location center = sp.centerOrNull();
            if (center == null) continue;

            if (!hasNearbyPlayer(center)) {
                debugSpawnpointSkip(sp.id(), "no player within activation range");
                continue;
            }

            reconcileSpawnPoint(sp);
            Set<UUID> alive = aliveBySpawnId.computeIfAbsent(sp.id(), k -> new HashSet<>());
            int maxAlive = Math.max(0, sp.maxAlive());
            if (alive.size() >= maxAlive) {
                debugSpawnpointSkip(sp.id(), "alive >= maxAlive after reconcile (" + alive.size() + "/" + maxAlive + ")");
                continue;
            }

            long nextAt = nextSpawnAtMs.getOrDefault(sp.id(), 0L);
            if (now < nextAt) continue;

            // Spawn at most ONE per cooldown -> prevents 15 at once
            boolean spawned = spawnOne(sp);
            if (!spawned) continue;
            spawnBudget--;

            int delaySec = Math.max(MIN_RESPAWN_DELAY_SECONDS, sp.respawnDelaySeconds());
            nextSpawnAtMs.put(sp.id(), now + delaySec * 1000L);
        }
    }

    private boolean spawnOne(MobSpawnPoint sp) {
        Location center = sp.centerOrNull();
        if (center == null) return false;

        CustomMobType type = CustomMobType.byId(sp.mobId());
        if (type == null) return false;

        Location spawnLoc = randomInRadiusSafe(center, sp.homeRadius(), sp.id());
        if (spawnLoc == null) return false;

        LivingEntity le = customMobManager.spawnMob(type, sp.level(), spawnLoc);
        if (le == null) return false;

        if (le instanceof Mob mob) {
            mob.setRemoveWhenFarAway(false);
        }

        le.getPersistentDataContainer().set(KEY_SPAWNPOINT_ID, PersistentDataType.STRING, sp.id());
        le.getPersistentDataContainer().set(KEY_AI_PROFILE, PersistentDataType.STRING, sp.aiProfile());

        aliveBySpawnId.computeIfAbsent(sp.id(), k -> new HashSet<>()).add(le.getUniqueId());
        spawnIdByEntity.put(le.getUniqueId(), sp.id());
        return true;
    }

    private Location randomInRadiusSafe(Location center, double radius, String spawnpointId) {
        World world = center.getWorld();
        if (world == null) return null;

        ThreadLocalRandom rnd = ThreadLocalRandom.current();
        int unloadedCandidates = 0;
        int unsafeCandidates = 0;
        int attempts = Math.max(1, plugin.getConfig().getInt(
                "spawnpoints.max-random-location-attempts",
                plugin.getConfig().getInt("spawnpoints.safe-location-attempts", DEFAULT_SPAWN_ATTEMPTS)
        ));
        int verticalRange = Math.max(0, plugin.getConfig().getInt("spawnpoints.vertical-search-range", 3));
        int centerY = (int) Math.floor(center.getY());

        for (int attempt = 0; attempt < attempts; attempt++) {
            double angle = rnd.nextDouble(Math.PI * 2);
            double dist = rnd.nextDouble(Math.max(0.0, radius));

            double x = center.getX() + Math.cos(angle) * dist;
            double z = center.getZ() + Math.sin(angle) * dist;
            int blockX = (int) Math.floor(x);
            int blockZ = (int) Math.floor(z);
            int chunkX = blockX >> 4;
            int chunkZ = blockZ >> 4;

            if (!world.isChunkLoaded(chunkX, chunkZ)) {
                unloadedCandidates++;
                continue;
            }

            Location safeLocation = findSafeSpawnNearY(world, blockX, blockZ, x, z, centerY, verticalRange);
            if (safeLocation != null) return safeLocation;
            unsafeCandidates++;
        }

        debugSpawnpointSkip(spawnpointId, "no safe location near configured Y; unloadedChunks="
                + unloadedCandidates + ", unsafeCandidates=" + unsafeCandidates);
        return null;
    }

    private Location findSafeSpawnNearY(World world, int blockX, int blockZ, double x, double z,
                                        int centerY, int verticalRange) {
        for (int offset : verticalOffsets(verticalRange)) {
            int feetY = centerY + offset;
            if (feetY <= world.getMinHeight() || feetY + 1 >= world.getMaxHeight()) continue;

            Block below = world.getBlockAt(blockX, feetY - 1, blockZ);
            Block feet = world.getBlockAt(blockX, feetY, blockZ);
            Block head = world.getBlockAt(blockX, feetY + 1, blockZ);

            if (!below.getType().isSolid()) continue;
            if (!feet.isPassable() || feet.isLiquid()) continue;
            if (!head.isPassable() || head.isLiquid()) continue;

            return new Location(world, x, feetY, z);
        }
        return null;
    }

    private List<Integer> verticalOffsets(int range) {
        List<Integer> offsets = new ArrayList<>(range * 2 + 1);
        offsets.add(0);
        for (int distance = 1; distance <= range; distance++) {
            offsets.add(distance);
            offsets.add(-distance);
        }
        return offsets;
    }

    private int maxSpawnsPerTick() {
        return Math.max(1, plugin.getConfig().getInt("spawnpoints.max-spawns-per-tick", DEFAULT_MAX_SPAWNS_PER_TICK));
    }

    private boolean hasNearbyPlayer(Location center) {
        World world = center.getWorld();
        if (world == null) return false;

        double range = plugin.getConfig().getDouble("spawnpoints.activation-range", DEFAULT_SPAWN_ACTIVATION_RANGE);
        if (range <= 0.0) return true;

        double rangeSq = range * range;
        for (Player player : world.getPlayers()) {
            if (!player.isOnline() || player.isDead() || !player.isValid()) continue;
            if (player.getLocation().distanceSquared(center) <= rangeSq) return true;
        }
        return false;
    }

    private boolean isWithinActivationRange(Player player, Location center) {
        if (!player.getWorld().equals(center.getWorld())) return false;
        double range = plugin.getConfig().getDouble("spawnpoints.activation-range", DEFAULT_SPAWN_ACTIVATION_RANGE);
        if (range <= 0.0) return true;
        return player.getLocation().distanceSquared(center) <= range * range;
    }

    private void debugSpawnpointSkip(String spawnpointId, String reason) {
        if (!plugin.getConfig().getBoolean("debug.spawnpoints", false)) return;
        plugin.getLogger().info("[MobSpawn] Skipped spawnpoint " + spawnpointId + ": " + reason);
    }

    private void reconcileSpawnPoint(MobSpawnPoint sp) {
        Location center = sp.centerOrNull();
        if (center == null) return;

        Set<UUID> alive = aliveBySpawnId.computeIfAbsent(sp.id(), k -> new HashSet<>());
        pruneLoadedInvalidTrackedMobs(sp.id(), alive);
        adoptLoadedMobsAround(sp, center);
        enforceMaxAlive(sp);

        if (plugin.getConfig().getBoolean("debug.spawnpoints", false)) {
            plugin.getLogger().info("[MobSpawn] Reconciled " + sp.id()
                    + ": alive=" + aliveBySpawnId.getOrDefault(sp.id(), Set.of()).size()
                    + "/" + Math.max(0, sp.maxAlive()));
        }
    }

    private void adoptLoadedMobsAround(MobSpawnPoint sp, Location center) {
        World world = center.getWorld();
        if (world == null) return;

        double scanRadius = Math.max(sp.homeRadius(), sp.leashRadius()) + 16.0;
        int minChunkX = ((int) Math.floor(center.getX() - scanRadius)) >> 4;
        int maxChunkX = ((int) Math.floor(center.getX() + scanRadius)) >> 4;
        int minChunkZ = ((int) Math.floor(center.getZ() - scanRadius)) >> 4;
        int maxChunkZ = ((int) Math.floor(center.getZ() + scanRadius)) >> 4;

        for (int chunkX = minChunkX; chunkX <= maxChunkX; chunkX++) {
            for (int chunkZ = minChunkZ; chunkZ <= maxChunkZ; chunkZ++) {
                if (!world.isChunkLoaded(chunkX, chunkZ)) continue;
                Chunk chunk = world.getChunkAt(chunkX, chunkZ);
                adoptSpawnpointMobsFromChunk(chunk, Set.of(sp.id()));
            }
        }
    }

    private void adoptSpawnpointMobsFromChunk(Chunk chunk, Set<String> onlySpawnIds) {
        Set<String> affectedSpawnIds = new HashSet<>();

        for (Entity entity : chunk.getEntities()) {
            if (!(entity instanceof Mob mob)) continue;

            String spId = mob.getPersistentDataContainer().get(KEY_SPAWNPOINT_ID, PersistentDataType.STRING);
            if (spId == null) continue;
            if (!onlySpawnIds.isEmpty() && !onlySpawnIds.contains(spId)) continue;

            MobSpawnPoint sp = store.get(spId).orElse(null);
            if (sp == null || mob.isDead() || !mob.isValid()) {
                removeTrackedMob(mob);
                continue;
            }

            adoptSpawnpointMob(mob, spId, "chunk");
            affectedSpawnIds.add(spId);
        }

        for (String spId : affectedSpawnIds) {
            store.get(spId).ifPresent(this::enforceMaxAlive);
        }
    }

    private void adoptSpawnpointMob(Mob mob, String spId, String source) {
        mob.setRemoveWhenFarAway(false);
        boolean added = aliveBySpawnId.computeIfAbsent(spId, k -> new HashSet<>()).add(mob.getUniqueId());
        spawnIdByEntity.put(mob.getUniqueId(), spId);

        if (added && plugin.getConfig().getBoolean("debug.spawnpoints", false)) {
            plugin.getLogger().info("[MobSpawn] Adopted mob " + mob.getUniqueId()
                    + " for " + spId + " from " + source);
        }
    }

    private void pruneLoadedInvalidTrackedMobs(String spId, Set<UUID> alive) {
        Iterator<UUID> iterator = alive.iterator();
        while (iterator.hasNext()) {
            UUID uuid = iterator.next();
            Entity entity = plugin.getServer().getEntity(uuid);
            if (entity == null) continue;
            if (entity instanceof Mob mob && !mob.isDead() && mob.isValid()) continue;

            iterator.remove();
            spawnIdByEntity.remove(uuid);
        }
    }

    private void enforceMaxAlive(MobSpawnPoint sp) {
        Set<UUID> alive = aliveBySpawnId.computeIfAbsent(sp.id(), k -> new HashSet<>());
        pruneLoadedInvalidTrackedMobs(sp.id(), alive);

        int maxAlive = Math.max(0, sp.maxAlive());
        List<Mob> loadedMobs = trackedMobsFor(alive);
        if (loadedMobs.size() <= maxAlive) return;

        Location center = sp.centerOrNull();
        if (center != null) {
            loadedMobs.sort(Comparator.comparingDouble(mob -> distanceSquaredSameWorld(mob, center)));
        }

        int removed = 0;
        for (int i = maxAlive; i < loadedMobs.size(); i++) {
            removeTrackedMob(loadedMobs.get(i));
            removed++;
        }

        if (removed > 0) {
            debugSpawnpointSkip(sp.id(), "removed " + removed + " extra loaded mob(s)");
        }
    }

    // ------------------------------------------------------------
    // EVENTS
    // ------------------------------------------------------------

    @EventHandler
    public void onChunkLoad(ChunkLoadEvent event) {
        Set<String> affected = new HashSet<>();

        for (Entity entity : event.getChunk().getEntities()) {
            if (!(entity instanceof Mob mob)) continue;

            String spId = mob.getPersistentDataContainer().get(KEY_SPAWNPOINT_ID, PersistentDataType.STRING);
            if (spId == null) continue;

            MobSpawnPoint sp = store.get(spId).orElse(null);
            if (sp == null || mob.isDead() || !mob.isValid()) {
                removeTrackedMob(mob);
                continue;
            }

            adoptSpawnpointMob(mob, spId, "chunk-load");
            affected.add(spId);
        }

        for (String spId : affected) {
            store.get(spId).ifPresent(this::enforceMaxAlive);
        }
    }

    @EventHandler
    public void onPlayerJoin(PlayerJoinEvent event) {
        plugin.getServer().getScheduler().runTaskLater(plugin, () -> reconcileNearbySpawnPoints(event.getPlayer()), 2L);
    }

    @EventHandler
    public void onPlayerChangedWorld(PlayerChangedWorldEvent event) {
        plugin.getServer().getScheduler().runTaskLater(plugin, () -> reconcileNearbySpawnPoints(event.getPlayer()), 2L);
    }

    private void reconcileNearbySpawnPoints(Player player) {
        if (!player.isOnline() || !player.isValid()) return;

        for (MobSpawnPoint sp : store.all()) {
            if (!sp.enabled()) continue;
            Location center = sp.centerOrNull();
            if (center == null || !center.getWorld().equals(player.getWorld())) continue;
            if (!isWithinActivationRange(player, center)) continue;
            reconcileSpawnPoint(sp);
        }
    }

    @EventHandler
    public void onDeath(EntityDeathEvent e) {
        LivingEntity le = e.getEntity();
        String spId = le.getPersistentDataContainer().get(KEY_SPAWNPOINT_ID, PersistentDataType.STRING);
        if (spId == null) return;

        spawnIdByEntity.remove(le.getUniqueId());
        aliveBySpawnId.getOrDefault(spId, Set.of()).remove(le.getUniqueId());
        // No pending logic anymore; respawn tick will refill
    }

    // Returning = cannot target anything
    // wild_boar = only allowed target while engaged
    @EventHandler(priority = EventPriority.HIGHEST)
    public void onTarget(EntityTargetLivingEntityEvent e) {
        if (!(e.getEntity() instanceof Mob mob)) return;

        Long returning = mob.getPersistentDataContainer().get(KEY_RETURNING_SINCE_MS, PersistentDataType.LONG);
        if (returning != null) {
            e.setCancelled(true);
            return;
        }

        String ai = mob.getPersistentDataContainer().get(KEY_AI_PROFILE, PersistentDataType.STRING);
        if (!"wild_boar".equalsIgnoreCase(ai)) return;

        if (!(e.getTarget() instanceof Player target)) {
            e.setCancelled(true);
            clearBoarEngagement(mob);
            return;
        }

        long now = System.currentTimeMillis();
        Long until = mob.getPersistentDataContainer().get(KEY_ENGAGED_UNTIL_MS, PersistentDataType.LONG);
        String allowed = mob.getPersistentDataContainer().get(KEY_ALLOWED_TARGET, PersistentDataType.STRING);

        if (until == null || until < now || allowed == null || !allowed.equals(target.getUniqueId().toString())) {
            e.setCancelled(true);
            clearBoarEngagement(mob);
        }
    }

    // Returning mobs take no vanilla damage
    @EventHandler(priority = EventPriority.HIGHEST)
    public void onAnyDamage(EntityDamageEvent e) {
        if (!(e.getEntity() instanceof Mob mob)) return;
        Long returning = mob.getPersistentDataContainer().get(KEY_RETURNING_SINCE_MS, PersistentDataType.LONG);
        if (returning != null) e.setCancelled(true);
    }

    // Returning mobs must not DEAL damage
    @EventHandler(priority = EventPriority.HIGHEST)
    public void onReturningMobDealsDamage(EntityDamageByEntityEvent e) {
        if (!(e.getDamager() instanceof Mob mob)) return;
        Long returning = mob.getPersistentDataContainer().get(KEY_RETURNING_SINCE_MS, PersistentDataType.LONG);
        if (returning != null) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onWildBoarSweepDamage(EntityDamageByEntityEvent e) {
        if (e.getCause() != EntityDamageEvent.DamageCause.ENTITY_SWEEP_ATTACK) return;
        if (!(e.getEntity() instanceof Mob mob)) return;

        String spId = mob.getPersistentDataContainer().get(KEY_SPAWNPOINT_ID, PersistentDataType.STRING);
        if (spId == null) return;

        MobSpawnPoint sp = store.get(spId).orElse(null);
        if (sp == null || !"off".equalsIgnoreCase(sp.assistMode())) return;

        String ai = mob.getPersistentDataContainer().get(KEY_AI_PROFILE, PersistentDataType.STRING);
        if (!"wild_boar".equalsIgnoreCase(ai)) return;

        e.setCancelled(true);
        debugBoarEngage(mob, e.getCause(), sp.assistMode(), "sweep-cancelled");
    }

    // Engage + custom assist range (wild_boar only)
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onDamage(EntityDamageByEntityEvent e) {
        if (!(e.getEntity() instanceof Mob mob)) return;

        String spId = mob.getPersistentDataContainer().get(KEY_SPAWNPOINT_ID, PersistentDataType.STRING);
        if (spId == null) return;

        MobSpawnPoint sp = store.get(spId).orElse(null);
        if (sp == null) return;

        String ai = mob.getPersistentDataContainer().get(KEY_AI_PROFILE, PersistentDataType.STRING);
        if (!"wild_boar".equalsIgnoreCase(ai)) return;

        Long returning = mob.getPersistentDataContainer().get(KEY_RETURNING_SINCE_MS, PersistentDataType.LONG);
        if (returning != null) return;

        Player attacker = extractPlayerAttacker(e.getDamager());
        if (attacker == null) return;

        long now = System.currentTimeMillis();
        engageMobToPlayer(mob, attacker, now, e.getCause(), sp.assistMode(), "direct");

        // Assist behavior
        String assist = sp.assistMode().toLowerCase(Locale.ROOT);
        if ("custom".equals(assist)) {
            assistNearby(spId, sp, attacker, mob.getLocation(), now, e.getCause());
        }
        // "off" -> do nothing (no others engaged)
        // "vanilla" -> do nothing.
    }

    private Player extractPlayerAttacker(Entity damager) {
        if (damager instanceof Player p) return p;
        if (damager instanceof Projectile proj && proj.getShooter() instanceof Player p) return p;
        return null;
    }

    private void engageMobToPlayer(Mob mob, Player p, long now, EntityDamageEvent.DamageCause cause, String assistMode, String source) {
        mob.getPersistentDataContainer().set(KEY_ALLOWED_TARGET, PersistentDataType.STRING, p.getUniqueId().toString());
        mob.getPersistentDataContainer().set(KEY_ENGAGED_UNTIL_MS, PersistentDataType.LONG, now + ENGAGED_MS);
        debugBoarEngage(mob, cause, assistMode, source);
    }

    private void assistNearby(String spId, MobSpawnPoint sp, Player attacker, Location hitLoc, long now, EntityDamageEvent.DamageCause cause) {
        double range = Math.max(0.0, sp.assistRange());
        double rangeSq = range * range;

        World w = hitLoc.getWorld();
        if (w == null) return;

        for (Mob other : w.getEntitiesByClass(Mob.class)) {
            if (other.isDead()) continue;

            String otherSpId = other.getPersistentDataContainer().get(KEY_SPAWNPOINT_ID, PersistentDataType.STRING);
            if (otherSpId == null || !otherSpId.equals(spId)) continue;

            Long returning = other.getPersistentDataContainer().get(KEY_RETURNING_SINCE_MS, PersistentDataType.LONG);
            if (returning != null) continue;

            String ai = other.getPersistentDataContainer().get(KEY_AI_PROFILE, PersistentDataType.STRING);
            if (!"wild_boar".equalsIgnoreCase(ai)) continue;

            if (range > 0 && other.getLocation().distanceSquared(hitLoc) > rangeSq) continue;

            engageMobToPlayer(other, attacker, now, cause, sp.assistMode(), "assist");
        }
    }

    private void debugBoarEngage(Mob mob, EntityDamageEvent.DamageCause cause, String assistMode, String source) {
        if (!DEBUG_BOAR_ENGAGE) return;
        plugin.getLogger().info("[WildBoarAI] " + source
                + " mob=" + mob.getUniqueId()
                + " cause=" + cause
                + " assist=" + assistMode);
    }

    // ------------------------------------------------------------
    // LEASH / HOME / RETURNING
    // ------------------------------------------------------------

    private void tickLeashHome() {
        long now = System.currentTimeMillis();

        for (Mob mob : trackedSpawnpointMobs()) {
            String spId = mob.getPersistentDataContainer().get(KEY_SPAWNPOINT_ID, PersistentDataType.STRING);
            if (spId == null) continue;

            MobSpawnPoint sp = store.get(spId).orElse(null);
            if (sp == null) continue;

            Location center = sp.centerOrNull();
            if (center == null) continue;

            String ai = mob.getPersistentDataContainer().get(KEY_AI_PROFILE, PersistentDataType.STRING);
            boolean isWildBoar = "wild_boar".equalsIgnoreCase(ai);

            double distSq = mob.getLocation().distanceSquared(center);
            double homeSq = sp.homeRadius() * sp.homeRadius();
            double leashSq = sp.leashRadius() * sp.leashRadius();

            Long returningSince = mob.getPersistentDataContainer().get(KEY_RETURNING_SINCE_MS, PersistentDataType.LONG);

            // While returning: neutral + invuln + go home, with 30s teleport failsafe
            if (returningSince != null) {
                // Neutralize
                mob.setTarget(null);
                mob.getPersistentDataContainer().remove(KEY_ALLOWED_TARGET);
                mob.getPersistentDataContainer().remove(KEY_ENGAGED_UNTIL_MS);
                mob.getPersistentDataContainer().remove(KEY_NEXT_ATTACK_MS);
                hardCalm(mob);

                mob.setInvulnerable(true);

                // Try to move normally
                moveToCenter(mob, center);

                // Done?
                if (distSq <= homeSq) {
                    finishReturning(mob);
                    continue;
                }

                // Failsafe teleport if stuck too long
                if (now - returningSince > RETURN_TELEPORT_MS) {
                    Location tp = safeTpNearCenter(center);
                    mob.teleport(tp);
                    finishReturning(mob);
                }

                continue;
            }

            // If not vanilla assist, calm any non-engaged wild boar.
            if (isWildBoar && !sp.assistMode().equalsIgnoreCase("vanilla")) {
                forceCalmIfNotEngaged(mob, now);
            }

            // If has target and leaves leash -> reset
            if (mob.getTarget() != null) {
                if (distSq > leashSq) {
                    resetAndReturn(mob, center, now);
                }
            } else {
                // No target: if wandered outside home -> return
                if (distSq > homeSq) {
                    startReturning(mob, center, now);
                }
            }
        }
    }

    private void tickWildBoarCombat() {
        long now = System.currentTimeMillis();

        for (Mob mob : trackedSpawnpointMobs()) {
            if (mob.isDead() || !mob.isValid()) continue;

            String ai = mob.getPersistentDataContainer().get(KEY_AI_PROFILE, PersistentDataType.STRING);
            if (!"wild_boar".equalsIgnoreCase(ai)) continue;

            Long returning = mob.getPersistentDataContainer().get(KEY_RETURNING_SINCE_MS, PersistentDataType.LONG);
            if (returning != null) continue;

            String spId = mob.getPersistentDataContainer().get(KEY_SPAWNPOINT_ID, PersistentDataType.STRING);
            if (spId == null) continue;

            MobSpawnPoint sp = store.get(spId).orElse(null);
            if (sp == null) continue;

            Location center = sp.centerOrNull();
            if (center == null) continue;

            double leashSq = sp.leashRadius() * sp.leashRadius();
            if (mob.getLocation().distanceSquared(center) > leashSq) {
                resetAndReturn(mob, center, now);
                continue;
            }

            Player target = resolveAllowedTarget(mob, now);
            if (target == null) {
                clearBoarEngagement(mob);
                continue;
            }

            if (!isValidBoarTarget(mob, target, sp, center, now)) {
                resetAndReturn(mob, center, now);
                continue;
            }

            moveBoarTowardTarget(mob, target);
            tryBoarMeleeAttack(mob, target, now);
        }
    }

    private List<Mob> trackedSpawnpointMobs() {
        List<Mob> mobs = new ArrayList<>();
        for (UUID uuid : new ArrayList<>(spawnIdByEntity.keySet())) {
            Entity entity = plugin.getServer().getEntity(uuid);
            if (entity == null) {
                continue;
            }

            if (entity instanceof Mob mob && !mob.isDead() && mob.isValid()) {
                mobs.add(mob);
                continue;
            }

            String spId = spawnIdByEntity.remove(uuid);
            if (spId != null) {
                Set<UUID> alive = aliveBySpawnId.get(spId);
                if (alive != null) alive.remove(uuid);
            }
        }
        return mobs;
    }

    private void startReturning(Mob mob, Location center, long now) {
        mob.getPersistentDataContainer().set(KEY_RETURNING_SINCE_MS, PersistentDataType.LONG, now);

        mob.setTarget(null);
        mob.getPersistentDataContainer().remove(KEY_ALLOWED_TARGET);
        mob.getPersistentDataContainer().remove(KEY_ENGAGED_UNTIL_MS);

        hardCalm(mob);
        mob.setInvulnerable(true);

        moveToCenter(mob, center);
    }

    private void finishReturning(Mob mob) {
        mob.getPersistentDataContainer().remove(KEY_RETURNING_SINCE_MS);

        mob.setInvulnerable(false);

        mob.setTarget(null);
        mob.getPersistentDataContainer().remove(KEY_ALLOWED_TARGET);
        mob.getPersistentDataContainer().remove(KEY_ENGAGED_UNTIL_MS);
        mob.getPersistentDataContainer().remove(KEY_NEXT_ATTACK_MS);

        hardCalm(mob);
        try { mob.getPathfinder().stopPathfinding(); } catch (Throwable ignored) {}
    }

    private void resetAndReturn(Mob mob, Location center, long now) {
        mob.setTarget(null);

        // Heal Bukkit HP
        try {
            AttributeInstance maxAttr = mob.getAttribute(Attribute.MAX_HEALTH);
            double bukkitMax = (maxAttr != null) ? maxAttr.getValue() : mob.getMaxHealth();
            if (bukkitMax <= 0) bukkitMax = 20.0;
            mob.setHealth(Math.min(bukkitMax, mob.getMaxHealth() <= 0 ? bukkitMax : mob.getMaxHealth()));
        } catch (Throwable ignored) {}

        // Heal custom HP (your system)
        try {
            double customMax = customMobManager.getMaxHp(mob);
            if (customMax > 0) {
                customMobManager.setCurrentHp(mob, customMax);
                customMobManager.updateHpName(mob);
            }
        } catch (Throwable ignored) {}

        startReturning(mob, center, now);
    }

    private Location safeTpNearCenter(Location center) {
        Location tp = center.clone();
        World w = tp.getWorld();
        if (w == null) return tp;

        int y = w.getHighestBlockYAt(tp) + 1;
        tp.setY(y);
        return tp;
    }

    private void moveToCenter(Mob mob, Location center) {
        try {
            mob.getPathfinder().moveTo(center);
        } catch (Throwable ignored) {
            // if pathfinder not available (rare), do nothing
        }
    }

    private void hardCalm(Mob mob) {
        mob.setTarget(null);
    }

    private void forceCalmIfNotEngaged(Mob mob, long now) {
        Long until = mob.getPersistentDataContainer().get(KEY_ENGAGED_UNTIL_MS, PersistentDataType.LONG);
        String allowed = mob.getPersistentDataContainer().get(KEY_ALLOWED_TARGET, PersistentDataType.STRING);

        boolean engaged = until != null && until >= now && allowed != null && !allowed.isBlank();
        if (engaged) return;

        mob.getPersistentDataContainer().remove(KEY_ALLOWED_TARGET);
        mob.getPersistentDataContainer().remove(KEY_ENGAGED_UNTIL_MS);
        mob.getPersistentDataContainer().remove(KEY_NEXT_ATTACK_MS);
        hardCalm(mob);
        try { mob.getPathfinder().stopPathfinding(); } catch (Throwable ignored) {}
    }

    private Player resolveAllowedTarget(Mob mob, long now) {
        Long until = mob.getPersistentDataContainer().get(KEY_ENGAGED_UNTIL_MS, PersistentDataType.LONG);
        String allowed = mob.getPersistentDataContainer().get(KEY_ALLOWED_TARGET, PersistentDataType.STRING);
        if (until == null || until < now || allowed == null || allowed.isBlank()) {
            return null;
        }

        UUID uuid;
        try {
            uuid = UUID.fromString(allowed);
        } catch (IllegalArgumentException ignored) {
            return null;
        }

        Entity entity = plugin.getServer().getEntity(uuid);
        if (!(entity instanceof Player player)) return null;
        if (!player.isOnline() || player.isDead() || !player.isValid()) return null;
        return player;
    }

    private boolean isValidBoarTarget(Mob mob, Player target, MobSpawnPoint sp, Location center, long now) {
        if (mob.isDead() || !mob.isValid()) return false;
        if (target == null || !target.isOnline() || target.isDead() || !target.isValid()) return false;
        if (!target.getWorld().equals(mob.getWorld())) return false;

        Long returning = mob.getPersistentDataContainer().get(KEY_RETURNING_SINCE_MS, PersistentDataType.LONG);
        if (returning != null) return false;

        Long until = mob.getPersistentDataContainer().get(KEY_ENGAGED_UNTIL_MS, PersistentDataType.LONG);
        String allowed = mob.getPersistentDataContainer().get(KEY_ALLOWED_TARGET, PersistentDataType.STRING);
        if (until == null || until < now || allowed == null) return false;
        if (!allowed.equals(target.getUniqueId().toString())) return false;

        double leashSq = sp.leashRadius() * sp.leashRadius();
        return target.getLocation().distanceSquared(center) <= leashSq;
    }

    private void clearBoarEngagement(Mob mob) {
        mob.getPersistentDataContainer().remove(KEY_ALLOWED_TARGET);
        mob.getPersistentDataContainer().remove(KEY_ENGAGED_UNTIL_MS);
        mob.getPersistentDataContainer().remove(KEY_NEXT_ATTACK_MS);
        hardCalm(mob);
        try { mob.getPathfinder().stopPathfinding(); } catch (Throwable ignored) {}
    }

    private void moveBoarTowardTarget(Mob mob, Player target) {
        mob.setTarget(target);
        try {
            mob.getPathfinder().moveTo(target.getLocation());
        } catch (Throwable ignored) {
            // Pathfinding can fail on unusual terrain; the next combat tick retries.
        }
    }

    private void tryBoarMeleeAttack(Mob mob, Player target, long now) {
        double meleeRange = getBoarMeleeRange(mob);
        if (mob.getLocation().distanceSquared(target.getLocation()) > meleeRange * meleeRange) {
            return;
        }

        if (!canBoarAttackNow(mob, now)) return;
        markBoarAttackCooldown(mob, now);

        target.damage(0.1, mob);
        mob.getWorld().playSound(mob.getLocation(), Sound.ENTITY_PIG_AMBIENT, 0.8f, 0.8f);
        mob.getWorld().spawnParticle(
                Particle.CRIT,
                target.getLocation().add(0, target.getHeight() * 0.5, 0),
                6, 0.25, 0.25, 0.25, 0.0
        );
    }

    private double getBoarMeleeRange(Mob mob) {
        CustomMobType type = customMobManager.getType(mob);
        if (type == CustomMobType.Baby_Wild_Boar) {
            return BABY_WILD_BOAR_MELEE_RANGE;
        }
        return WILD_BOAR_MELEE_RANGE;
    }

    private boolean canBoarAttackNow(Mob mob, long now) {
        Long nextAttack = mob.getPersistentDataContainer().get(KEY_NEXT_ATTACK_MS, PersistentDataType.LONG);
        return nextAttack == null || now >= nextAttack;
    }

    private void markBoarAttackCooldown(Mob mob, long now) {
        mob.getPersistentDataContainer().set(
                KEY_NEXT_ATTACK_MS,
                PersistentDataType.LONG,
                now + WILD_BOAR_ATTACK_COOLDOWN_MS
        );
    }

    // ------------------------------------------------------------
    // CLEANUP / RECONCILE
    // ------------------------------------------------------------

    private void reconcileMissingMobs() {
        for (MobSpawnPoint sp : store.all()) {
            Set<UUID> alive = aliveBySpawnId.computeIfAbsent(sp.id(), k -> new HashSet<>());
            cleanupDead(alive);
        }

        rebuildAliveTrackingFromWorlds();
    }

    private void cleanupDead(Set<UUID> uuids) {
        Iterator<UUID> it = uuids.iterator();
        while (it.hasNext()) {
            UUID id = it.next();
            Entity entity = plugin.getServer().getEntity(id);
            if (entity == null) {
                continue;
            }

            if (!(entity instanceof Mob mob) || mob.isDead() || !mob.isValid()) {
                it.remove();
                spawnIdByEntity.remove(id);
            }
        }
    }

    // ------------------------------------------------------------
    // API called by GUI / Command
    // ------------------------------------------------------------

    public void onSpawnPointAdded(String spId) {
        aliveBySpawnId.putIfAbsent(spId, new HashSet<>());
        nextSpawnAtMs.putIfAbsent(spId, 0L);
        // No instant burst; tickRespawns will handle it respecting delay
    }

    public void onSpawnPointRemoved(String spId) {
        // remove currently alive entities for that spawnpoint
        Set<UUID> alive = aliveBySpawnId.getOrDefault(spId, Set.of());
        for (UUID uuid : alive) {
            Entity ent = plugin.getServer().getEntity(uuid);
            if (ent != null) ent.remove();
            spawnIdByEntity.remove(uuid);
        }
        aliveBySpawnId.remove(spId);
        nextSpawnAtMs.remove(spId);
    }
}
