package de.deinname.statsplugin.foraging;

import com.comphenix.protocol.PacketType;
import com.comphenix.protocol.ProtocolLibrary;
import com.comphenix.protocol.events.ListenerPriority;
import com.comphenix.protocol.events.PacketAdapter;
import com.comphenix.protocol.events.PacketEvent;
import com.comphenix.protocol.wrappers.BlockPosition;
import com.comphenix.protocol.wrappers.EnumWrappers;
import de.deinname.statsplugin.StatsManager;
import de.deinname.statsplugin.gathering.GatheringEffectSource;
import de.deinname.statsplugin.gathering.GatheringZoneEffectManager;
import de.deinname.statsplugin.npcshop.ConfigTemplateItemProvider;
import de.deinname.statsplugin.quests.QuestManager;
import de.deinname.statsplugin.quests.integration.QuestIntegrationService;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Bukkit;
import org.bukkit.block.Block;
import org.bukkit.block.data.BlockData;
import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockDamageAbortEvent;
import org.bukkit.event.block.BlockDamageEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerChangedWorldEvent;
import org.bukkit.event.player.PlayerGameModeChangeEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerItemHeldEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitTask;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Queue;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.atomic.AtomicInteger;

public final class ForagingManager implements Listener {
    private static final AtomicInteger NEXT_CRACK_ID = new AtomicInteger(50_000);

    private final JavaPlugin plugin;
    private final StatsManager stats;
    private final QuestManager quests;
    private final ForagingStore store;
    private final ConfigTemplateItemProvider templates;
    private final GatheringZoneEffectManager gatheringEffects;
    private final Map<UUID, ForagingSession> sessions = new HashMap<>();
    private final Map<TreeKey, TreeInstance> activeTreeInstances = new HashMap<>();
    private PacketAdapter packetListener;
    private BukkitTask sessionTask;
    private BukkitTask zoneEffectsTask;
    private QuestIntegrationService questIntegration;

    public ForagingManager(JavaPlugin plugin, StatsManager stats, QuestManager quests, ForagingStore store,
                           GatheringZoneEffectManager gatheringEffects) {
        this.plugin = plugin;
        this.stats = stats;
        this.quests = quests;
        this.store = store;
        this.templates = new ConfigTemplateItemProvider(plugin);
        this.gatheringEffects = gatheringEffects;
        registerPackets();
        ensureZoneEffectsTask();
    }

    public void setQuestIntegration(QuestIntegrationService questIntegration) {
        this.questIntegration = questIntegration;
    }

    public ForagingStore store() { return store; }

    public void reload() {
        for (UUID id : sessions.keySet().stream().toList()) clearSession(id, "reload");
        store.load();
        if (zoneEffectsTask != null) {
            zoneEffectsTask.cancel();
            zoneEffectsTask = null;
        }
        if (zoneEffectsEnabled()) {
            ensureZoneEffectsTask();
        } else {
            for (Player player : plugin.getServer().getOnlinePlayers()) {
                restoreZoneEffects(player);
            }
        }
    }

    public void shutdown() {
        for (UUID id : sessions.keySet().stream().toList()) clearSession(id, "shutdown");
        for (TreeInstance instance : activeTreeInstances.values()) {
            instance.respawnTask().cancel();
        }
        activeTreeInstances.clear();
        if (sessionTask != null) sessionTask.cancel();
        if (zoneEffectsTask != null) {
            zoneEffectsTask.cancel();
            zoneEffectsTask = null;
        }
        for (Player player : plugin.getServer().getOnlinePlayers()) {
            restoreZoneEffects(player);
        }
        if (packetListener != null) {
            try {
                ProtocolLibrary.getProtocolManager().removePacketListener(packetListener);
            } catch (Throwable ignored) {
            }
            packetListener = null;
        }
    }

    private void registerPackets() {
        boolean detected = plugin.getServer().getPluginManager().getPlugin("ProtocolLib") != null;
        plugin.getLogger().info("[Foraging] ProtocolLib detected: " + detected);
        if (!detected) {
            plugin.getLogger().info("[Foraging] BLOCK_DIG listener registered: false");
            return;
        }
        try {
            packetListener = new PacketAdapter(plugin, ListenerPriority.HIGHEST, PacketType.Play.Client.BLOCK_DIG) {
                @Override
                public void onPacketReceiving(PacketEvent event) {
                    handleDigPacket(event);
                }
            };
            ProtocolLibrary.getProtocolManager().addPacketListener(packetListener);
            plugin.getLogger().info("[Foraging] BLOCK_DIG listener registered: true");
        } catch (Throwable t) {
            packetListener = null;
            plugin.getLogger().warning("[Foraging] BLOCK_DIG listener registered: false (" + t.getMessage() + ")");
        }
    }

    private void handleDigPacket(PacketEvent event) {
        Player player = event.getPlayer();
        if (player == null) return;
        EnumWrappers.PlayerDigType action;
        BlockPosition position;
        try {
            action = event.getPacket().getPlayerDigTypes().read(0);
            position = event.getPacket().getBlockPositionModifier().read(0);
        } catch (Throwable ignored) {
            return;
        }
        if (action == null || position == null) return;
        UUID playerId = player.getUniqueId();
        int x = position.getX();
        int y = position.getY();
        int z = position.getZ();
        boolean async = !Bukkit.isPrimaryThread();
        debugPacket("received async=" + async + " action=" + action + " pos=" + x + "," + y + "," + z);
        Bukkit.getScheduler().runTask(plugin, () -> {
            Player syncPlayer = Bukkit.getPlayer(playerId);
            if (syncPlayer == null || !syncPlayer.isOnline()) return;
            debugPacketSync("handling action=" + action + " player=" + syncPlayer.getName()
                    + " pos=" + x + "," + y + "," + z);
            handleDigPacketSync(syncPlayer, action, x, y, z);
        });
        debugPacket("scheduled sync handler");
    }

    private void handleDigPacketSync(Player player, EnumWrappers.PlayerDigType action, int x, int y, int z) {
        if (canBypass(player)) return;
        Block block = new Location(player.getWorld(), x, y, z).getBlock();
        ForagingSession existing = sessions.get(player.getUniqueId());
        boolean sameSession = existing != null && existing.key().equals(BlockKey.of(block));
        if (!isConfiguredLog(block.getType()) && !sameSession) return;

        switch (action) {
            case START_DESTROY_BLOCK -> {
                Match match = match(block.getLocation(), block.getType(), player, false);
                boolean started = startFromBlock(player, block, true);
                ForagingSession session = sessions.get(player.getUniqueId());
                if (session != null && session.key().equals(BlockKey.of(block))) {
                    sendCrack(player, session, session.progress(), true);
                }
                debugPacket("START player=" + player.getName()
                        + " material=" + block.getType()
                        + " resource=" + (match == null ? "NONE" : match.resource().id())
                        + " zone=" + (match == null ? "NONE" : match.zone().id())
                        + " valid=" + (session != null && session.key().equals(BlockKey.of(block)))
                        + " sessionStart=" + started
                        + " seconds=" + (session == null ? 0.0 : session.requiredSeconds()));
            }
            case STOP_DESTROY_BLOCK -> {
                ForagingSession session = sessions.get(player.getUniqueId());
                if (session != null && session.key().equals(BlockKey.of(block))) {
                    double progress = session.progress();
                    if (progress >= 1.0) {
                        debugPacket("STOP player=" + player.getName() + " material=" + block.getType()
                                + " keepSession=false complete=true");
                        completeForagingBlock(player, session);
                    } else {
                        player.sendBlockChange(block.getLocation(), block.getBlockData());
                        sendCrack(player, session, progress, true);
                        debugPacket("STOP player=" + player.getName() + " material=" + block.getType()
                                + " keepSession=true reset=false complete=false");
                    }
                } else {
                    player.sendBlockChange(block.getLocation(), block.getBlockData());
                }
            }
            case ABORT_DESTROY_BLOCK -> {
                if (sameSession) {
                    debugPacket("ABORT player=" + player.getName() + " material=" + block.getType()
                            + " clearSession=true");
                    clearSession(player.getUniqueId(), "abort");
                    updateZoneEffects(player);
                }
            }
            default -> {
            }
        }
    }

    private void ensureZoneEffectsTask() {
        if (zoneEffectsTask != null || !zoneEffectsEnabled()) return;
        long period = Math.max(5L, store.yaml().getLong("foraging.zoneEffects.refreshTicks", 20L));
        zoneEffectsTask = plugin.getServer().getScheduler().runTaskTimer(plugin, () -> {
            for (Player player : plugin.getServer().getOnlinePlayers()) {
                updateZoneEffects(player);
            }
        }, 1L, period);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = false)
    public void onDamage(BlockDamageEvent event) {
        Player player = event.getPlayer();
        if (canBypass(player)) return;
        if (!isConfiguredLog(event.getBlock().getType())) return;
        event.setCancelled(true);
        event.setInstaBreak(false);
        boolean started = startFromBlock(player, event.getBlock(), true);
        Match match = match(event.getBlock().getLocation(), event.getBlock().getType(), player, false);
        ForagingSession session = sessions.get(player.getUniqueId());
        if (session != null && session.key().equals(BlockKey.of(event.getBlock()))) {
            sendCrack(player, session, session.progress(), true);
        }
        debugDamage("START player=" + player.getName()
                + " material=" + event.getBlock().getType()
                + " resource=" + (match == null ? "NONE" : match.resource().id())
                + " valid=" + (session != null && session.key().equals(BlockKey.of(event.getBlock())))
                + " sessionStart=" + started
                + " seconds=" + (session == null ? 0.0 : session.requiredSeconds()));
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = false)
    public void onBreak(BlockBreakEvent event) {
        Player player = event.getPlayer();
        if (canBypass(player)) return;
        Block block = event.getBlock();
        if (!isConfiguredLog(block.getType())) return;
        event.setCancelled(true);
        event.setDropItems(false);
        event.setExpToDrop(0);
        ForagingSession session = sessions.get(player.getUniqueId());
        if (session == null || !session.key().equals(BlockKey.of(block))) {
            startFromBlock(player, block, true);
            player.sendBlockChange(block.getLocation(), block.getBlockData());
            debugBreak("cancelledEarly player=" + player.getName() + " material=" + block.getType() + " resync=true");
        } else {
            player.sendBlockChange(block.getLocation(), block.getBlockData());
            debugBreak("cancelledEarly player=" + player.getName() + " material=" + block.getType() + " resync=true");
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = false)
    public void onInteract(PlayerInteractEvent event) {
        if (!store.yaml().getBoolean("foraging.interaction.cancelAxeRightClick", true)) return;
        if (event.getAction() != Action.RIGHT_CLICK_BLOCK) return;
        Player player = event.getPlayer();
        if (canBypass(player)) return;
        if (player.getGameMode() != GameMode.SURVIVAL && player.getGameMode() != GameMode.ADVENTURE) return;
        Block block = event.getClickedBlock();
        if (block == null || !isConfiguredLog(block.getType())) return;
        if (!toolMatches(event.getItem(), Set.of("AXE"))) return;
        Match match = match(block.getLocation(), block.getType(), player, false);
        if (match == null) return;
        event.setCancelled(true);
        event.setUseInteractedBlock(Event.Result.DENY);
        event.setUseItemInHand(Event.Result.DENY);
        debugInteract("cancelAxeRightClick player=" + player.getName() + " block=" + block.getType());
    }

    @EventHandler public void onAbort(BlockDamageAbortEvent event) {
        ForagingSession session = sessions.get(event.getPlayer().getUniqueId());
        if (session != null && session.key().equals(BlockKey.of(event.getBlock()))) {
            clearSession(event.getPlayer().getUniqueId(), "damage aborted");
        }
    }

    @EventHandler public void onHeld(PlayerItemHeldEvent event) { clearSession(event.getPlayer().getUniqueId(), "tool changed"); }
    @EventHandler public void onQuit(PlayerQuitEvent event) { clearSession(event.getPlayer().getUniqueId(), "quit"); restoreZoneEffects(event.getPlayer()); }
    @EventHandler public void onDeath(PlayerDeathEvent event) { clearSession(event.getEntity().getUniqueId(), "death"); restoreZoneEffects(event.getEntity()); }
    @EventHandler public void onWorld(PlayerChangedWorldEvent event) { clearSession(event.getPlayer().getUniqueId(), "world changed"); restoreZoneEffects(event.getPlayer()); }
    @EventHandler public void onGameMode(PlayerGameModeChangeEvent event) {
        plugin.getServer().getScheduler().runTask(plugin, () -> updateZoneEffects(event.getPlayer()));
    }

    private boolean startFromBlock(Player player, Block block, boolean messages) {
        Match match = match(block.getLocation(), block.getType(), player, messages);
        if (match == null || !checkRequirements(player, match, messages)) return false;
        ForagingSession existing = sessions.get(player.getUniqueId());
        if (existing != null && existing.key().equals(BlockKey.of(block))
                && existing.resourceId().equals(match.resource().id())) {
            existing.markTargeted();
            updateZoneEffects(player);
            return false;
        }
        if (existing != null) clearSession(player.getUniqueId(), "changed tree");
        TreeInstance activeTree = activeTreeFor(match.zone().id(), match.resource().id(), BlockKey.of(block));
        TreeSnapshot snapshot = activeTree == null ? detectTree(block, match.resource()) : activeTree.snapshot();
        TreeKey treeKey = activeTree == null
                ? new TreeKey(match.zone().id(), match.resource().id(), rootKey(snapshot, BlockKey.of(block)))
                : activeTree.key();
        String treeReason = treeValidityReason(match.resource(), snapshot);
        if (!treeReason.equals("ok") && !treeReason.equals("logs-only tree allowed")) {
            debugTree("clicked=" + block.getType()
                    + " resource=" + match.resource().id()
                    + " requireLeaves=" + match.resource().requireLeavesNearby()
                    + " logs=" + snapshot.logs().size()
                    + " seedLeaves=" + snapshot.seedLeaves()
                    + " leaves=" + snapshot.leaves().size()
                    + " valid=false reason=" + treeReason);
            if (messages) player.sendMessage("§cThat does not look like a valid tree.");
            return false;
        }
        double required = actualSeconds(player, match.resource());
        ForagingSession session = new ForagingSession(player.getUniqueId(), BlockKey.of(block), block.getLocation(),
                block.getBlockData(), match.resource().id(), match.zone().id(), System.currentTimeMillis(),
                System.currentTimeMillis(), required, player.getInventory().getItemInMainHand().getType(),
                snapshot, treeKey, NEXT_CRACK_ID.getAndIncrement());
        sessions.put(player.getUniqueId(), session);
        updateZoneEffects(player);
        ensureSessionTask();
        sendCrack(player, session, 0.0, true);
        debugSession("start player=" + player.getName() + " resource=" + match.resource().id()
                + " seconds=" + required
                + " logs=" + snapshot.logs().size() + " leaves=" + snapshot.leaves().size());
        debugTree("logs=" + snapshot.logs().size()
                + " seedLeaves=" + snapshot.seedLeaves()
                + " leaves=" + snapshot.leaves().size()
                + " rejectedLeaves=" + snapshot.rejectedLeaves()
                + " valid=true reason=" + treeReason);
        return true;
    }

    private void ensureSessionTask() {
        if (sessionTask != null) return;
        sessionTask = plugin.getServer().getScheduler().runTaskTimer(plugin, () -> {
            long now = System.currentTimeMillis();
            for (ForagingSession session : sessions.values().stream().toList()) {
                Player player = plugin.getServer().getPlayer(session.playerId());
                if (player == null) {
                    clearSession(session.playerId(), "offline");
                } else {
                    tick(player, session, now);
                }
            }
            if (sessions.isEmpty() && sessionTask != null) {
                sessionTask.cancel();
                sessionTask = null;
            }
        }, 1L, 2L);
    }

    private void tick(Player player, ForagingSession session, long now) {
        Block block = session.location().getBlock();
        if (!player.isOnline() || player.isDead()) { clearSession(session.playerId(), "unavailable"); return; }
        if (!player.getWorld().equals(session.location().getWorld())) { clearSession(session.playerId(), "world"); return; }
        if (player.getLocation().distanceSquared(session.location().clone().add(0.5, 0.5, 0.5)) > 36) {
            clearSession(session.playerId(), "too far"); return;
        }
        if (!block.getBlockData().matches(session.originalData())) { clearSession(session.playerId(), "log changed"); return; }
        if (player.getInventory().getItemInMainHand().getType() != session.toolMaterial()) {
            clearSession(session.playerId(), "tool changed"); return;
        }
        Match match = match(session.location(), block.getType(), player, false);
        if (match == null || !match.resource().id().equals(session.resourceId())) {
            clearSession(session.playerId(), "resource invalid"); return;
        }
        Block target = player.getTargetBlockExact(6);
        if (target != null && session.key().equals(BlockKey.of(target))) {
            session.markTargeted();
        } else if (now - session.lastTargetMillis() > 450) {
            clearSession(session.playerId(), "target lost"); return;
        }
        double progress = session.progress(now);
        sendCrack(player, session, progress, false);
        if (progress >= 1.0) {
            debugSession("complete player=" + player.getName()
                    + " resource=" + session.resourceId()
                    + " elapsed=" + String.format(Locale.ROOT, "%.1f", session.elapsedSeconds(now)));
            completeForagingBlock(player, session);
        }
    }

    private void completeForagingBlock(Player player, ForagingSession session) {
        Optional<ForagingResource> resourceOpt = store.resource(session.resourceId());
        if (resourceOpt.isEmpty()) { clearSession(session.playerId(), "missing resource"); return; }
        ForagingResource resource = resourceOpt.get();
        try {
            ensureTreeRespawnScheduled(session, resource);
            Block block = session.location().getBlock();
            Material removed = block.getType();
            boolean removedLog = removed == session.originalData().getMaterial();
            if (removedLog) block.setType(Material.AIR, false);
            int drops = giveDrops(player, resource);
            double xp = resource.foragingXp();
            if (xp > 0) stats.getForaging(player).addXP(xp);
            if (resource.playerXp() > 0) stats.getLevel(player).addXP(resource.playerXp());
            stats.saveStats(player.getUniqueId());
            if (questIntegration != null) {
                questIntegration.resourceForaged(player, resource.id(), session.originalData().getMaterial());
            }
            debugComplete("block player=" + player.getName()
                    + " resource=" + resource.id()
                    + " removed=" + (removedLog ? removed : "NONE")
                    + " drops=" + (drops > 0));
        } finally {
            clearSession(session.playerId(), "complete");
        }
    }

    private void ensureTreeRespawnScheduled(ForagingSession session, ForagingResource resource) {
        TreeInstance existing = activeTreeInstances.get(session.treeKey());
        if (existing != null) {
            debugTreeInstance("existing key=" + session.treeKey() + " noDuplicateRespawn=true");
            return;
        }
        BukkitTask task = plugin.getServer().getScheduler().runTaskLater(plugin, () -> {
            for (SnapshotBlock block : session.snapshot().logs()) {
                block.location().getBlock().setBlockData(block.data(), false);
            }
            if (resource.includeLeavesInRespawn()) {
                for (SnapshotBlock block : session.snapshot().leaves()) {
                    block.location().getBlock().setBlockData(block.data(), false);
                }
            }
            activeTreeInstances.remove(session.treeKey());
            debugRespawn("restoreTree key=" + session.treeKey()
                    + " logs=" + session.snapshot().logs().size()
                    + " leaves=" + (resource.includeLeavesInRespawn() ? session.snapshot().leaves().size() : 0));
        }, resource.respawnSeconds() * 20L);
        activeTreeInstances.put(session.treeKey(), new TreeInstance(session.treeKey(), session.snapshot(), task));
        debugTreeInstance("created key=" + session.treeKey()
                + " logs=" + session.snapshot().logs().size()
                + " leaves=" + session.snapshot().leaves().size()
                + " respawn=" + resource.respawnSeconds());
    }

    private int giveDrops(Player player, ForagingResource resource) {
        double fortune = foragingFortune(player);
        int total = 0;
        for (ForagingResource.Drop drop : resource.drops()) {
            if (ThreadLocalRandom.current().nextDouble(100) >= drop.chance()) continue;
            int base = ThreadLocalRandom.current().nextInt(drop.minAmount(), drop.maxAmount() + 1);
            int extra = (int) Math.floor(fortune / 100.0);
            if (ThreadLocalRandom.current().nextDouble(100) < (fortune % 100.0)) extra++;
            int amount = base + extra;
            ItemStack item = drop.type() == ForagingResource.Drop.Type.ITEM_TEMPLATE
                    ? templates.create(drop.templateId(), 1)
                    : new ItemStack(drop.material(), 1);
            if (item == null || item.getType().isAir()) continue;
            item.setAmount(Math.min(item.getMaxStackSize(), amount));
            player.getInventory().addItem(item).values().forEach(leftover ->
                    player.getWorld().dropItemNaturally(player.getLocation(), leftover));
            total += amount;
        }
        return total;
    }

    private TreeSnapshot detectTree(Block start, ForagingResource resource) {
        Map<BlockKey, SnapshotBlock> logs = new LinkedHashMap<>();
        Queue<Block> queue = new ArrayDeque<>();
        queue.add(start);
        while (!queue.isEmpty() && logs.size() < resource.maxLogs()) {
            Block block = queue.poll();
            if (!resource.logBlocks().contains(block.getType())) continue;
            if (distance(start, block) > resource.logSearchRadius()) continue;
            BlockKey key = BlockKey.of(block);
            if (logs.putIfAbsent(key, SnapshotBlock.of(block)) != null) continue;
            for (int dx = -1; dx <= 1; dx++) for (int dy = -1; dy <= 1; dy++) for (int dz = -1; dz <= 1; dz++) {
                if (Math.abs(dx) + Math.abs(dy) + Math.abs(dz) == 0) continue;
                queue.add(block.getRelative(dx, dy, dz));
            }
        }

        String reason = "ok";
        if (logs.isEmpty()) {
            return new TreeSnapshot(List.of(), List.of(), 0, 0, "no connected logs", System.currentTimeMillis());
        }

        Map<BlockKey, SnapshotBlock> leaves = new LinkedHashMap<>();
        Set<BlockKey> seedKeys = new HashSet<>();
        Set<BlockKey> visitedLeaves = new HashSet<>();
        Queue<Block> leafQueue = new ArrayDeque<>();
        for (SnapshotBlock log : logs.values()) {
            Block center = log.location().getBlock();
            int radius = resource.leafSeedRadius();
            for (int dx = -radius; dx <= radius; dx++) {
                for (int dy = -radius; dy <= radius; dy++) {
                    for (int dz = -radius; dz <= radius; dz++) {
                        Block block = center.getRelative(dx, dy, dz);
                        if (isAllowedLeaf(block, resource)) {
                            BlockKey key = BlockKey.of(block);
                            if (seedKeys.add(key)) {
                                leafQueue.add(block);
                                debugLeafSeed("log=" + formatBlock(center)
                                        + " foundLeaf=" + block.getType()
                                        + " distance=" + distance(center, block));
                            }
                        }
                    }
                }
            }
        }
        int rejectedLeaves = 0;
        while (!leafQueue.isEmpty() && leaves.size() < resource.maxLeaves()) {
            Block block = leafQueue.poll();
            BlockKey key = BlockKey.of(block);
            if (!visitedLeaves.add(key)) continue;
            if (leaves.containsKey(key)) continue;
            if (!isAllowedLeaf(block, resource)) {
                rejectedLeaves++;
                reason = "notAllowedLeaf";
                continue;
            }
            if (distance(start, block) > resource.maxLeafRadiusFromClickedLog()) {
                rejectedLeaves++;
                reason = "tooFarFromClickedLog";
                continue;
            }
            if (distanceFromAnyLog(block, logs.values()) > resource.maxDistanceFromAnyDetectedLog()) {
                rejectedLeaves++;
                reason = "tooFarFromLogs";
                continue;
            }
            leaves.put(key, SnapshotBlock.of(block));
            for (int dx = -1; dx <= 1; dx++) for (int dy = -1; dy <= 1; dy++) for (int dz = -1; dz <= 1; dz++) {
                if (Math.abs(dx) + Math.abs(dy) + Math.abs(dz) == 0) continue;
                Block next = block.getRelative(dx, dy, dz);
                BlockKey nextKey = BlockKey.of(next);
                if (!visitedLeaves.contains(nextKey) && !leaves.containsKey(nextKey)) leafQueue.add(next);
            }
        }
        if (!leafQueue.isEmpty()) {
            rejectedLeaves += leafQueue.size();
            reason = "tooManyLeaves";
        } else if (leaves.isEmpty()) {
            reason = "no valid leaves nearby";
        }
        debugLeafBfs("seeds=" + seedKeys.size()
                + " leaves=" + leaves.size()
                + " rejectedLeaves=" + rejectedLeaves
                + " reason=" + reason);
        return new TreeSnapshot(List.copyOf(logs.values()), List.copyOf(leaves.values()),
                seedKeys.size(), rejectedLeaves, reason, System.currentTimeMillis());
    }

    private String treeValidityReason(ForagingResource resource, TreeSnapshot snapshot) {
        if (snapshot.logs().isEmpty()) return "no connected logs";
        if (resource.requireLeavesNearby() && snapshot.leaves().isEmpty()) return "no valid leaves nearby";
        if (!resource.requireLeavesNearby() && snapshot.leaves().isEmpty()) return "logs-only tree allowed";
        return "ok";
    }

    private TreeInstance activeTreeFor(String zoneId, String resourceId, BlockKey clickedLog) {
        for (TreeInstance instance : activeTreeInstances.values()) {
            if (!instance.key().zoneId().equals(zoneId) || !instance.key().resourceId().equals(resourceId)) continue;
            if (containsLog(instance.snapshot(), clickedLog)) return instance;
        }
        return null;
    }

    private boolean containsLog(TreeSnapshot snapshot, BlockKey key) {
        for (SnapshotBlock log : snapshot.logs()) {
            if (BlockKey.of(log.location()).equals(key)) return true;
        }
        return false;
    }

    private BlockKey rootKey(TreeSnapshot snapshot, BlockKey fallback) {
        return snapshot.logs().stream()
                .map(block -> BlockKey.of(block.location()))
                .min(Comparator
                        .comparingInt(BlockKey::y)
                        .thenComparingInt(BlockKey::x)
                        .thenComparingInt(BlockKey::z))
                .orElse(fallback);
    }

    private int distance(Block a, Block b) {
        return Math.max(Math.max(Math.abs(a.getX() - b.getX()), Math.abs(a.getY() - b.getY())),
                Math.abs(a.getZ() - b.getZ()));
    }

    private int distanceFromAnyLog(Block block, Iterable<SnapshotBlock> logs) {
        int best = Integer.MAX_VALUE;
        for (SnapshotBlock log : logs) {
            best = Math.min(best, distance(block, log.location().getBlock()));
        }
        return best == Integer.MAX_VALUE ? best : best;
    }

    private boolean isAllowedLeaf(Block block, ForagingResource resource) {
        if (!resource.leafBlocks().contains(block.getType())) return false;
        return true;
    }

    private String formatBlock(Block block) {
        return block.getWorld().getName() + ":" + block.getX() + "," + block.getY() + "," + block.getZ();
    }

    private Match match(Location location, Material material, Player player, boolean messages) {
        List<ForagingZone> zones = store.zones().stream()
                .filter(zone -> zone.contains(location))
                .sorted(Comparator.comparingLong(ForagingZone::volume)).toList();
        for (ForagingZone zone : zones) {
            if (stats.getLevel(player).getLevel() < zone.requiredLevel()) continue;
            Optional<ForagingResource> resource = store.resources().stream()
                    .filter(ForagingResource::enabled)
                    .filter(candidate -> candidate.logBlocks().contains(material))
                    .filter(candidate -> !zone.allowOnlyListedResources() || zone.allowedResources().contains(candidate.id()))
                    .findFirst();
            if (resource.isPresent()) return new Match(resource.get(), zone);
        }
        if (messages) player.sendMessage("§cYou cannot forage this here.");
        return null;
    }

    private boolean checkRequirements(Player player, Match match, boolean messages) {
        ForagingResource resource = match.resource();
        if (stats.getForaging(player).getLevel() < resource.requiredForagingLevel()) {
            if (messages) player.sendMessage("§cForaging level " + resource.requiredForagingLevel() + " required.");
            return false;
        }
        if (foragingPower(player) < resource.requiredForagingPower()) {
            if (messages) player.sendMessage("§cForaging Power " + resource.requiredForagingPower() + " required.");
            return false;
        }
        if (!toolMatches(player.getInventory().getItemInMainHand(), resource.requiredToolTypes())) {
            if (messages) player.sendMessage("§cYou need an axe.");
            return false;
        }
        return true;
    }

    public LookTest inspect(Player player, Block block) {
        InspectMatch inspect = inspectMatch(block.getLocation(), block.getType(), player);
        Match match = inspect.match();
        TreeSnapshot snapshot = match == null
                ? new TreeSnapshot(List.of(), List.of(), 0, 0, inspect.reason(), System.currentTimeMillis())
                : detectTree(block, match.resource());
        boolean tool = match != null && toolMatches(player.getInventory().getItemInMainHand(), match.resource().requiredToolTypes());
        String reason = inspect.reason();
        if (match != null) {
            reason = treeValidityReason(match.resource(), snapshot);
            boolean treeValid = reason.equals("ok") || reason.equals("logs-only tree allowed");
            if (treeValid && !tool) reason = "invalid tool";
            else if (treeValid && foragingPower(player) < match.resource().requiredForagingPower()) reason = "not enough ForagingPower";
        }
        return new LookTest(block.getType(), match == null ? null : match.resource().id(),
                match == null ? null : match.zone().id(),
                match != null && match.resource().requireLeavesNearby(),
                reason.equals("ok") || reason.equals("logs-only tree allowed"),
                snapshot.logs().size(), snapshot.leaves().size(), snapshot.seedLeaves(), reason,
                match == null ? 0 : match.resource().requiredForagingPower(), foragingPower(player),
                tool);
    }

    private InspectMatch inspectMatch(Location location, Material material, Player player) {
        if (!isConfiguredLog(material)) return new InspectMatch(null, "no resource");
        List<ForagingZone> zones = store.zones().stream()
                .filter(zone -> zone.contains(location))
                .sorted(Comparator.comparingLong(ForagingZone::volume)).toList();
        if (zones.isEmpty()) return new InspectMatch(null, "no zone");
        for (ForagingZone zone : zones) {
            Optional<ForagingResource> resource = store.resources().stream()
                    .filter(ForagingResource::enabled)
                    .filter(candidate -> candidate.logBlocks().contains(material))
                    .findFirst();
            if (resource.isEmpty()) return new InspectMatch(null, "no resource");
            if (zone.allowOnlyListedResources() && !zone.allowedResources().contains(resource.get().id())) {
                return new InspectMatch(null, "resource not allowed in zone");
            }
            return new InspectMatch(new Match(resource.get(), zone), "ok");
        }
        return new InspectMatch(null, "no zone");
    }

    private boolean isConfiguredLog(Material material) {
        return store.resources().stream().anyMatch(resource -> resource.enabled() && resource.logBlocks().contains(material));
    }

    private boolean canBypass(Player player) {
        if (player.getGameMode() == GameMode.CREATIVE) return true;
        if (player.isOp() && store.yaml().getBoolean("worldProtection.allowOpBypass", false)) return true;
        String permission = store.yaml().getString("worldProtection.bypassPermission", "statsplugin.bypass.worldbreak");
        return permission != null && !permission.isBlank()
                && player.isPermissionSet(permission)
                && player.hasPermission(permission);
    }

    private boolean toolMatches(ItemStack tool, Set<String> requirements) {
        if (requirements.isEmpty() || requirements.contains("ANY")) return true;
        if (tool == null || tool.getType().isAir()) return false;
        String material = tool.getType().name();
        for (String requirement : requirements) {
            String normalized = requirement.toUpperCase(Locale.ROOT);
            if (normalized.equals("AXE") && material.endsWith("_AXE")) return true;
            if (material.equals(normalized)) return true;
        }
        return false;
    }

    private double actualSeconds(Player player, ForagingResource resource) {
        double base = store.yaml().getDouble("foraging.stats.baseForagingSpeed", 1.0);
        double speed = stats.getForaging(player).finalForagingSpeed(base);
        double min = store.yaml().getDouble("foraging.formulas.minForagingSeconds", 0.25);
        return Math.max(min, resource.seconds() / Math.max(0.1, speed));
    }

    public double foragingPower(Player player) {
        return stats.getForaging(player).finalForagingPower(store.yaml().getDouble("foraging.stats.baseForagingPower", 1.0));
    }
    public double foragingSpeed(Player player) {
        return stats.getForaging(player).finalForagingSpeed(store.yaml().getDouble("foraging.stats.baseForagingSpeed", 1.0));
    }
    public double foragingFortune(Player player) {
        return stats.getForaging(player).finalForagingFortune(store.yaml().getDouble("foraging.stats.baseForagingFortune", 0.0));
    }

    private void updateZoneEffects(Player player) {
        ForagingZone zone = activeEffectsZone(player);
        if (zone != null) {
            gatheringEffects.addSource(player, GatheringEffectSource.FORAGING_ZONE);
        } else {
            gatheringEffects.removeSource(player, GatheringEffectSource.FORAGING_ZONE);
        }
    }

    private ForagingZone activeEffectsZone(Player player) {
        if (!zoneEffectsEnabled()) return null;
        if (!store.yaml().getBoolean("foraging.enabled", true)) return null;
        if (canBypass(player)) return null;
        if (player.getGameMode() != GameMode.SURVIVAL && player.getGameMode() != GameMode.ADVENTURE) return null;
        return store.zones().stream()
                .filter(ForagingZone::enabled)
                .filter(zone -> zone.contains(player.getLocation()))
                .min(Comparator.comparingLong(ForagingZone::volume))
                .orElse(null);
    }

    private void restoreZoneEffects(Player player) {
        gatheringEffects.removeSource(player, GatheringEffectSource.FORAGING_ZONE);
    }

    private boolean zoneEffectsEnabled() {
        return store.yaml().getBoolean("foraging.zoneEffects.enabled", true);
    }

    private void sendCrack(Player player, ForagingSession session, double progress, boolean force) {
        if (!store.yaml().getBoolean("foraging.feedback.blockCracks", true)) return;
        int stage = Math.max(0, Math.min(9, (int) Math.floor(progress * 10.0)));
        if (!force && stage == session.lastCrackStage()) return;
        session.setLastCrackStage(stage);
        sendCrackStage(player, session, stage);
        debugSession("progress player=" + player.getName()
                + " resource=" + session.resourceId()
                + " progress=" + String.format(Locale.ROOT, "%.2f", Math.min(1.0, Math.max(0.0, progress)))
                + " stage=" + stage);
        debugCrack("player=" + player.getName()
                + " resource=" + session.resourceId()
                + " progress=" + String.format(Locale.ROOT, "%.2f", Math.min(1.0, Math.max(0.0, progress)))
                + " stage=" + stage);
    }

    private void clearCrack(Player player, ForagingSession session) {
        sendCrackStage(player, session, -1);
    }

    private void sendCrackStage(Player player, ForagingSession session, int stage) {
        try {
            var packet = ProtocolLibrary.getProtocolManager().createPacket(PacketType.Play.Server.BLOCK_BREAK_ANIMATION);
            packet.getIntegers().write(0, session.crackAnimationId());
            packet.getBlockPositionModifier().write(0, new BlockPosition(session.location().getBlockX(),
                    session.location().getBlockY(), session.location().getBlockZ()));
            packet.getIntegers().write(1, stage);
            ProtocolLibrary.getProtocolManager().sendServerPacket(player, packet);
        } catch (Throwable ignored) {
        }
    }

    private void clearSession(UUID playerId, String reason) {
        ForagingSession removed = sessions.remove(playerId);
        if (removed == null) return;
        Player player = plugin.getServer().getPlayer(playerId);
        if (player != null) clearCrack(player, removed);
        debugSession("clear player=" + playerId + " reason=" + reason);
    }

    private void debugSession(String message) {
        if (plugin.getConfig().getBoolean("debug.foragingSessions", false)) {
            plugin.getLogger().info("[ForagingSession] " + message);
        }
    }
    private void debugFinalize(String message) {
        if (plugin.getConfig().getBoolean("debug.foragingFinalize", false)) {
            plugin.getLogger().info("[ForagingFinalize] " + message);
        }
    }
    private void debugBreak(String message) {
        if (plugin.getConfig().getBoolean("debug.foragingSessions", false)) {
            plugin.getLogger().info("[ForagingBreak] " + message);
        }
    }
    private void debugPacket(String message) {
        if (plugin.getConfig().getBoolean("debug.foragingPackets", false)) {
            plugin.getLogger().info("[ForagingPacket] " + message);
        }
    }
    private void debugPacketSync(String message) {
        if (plugin.getConfig().getBoolean("debug.foragingPackets", false)) {
            plugin.getLogger().info("[ForagingPacketSync] " + message);
        }
    }
    private void debugDamage(String message) {
        if (plugin.getConfig().getBoolean("debug.foragingPackets", false)
                || plugin.getConfig().getBoolean("debug.foragingSessions", false)) {
            plugin.getLogger().info("[ForagingDamage] " + message);
        }
    }
    private void debugTree(String message) {
        if (plugin.getConfig().getBoolean("debug.foragingTreeDetection", false)) {
            plugin.getLogger().info("[ForagingTree] " + message);
        }
    }
    private void debugLeafSeed(String message) {
        if (plugin.getConfig().getBoolean("debug.foragingTreeDetection", false)) {
            plugin.getLogger().info("[ForagingLeafSeed] " + message);
        }
    }
    private void debugLeafBfs(String message) {
        if (plugin.getConfig().getBoolean("debug.foragingTreeDetection", false)) {
            plugin.getLogger().info("[ForagingLeafBfs] " + message);
        }
    }
    private void debugTreeInstance(String message) {
        if (plugin.getConfig().getBoolean("debug.foragingFinalize", false)) {
            plugin.getLogger().info("[ForagingTreeInstance] " + message);
        }
    }
    private void debugInteract(String message) {
        if (plugin.getConfig().getBoolean("debug.foragingSessions", false)) {
            plugin.getLogger().info("[ForagingInteract] " + message);
        }
    }
    private void debugCrack(String message) {
        if (plugin.getConfig().getBoolean("debug.foragingCracks", false)) {
            plugin.getLogger().info("[ForagingCrack] " + message);
        }
    }
    private void debugComplete(String message) {
        if (plugin.getConfig().getBoolean("debug.foragingFinalize", false)) {
            plugin.getLogger().info("[ForagingComplete] " + message);
        }
    }
    private void debugRespawn(String message) {
        if (plugin.getConfig().getBoolean("debug.foragingFinalize", false)) {
            plugin.getLogger().info("[ForagingRespawn] " + message);
        }
    }

    public record LookTest(Material material, String resourceId, String zoneId,
                           boolean requireLeavesNearby, boolean allowed,
                           int logs, int leaves, int seedLeaves, String reason,
                           double requiredPower, double playerPower, boolean toolValid) {}
    private record Match(ForagingResource resource, ForagingZone zone) {}
    private record InspectMatch(Match match, String reason) {}
    private record TreeSnapshot(List<SnapshotBlock> logs, List<SnapshotBlock> leaves,
                                int seedLeaves, int rejectedLeaves, String rejectionReason, long createdAt) {}
    private record SnapshotBlock(Location location, BlockData data) {
        static SnapshotBlock of(Block block) { return new SnapshotBlock(block.getLocation(), block.getBlockData()); }
    }
    private record TreeKey(String zoneId, String resourceId, BlockKey root) {}
    private record TreeInstance(TreeKey key, TreeSnapshot snapshot, BukkitTask respawnTask) {}
    private record BlockKey(UUID worldId, int x, int y, int z) {
        static BlockKey of(Block block) { return of(block.getLocation()); }
        static BlockKey of(Location location) {
            return new BlockKey(location.getWorld().getUID(), location.getBlockX(), location.getBlockY(), location.getBlockZ());
        }
    }

    private static final class ForagingSession {
        private final UUID playerId;
        private final BlockKey key;
        private final Location location;
        private final BlockData originalData;
        private final String resourceId;
        private final String zoneId;
        private final long startedMillis;
        private long lastTargetMillis;
        private final double requiredSeconds;
        private final Material toolMaterial;
        private final TreeSnapshot snapshot;
        private final TreeKey treeKey;
        private final int crackAnimationId;
        private int lastCrackStage = -2;

        private ForagingSession(UUID playerId, BlockKey key, Location location, BlockData originalData,
                                String resourceId, String zoneId, long startedMillis, long lastTargetMillis,
                                double requiredSeconds, Material toolMaterial, TreeSnapshot snapshot,
                                TreeKey treeKey, int crackAnimationId) {
            this.playerId = playerId;
            this.key = key;
            this.location = location;
            this.originalData = originalData;
            this.resourceId = resourceId;
            this.zoneId = zoneId;
            this.startedMillis = startedMillis;
            this.lastTargetMillis = lastTargetMillis;
            this.requiredSeconds = requiredSeconds;
            this.toolMaterial = toolMaterial;
            this.snapshot = snapshot;
            this.treeKey = treeKey;
            this.crackAnimationId = crackAnimationId;
        }

        private UUID playerId() { return playerId; }
        private BlockKey key() { return key; }
        private Location location() { return location; }
        private BlockData originalData() { return originalData; }
        private String resourceId() { return resourceId; }
        private String zoneId() { return zoneId; }
        private long lastTargetMillis() { return lastTargetMillis; }
        private double requiredSeconds() { return requiredSeconds; }
        private Material toolMaterial() { return toolMaterial; }
        private TreeSnapshot snapshot() { return snapshot; }
        private TreeKey treeKey() { return treeKey; }
        private int crackAnimationId() { return crackAnimationId; }
        private int lastCrackStage() { return lastCrackStage; }
        private void setLastCrackStage(int stage) { lastCrackStage = stage; }
        private void markTargeted() { lastTargetMillis = System.currentTimeMillis(); }
        private double progress() { return progress(System.currentTimeMillis()); }
        private double progress(long now) { return Math.min(1.0, (now - startedMillis) / 1000.0 / Math.max(0.01, requiredSeconds)); }
        private double elapsedSeconds(long now) { return Math.max(0.0, (now - startedMillis) / 1000.0); }
    }
}
