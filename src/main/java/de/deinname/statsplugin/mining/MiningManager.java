package de.deinname.statsplugin.mining;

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
import de.deinname.statsplugin.items.ItemStatKeys;
import de.deinname.statsplugin.npcshop.ConfigTemplateItemProvider;
import de.deinname.statsplugin.quests.QuestManager;
import de.deinname.statsplugin.quests.integration.QuestIntegrationService;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Particle;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.attribute.AttributeModifier;
import org.bukkit.block.Block;
import org.bukkit.block.data.BlockData;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockDamageAbortEvent;
import org.bukkit.event.block.BlockDamageEvent;
import org.bukkit.event.block.BlockRedstoneEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerChangedWorldEvent;
import org.bukkit.event.player.PlayerGameModeChangeEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerItemHeldEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.event.block.Action;

import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.ThreadLocalRandom;

public final class MiningManager implements Listener {
    private static final String DEFAULT_TIME_FORMULA =
            "max(minMiningSeconds, miningSeconds / max(0.1, miningSpeed) * zoneBreakTimeMultiplier)";
    private static final AtomicInteger NEXT_CRACK_ID = new AtomicInteger(20_000);

    private final JavaPlugin plugin;
    private final StatsManager stats;
    private final QuestManager quests;
    private final MiningStore store;
    private final ConfigTemplateItemProvider templates;
    private final GatheringZoneEffectManager gatheringEffects;
    private final NamespacedKey miningAttackSpeedKey;
    private final MiningFormulaEvaluator formulas = new MiningFormulaEvaluator();
    private final Map<BlockKey, Cooldown> cooldowns = new HashMap<>();
    private final Map<UUID, MiningSession> sessions = new HashMap<>();
    private final Set<UUID> miningAttackSpeedApplied = new HashSet<>();
    private final Map<UUID, Long> protectionMessageCooldowns = new HashMap<>();
    private final Set<BlockKey> processingMiningBlocks = new HashSet<>();
    private BukkitTask sessionTask;
    private BukkitTask zoneFatigueTask;
    private PacketAdapter packetListener;
    private QuestIntegrationService questIntegration;

    public MiningManager(JavaPlugin plugin, StatsManager stats, QuestManager quests,
                         MiningStore store, ItemStatKeys itemKeys, GatheringZoneEffectManager gatheringEffects) {
        this.plugin = plugin;
        this.stats = stats;
        this.quests = quests;
        this.store = store;
        this.templates = new ConfigTemplateItemProvider(plugin);
        this.gatheringEffects = gatheringEffects;
        this.miningAttackSpeedKey = new NamespacedKey(plugin, "mining_visual_attack_speed");
        registerPacketController();
        ensureZoneFatigueTask();
    }

    public void setQuestIntegration(QuestIntegrationService questIntegration) {
        this.questIntegration = questIntegration;
    }

    public void reload() {
        for (UUID playerId : sessions.keySet().stream().toList()) {
            clearSession(playerId, "reload");
        }
        store.load();
        if (zoneFatigueTask != null) {
            zoneFatigueTask.cancel();
            zoneFatigueTask = null;
        }
        if (zoneFatigueEnabled()) {
            ensureZoneFatigueTask();
        } else {
            for (Player player : plugin.getServer().getOnlinePlayers()) {
                restoreZoneEffects(player);
            }
        }
    }

    public void shutdown() {
        for (UUID playerId : sessions.keySet().stream().toList()) {
            clearSession(playerId, "shutdown");
        }
        if (sessionTask != null) {
            sessionTask.cancel();
            sessionTask = null;
        }
        if (zoneFatigueTask != null) {
            zoneFatigueTask.cancel();
            zoneFatigueTask = null;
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

    public MiningStore store() {
        return store;
    }

    private void ensureZoneFatigueTask() {
        if (zoneFatigueTask != null || !zoneFatigueEnabled()) return;
        long period = Math.max(5L, store.yaml().getLong("mining.zoneFatigue.refreshTicks", 20L));
        zoneFatigueTask = plugin.getServer().getScheduler().runTaskTimer(plugin, () -> {
            for (Player player : plugin.getServer().getOnlinePlayers()) {
                updateZoneFatigue(player);
            }
        }, 1L, period);
    }

    private void registerPacketController() {
        boolean detected = plugin.getServer().getPluginManager().getPlugin("ProtocolLib") != null;
        plugin.getLogger().info("[Mining] ProtocolLib detected: " + detected);
        if (!detected) {
            plugin.getLogger().info("[Mining] BLOCK_DIG listener registered: false");
            return;
        }
        try {
            packetListener = new PacketAdapter(plugin, ListenerPriority.HIGHEST,
                    PacketType.Play.Client.BLOCK_DIG) {
                @Override
                public void onPacketReceiving(PacketEvent event) {
                    handleDigPacket(event);
                }
            };
            ProtocolLibrary.getProtocolManager().addPacketListener(packetListener);
            plugin.getLogger().info("[Mining] BLOCK_DIG listener registered: true");
        } catch (Throwable t) {
            packetListener = null;
            plugin.getLogger().warning("[Mining] BLOCK_DIG listener registered: false (" + t.getMessage() + ")");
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
        } catch (Throwable t) {
            debugPacket("read failed player=" + player.getName() + " error=" + t.getMessage());
            return;
        }
        if (action == null || position == null) return;
        UUID playerId = player.getUniqueId();
        int x = position.getX();
        int y = position.getY();
        int z = position.getZ();
        debugPacket("received async=" + !Bukkit.isPrimaryThread()
                + " action=" + action
                + " pos=" + x + "," + y + "," + z);
        Bukkit.getScheduler().runTask(plugin, () -> {
            Player syncPlayer = Bukkit.getPlayer(playerId);
            if (syncPlayer == null || !syncPlayer.isOnline()) return;
            handleDigPacketSync(syncPlayer, action, x, y, z);
        });
        debugPacket("scheduled sync handler");
    }

    private void handleDigPacketSync(Player player, EnumWrappers.PlayerDigType action, int x, int y, int z) {
        if (!enabled() || canBypassWorldBreak(player)) return;
        debugPacket("sync handling action=" + action + " player=" + player.getName()
                + " pos=" + x + "," + y + "," + z);
        Location location = new Location(player.getWorld(), x, y, z);
        Block block = location.getBlock();
        Material material = block.getType();
        BlockData data = block.getBlockData();
        BlockKey key = BlockKey.of(location);
        MiningSession session = sessions.get(player.getUniqueId());
        boolean sameSessionBlock = session != null && session.key().equals(key);
        boolean configured = isConfiguredBlock(material, data) || sameSessionBlock;

        switch (action) {
            case START_DESTROY_BLOCK -> handleStartPacket(player, block, material, data, configured);
            case STOP_DESTROY_BLOCK -> handleStopPacket(player, block, material, data, configured, sameSessionBlock);
            case ABORT_DESTROY_BLOCK -> handleAbortPacket(player, key, material, sameSessionBlock);
            default -> {
            }
        }
    }

    private void handleStartPacket(Player player, Block block, Material material,
                                   BlockData data, boolean configured) {
        if (!configured) return;

        Match match = match(block.getLocation(), material, data, player, true);
        if (match == null || !checkRequirements(player, match, true)) {
            clearSession(player.getUniqueId(), "invalid packet start");
            debugPacket("action=START player=" + player.getName()
                    + " material=" + material + " resource=NONE session=none valid=false cancel=true");
            return;
        }

        MiningSession existing = sessions.get(player.getUniqueId());
        boolean same = existing != null && existing.matches(BlockKey.of(block), match.resource().id());
        MiningSession session = startOrContinueMining(player, block, match);
        session.markActiveMining();
        applyMiningFatigue(player);
        debugPacket("action=START player=" + player.getName()
                + " material=" + material
                + " resource=" + match.resource().id()
                + " sameSession=" + same
                + " required=" + trim(session.requiredSeconds())
                + " elapsed=" + trim(session.elapsedSeconds())
                + " reset=" + (!same)
                + " cancel=true");
    }

    private void handleStopPacket(Player player, Block block, Material material, BlockData data,
                                  boolean configured, boolean sameSessionBlock) {
        MiningSession session = sessions.get(player.getUniqueId());
        if (!configured && !sameSessionBlock) return;

        if (session == null || !sameSessionBlock) {
            Match match = match(block.getLocation(), material, data, player, true);
            if (match != null && checkRequirements(player, match, true)) {
                session = startOrContinueMining(player, block, match);
                applyMiningFatigue(player);
            } else {
                sendBlockRefresh(player, block.getLocation(), data);
                debugPacket("action=STOP player=" + player.getName()
                        + " material=" + material
                        + " elapsed=0 required=0 early=true cancel=true keepSession=false reset=false complete=false");
                return;
            }
        }

        session.markStopReceived();
        applyMiningFatigue(player);
        double elapsed = session.elapsedSeconds();
        double required = session.requiredSeconds();
        boolean complete = elapsed >= required;
        if (complete) {
            debugPacket("action=STOP player=" + player.getName()
                    + " material=" + session.originalMaterial()
                    + " elapsed=" + trim(elapsed)
                    + " required=" + trim(required)
                    + " early=false cancel=true keepSession=true reset=false complete=true");
            completeMining(player, session);
            return;
        }

        sendBlockRefresh(player, session.location(), session.originalData());
        resyncBlockNextTick(player, session.location(), session.originalData());
        sendCrackStage(player, session, session.progress());
        debugPacket("STOP player=" + player.getName()
                + " material=" + session.originalMaterial()
                + " elapsed=" + trim(elapsed)
                + " required=" + trim(required)
                + " early=true cancel=true keepSession=true reset=false complete=false resync=true");
    }

    private void handleAbortPacket(Player player, BlockKey key,
                                   Material material, boolean sameSessionBlock) {
        if (!sameSessionBlock) return;
        clearSession(player.getUniqueId(), "packet abort");
        debugPacket("action=ABORT player=" + player.getName()
                + " material=" + material
                + " cancel=true sessionCancelled=true complete=false");
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = false)
    public void onDamage(BlockDamageEvent event) {
        Player player = event.getPlayer();
        if (canBypassWorldBreak(player)) {
            debugProtection("BlockDamage player=" + player.getName()
                    + " gamemode=" + player.getGameMode()
                    + " op=" + player.isOp()
                    + " bypass=true material=" + event.getBlock().getType()
                    + " cancelled=false");
            return;
        }
        Block block = event.getBlock();
        Material material = block.getType();
        if (!enabled() || !isConfiguredBlock(material, block.getBlockData())) {
            protectBlockDamage(event);
            debugEvent("BlockDamage protected player=" + player.getName() + " material=" + material);
            return;
        }

        Match match = match(block.getLocation(), material, block.getBlockData(), player, true);
        if (match == null || !checkRequirements(player, match, true)) {
            event.setCancelled(true);
            clearSession(player.getUniqueId(), "requirements failed");
            debugEvent("BlockDamage invalid player=" + player.getName() + " material=" + material);
            return;
        }

        event.setCancelled(true);
        event.setInstaBreak(false);
        MiningSession session = startOrContinueMining(player, block, match);
        session.markActiveMining();
        applyMiningFatigue(player);
        debugEvent("BlockDamage session player=" + player.getName()
                + " material=" + material
                + " resource=" + match.resource().id()
                + " zone=" + zoneId(match));
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = false)
    public void onBreak(BlockBreakEvent event) {
        Player player = event.getPlayer();
        if (canBypassWorldBreak(player)) {
            debugProtection("BlockBreak player=" + player.getName()
                    + " gamemode=" + player.getGameMode()
                    + " op=" + player.isOp()
                    + " bypass=true material=" + event.getBlock().getType()
                    + " cancelled=false");
            return;
        }

        Block block = event.getBlock();
        Location location = block.getLocation();
        Material material = block.getType();
        BlockData originalData = block.getBlockData();
        MiningSession existingSession = sessions.get(player.getUniqueId());
        boolean sessionForBlock = existingSession != null && existingSession.key().equals(BlockKey.of(location));
        Material lookupMaterial = sessionForBlock ? existingSession.originalMaterial() : material;
        BlockData lookupData = sessionForBlock ? existingSession.originalData() : originalData;
        if (!enabled() || (!isConfiguredBlock(material, originalData) && !sessionForBlock)) {
            if (protectNonMiningBlocks()) {
                event.setCancelled(true);
                event.setDropItems(false);
                event.setExpToDrop(0);
                sendProtectionMessage(player);
                debugProtection("BlockBreak player=" + player.getName()
                        + " gamemode=" + player.getGameMode()
                        + " op=" + player.isOp()
                        + " bypass=false material=" + material
                        + " match=NONE cancelled=true");
                debugEvent("BlockBreak protected player=" + player.getName() + " material=" + material);
            }
            clearSession(player.getUniqueId(), "non-resource break");
            return;
        }

        event.setCancelled(true);
        event.setDropItems(false);
        event.setExpToDrop(0);
        Match match = match(location, lookupMaterial, lookupData, player, true);
        debugMatch("BlockBreak player=" + player.getName()
                + " material=" + material
                + " match=" + resourceId(match)
                + " zone=" + zoneId(match)
                + " cancelledVanilla=true");
        MiningSession session = existingSession;

        if (match == null || !checkRequirements(player, match, true)) {
            event.setCancelled(true);
            hardRestoreNextTick(location, lookupMaterial, lookupData);
            clearSession(player.getUniqueId(), "requirements failed");
            debugEvent("BlockBreak invalid player=" + player.getName() + " material=" + material);
            debugTiming("action=BREAK material=" + material
                    + " resource=none required=0 elapsed=0 early=true cancel=true finalize=false");
            return;
        }

        if (session == null || !session.matches(BlockKey.of(block), match.resource().id())) {
            event.setCancelled(true);
            hardRestoreNextTick(location, lookupMaterial, lookupData);
            startOrContinueMining(player, block, match);
            debugEvent("BlockBreak started session player=" + player.getName()
                    + " material=" + material + " resource=" + match.resource().id());
            debugTiming("action=BREAK material=" + material
                    + " resource=" + match.resource().id()
                    + " required=" + trim(actualMiningSeconds(player, match))
                    + " elapsed=0 early=true cancel=true finalize=false");
            return;
        }

        double elapsed = session.elapsedSeconds();
        double required = session.requiredSeconds();
        if (elapsed + 0.15 < required) {
            session.markTargeted();
            hardRestoreNextTick(location, lookupMaterial, lookupData);
            sendBlockRefresh(player, location, lookupData);
            resyncBlockNextTick(player, location, lookupData);
            debugWarning("Unexpected BlockBreakEvent for mining resource before completion; cancelled and resynced. "
                    + "player=" + player.getName()
                    + " material=" + material
                    + " resource=" + match.resource().id()
                    + " elapsed=" + trim(elapsed)
                    + " required=" + trim(required));
            debugTiming("action=BREAK material=" + material
                    + " resource=" + match.resource().id()
                    + " required=" + trim(required)
                    + " elapsed=" + trim(elapsed)
                    + " early=true cancel=true keepSession=true reset=false complete=false");
            return;
        }

        sendBlockRefresh(player, location, lookupData);
        resyncBlockNextTick(player, location, lookupData);
        debugWarning("BlockBreakEvent for mining resource at/after completion was cancelled; "
                + "packet session tick remains authoritative. player=" + player.getName()
                + " material=" + material
                + " resource=" + match.resource().id()
                + " elapsed=" + trim(elapsed)
                + " required=" + trim(required));
        debugTiming("action=BREAK material=" + material
                + " resource=" + match.resource().id()
                + " required=" + trim(required)
                + " elapsed=" + trim(elapsed)
                + " early=false cancel=true finalize=false authoritativeTick=true");
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = false)
    public void onInteract(PlayerInteractEvent event) {
        if (event.getAction() != Action.RIGHT_CLICK_BLOCK || event.getClickedBlock() == null) return;
        Player player = event.getPlayer();
        if (canBypassWorldBreak(player)) return;
        Block block = event.getClickedBlock();
        if (block.getType() != Material.NOTE_BLOCK) return;
        if (!isConfiguredBlock(block.getType(), block.getBlockData())) return;
        event.setCancelled(true);
        debugProtection("Interact protected player=" + player.getName()
                + " material=" + block.getType()
                + " blockData=" + block.getBlockData().getAsString());
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = false)
    public void onRedstone(BlockRedstoneEvent event) {
        Block block = event.getBlock();
        if (block.getType() == Material.NOTE_BLOCK
                && isConfiguredBlock(block.getType(), block.getBlockData())) {
            event.setNewCurrent(event.getOldCurrent());
        }
    }

    @EventHandler
    public void onAbort(BlockDamageAbortEvent event) {
        MiningSession session = sessions.get(event.getPlayer().getUniqueId());
        if (session != null && session.key().equals(BlockKey.of(event.getBlock()))) {
            clearSession(event.getPlayer().getUniqueId(), "damage aborted");
            debugCancel("reason=damage_aborted player=" + event.getPlayer().getName()
                    + " resource=" + session.resourceId());
        }
    }

    @EventHandler public void onHeld(PlayerItemHeldEvent event) {
        clearSession(event.getPlayer().getUniqueId(), "held item changed");
    }

    @EventHandler public void onQuit(PlayerQuitEvent event) {
        clearSession(event.getPlayer().getUniqueId(), "player quit");
        restoreZoneEffects(event.getPlayer());
    }

    @EventHandler public void onDeath(PlayerDeathEvent event) {
        clearSession(event.getEntity().getUniqueId(), "player died");
        restoreZoneEffects(event.getEntity());
    }

    @EventHandler public void onWorld(PlayerChangedWorldEvent event) {
        clearSession(event.getPlayer().getUniqueId(), "world changed");
        updateZoneFatigue(event.getPlayer());
    }

    @EventHandler public void onGameMode(PlayerGameModeChangeEvent event) {
        plugin.getServer().getScheduler().runTask(plugin, () -> updateZoneFatigue(event.getPlayer()));
    }

    private MiningSession startOrContinueMining(Player player, Block block, Match match) {
        BlockKey key = BlockKey.of(block);
        MiningSession existing = sessions.get(player.getUniqueId());
        if (existing != null && existing.matches(key, match.resource().id())) {
            existing.markTargeted();
            existing.markActiveMining();
            return existing;
        }
        if (existing != null) clearSession(player.getUniqueId(), "changed mining block");

        double requiredSeconds = actualMiningSeconds(player, match);
        MiningSession session = new MiningSession(
                player.getUniqueId(),
                key,
                block.getLocation(),
                block.getType(),
                block.getBlockData(),
                match.resource().id(),
                match.zone() == null ? null : match.zone().id(),
                System.currentTimeMillis(),
                System.currentTimeMillis(),
                System.currentTimeMillis(),
                System.currentTimeMillis(),
                requiredSeconds,
                player.getInventory().getItemInMainHand().getType(),
                NEXT_CRACK_ID.getAndIncrement());
        sessions.put(player.getUniqueId(), session);
        ensureSessionTask();

        if (store.yaml().getBoolean("mining.feedback.sounds", true)) {
            player.playSound(block.getLocation(), block.getBlockData().getSoundGroup().getHitSound(),
                    0.25f, 0.8f);
        }
        debugSession("start player=" + player.getName()
                + " resource=" + match.resource().id()
                + " requiredSeconds=" + trim(requiredSeconds));
        return session;
    }

    private void ensureSessionTask() {
        if (sessionTask != null) return;
        sessionTask = plugin.getServer().getScheduler().runTaskTimer(plugin, () -> {
            long now = System.currentTimeMillis();
            for (MiningSession session : sessions.values().stream().toList()) {
                Player player = plugin.getServer().getPlayer(session.playerId());
                if (player == null) {
                    clearSession(session.playerId(), "player offline");
                    continue;
                }
                tickSession(player, session, now);
            }
            if (sessions.isEmpty() && sessionTask != null) {
                sessionTask.cancel();
                sessionTask = null;
            }
        }, 1L, 2L);
    }

    private void tickSession(Player player, MiningSession session, long nowMillis) {
        Block block = session.location().getBlock();
        if (!player.isOnline() || player.isDead()) {
            clearSession(session.playerId(), "player unavailable");
            return;
        }
        if (!player.getWorld().equals(session.location().getWorld())) {
            clearSession(session.playerId(), "world changed");
            return;
        }
        if (player.getLocation().distanceSquared(session.location().clone().add(0.5, 0.5, 0.5))
                > maxMiningDistanceSquared()) {
            clearSession(session.playerId(), "too far from block");
            return;
        }
        if (block.getType() != session.originalMaterial()) {
            clearSession(session.playerId(), "block changed");
            return;
        }
        if (player.getInventory().getItemInMainHand().getType() != session.toolMaterial()) {
            clearSession(session.playerId(), "tool changed");
            return;
        }

        Match match = match(session.location(), session.originalMaterial(), session.originalData(), player, false);
        if (match == null || !match.resource().id().equals(session.resourceId())) {
            clearSession(session.playerId(), "resource no longer valid");
            return;
        }
        if (!checkRequirements(player, match, false)) {
            clearSession(session.playerId(), "requirements no longer met");
            return;
        }

        Block target = player.getTargetBlockExact(targetRange());
        if (target != null && session.key().equals(BlockKey.of(target))) {
            session.markTargeted();
        } else if (nowMillis - session.lastTargetMillis() > targetLostToleranceMillis()) {
            clearSession(session.playerId(), "target lost");
            return;
        }

        applyMiningFatigue(player);
        double progress = session.progress(nowMillis);
        sendCrackStage(player, session, progress);
        debugSession("progress player=" + player.getName()
                + " resource=" + session.resourceId()
                + " progress=" + trim(progress)
                + " stage=" + session.lastCrackStage());
        if (progress >= 1.0) {
            session.setReadyToComplete(true);
            debugTiming("action=TICK_COMPLETE player=" + player.getName()
                    + " resource=" + session.resourceId()
                    + " progress=1.0 activelyMining=true complete=true");
            debugSession("complete player=" + player.getName()
                    + " resource=" + session.resourceId()
                    + " elapsed=" + trim(session.elapsedSeconds(nowMillis)));
            completeMining(player, session);
        }
    }

    private void completeMining(Player player, MiningSession session) {
        Match match = match(session.location(), session.originalMaterial(), session.originalData(), player, false);
        if (match == null || !match.resource().id().equals(session.resourceId())) {
            clearSession(session.playerId(), "complete invalidated");
            return;
        }
        MiningResource resource = match.resource();
        BlockKey key = session.key();
        if (!processingMiningBlocks.add(key)) {
            debugFinalize("duplicate suppressed player=" + player.getName()
                    + " block=" + key + " resource=" + resource.id());
            clearSession(session.playerId(), "duplicate completion");
            return;
        }

        try {
            if (!session.markCompleted()) return;
            if (cooldowns.containsKey(key)) {
                debugFinalize("duplicate suppressed player=" + player.getName()
                        + " block=" + key
                        + " resource=" + resource.id()
                        + " reason=respawn already scheduled");
                return;
            }

            Block block = session.location().getBlock();
            if (block.getType() != session.originalMaterial()) {
                debugFinalize("skip complete player=" + player.getName()
                        + " block=" + key
                        + " resource=" + resource.id()
                        + " reason=block changed");
                return;
            }

            playBreakFeedback(block);
            var replacementData = store.replacementBlockData(resource.id());
            Material replacementMaterial = replacementData
                    .map(BlockData::getMaterial)
                    .orElse(resource.replacementBlock());
            replacementData.ifPresentOrElse(
                    blockData -> block.setBlockData(blockData, false),
                    () -> block.setType(resource.replacementBlock(), false));
            int seconds = Math.max(1, (int) Math.round(resource.respawnSeconds()
                    * (match.zone() == null ? 1 : match.zone().respawnMultiplier())));
            cooldowns.put(key, new Cooldown(session.originalData()));

            int droppedItems = giveDrops(player, resource);
            double miningXp = resource.miningXp()
                    * (match.zone() == null ? 1 : match.zone().miningXpMultiplier());
            if (miningXp > 0) stats.getMining(player).addXP(miningXp);
            if (resource.mainXp() > 0) stats.getLevel(player).addXP(resource.mainXp());
            stats.saveStats(player.getUniqueId());

            boolean questProgressTriggered = questIntegration != null;
            if (questIntegration != null) {
                questIntegration.resourceMined(player, resource.id(), session.originalMaterial());
            }

            plugin.getServer().getScheduler().runTaskLater(plugin, () -> {
                Cooldown cooldown = cooldowns.remove(key);
                if (cooldown == null) return;
                Block current = session.location().getBlock();
                if (current.getType() == replacementMaterial) {
                    current.setBlockData(cooldown.original(), false);
                }
            }, seconds * 20L);

            debugFinalize("completeMining called player=" + player.getName()
                    + " block=" + key
                    + " resource=" + resource.id()
                    + " replacement=" + resource.replacementBlock()
                    + " drops=" + droppedItems
                    + " respawnSeconds=" + seconds
                    + " questProgressTriggered=" + questProgressTriggered
                    + " sound=true particles=true");
        } finally {
            clearSession(session.playerId(), "mining completed");
            plugin.getServer().getScheduler().runTask(plugin,
                    () -> processingMiningBlocks.remove(key));
        }
    }

    private void clearSession(UUID playerId, String reason) {
        MiningSession removed = sessions.remove(playerId);
        if (removed == null) return;
        Player player = plugin.getServer().getPlayer(playerId);
        if (player != null) {
            clearCrackStage(player, removed);
            updateZoneFatigue(player);
        }
        debugSession("clear player=" + playerId + " reason=" + reason);
    }

    private void applyMiningFatigue(Player player) {
        applyZoneEffects(player, "session", null);
    }

    private void applyMiningFatigue(Player player, String reason, MiningZone zone) {
        applyZoneEffects(player, reason, zone);
    }

    private void applyZoneEffects(Player player, String reason, MiningZone zone) {
        gatheringEffects.addSource(player, GatheringEffectSource.MINING_ZONE);
        applyVisualAttackSpeed(player);
        debugEffect((reason.equals("zone") ? "applyZone" : "refresh")
                + " player=" + player.getName()
                + (zone == null ? "" : " zone=" + zone.id())
                + " attackSpeedBoost=" + visualAttackSpeedAmount()
                + " gatheringSource=MINING_ZONE");
    }

    private void applyVisualAttackSpeed(Player player) {
        if (!visualAttackSpeedEnabled()) return;
        AttributeInstance attribute = player.getAttribute(Attribute.ATTACK_SPEED);
        if (attribute == null) return;
        removeVisualAttackSpeed(player, false);
        double amount = visualAttackSpeedAmount();
        attribute.addModifier(new AttributeModifier(miningAttackSpeedKey, amount,
                AttributeModifier.Operation.ADD_NUMBER));
        miningAttackSpeedApplied.add(player.getUniqueId());
        debugEffect("applyVisualAttackSpeed player=" + player.getName()
                + " amount=" + amount);
    }

    private void restoreMiningFatigue(Player player) {
        restoreZoneEffects(player);
    }

    private void restoreZoneEffects(Player player) {
        removeVisualAttackSpeed(player, true);
        gatheringEffects.removeSource(player, GatheringEffectSource.MINING_ZONE);
        debugEffect("restore player=" + player.getName() + " gatheringSource=MINING_ZONE");
    }

    private void removeVisualAttackSpeed(Player player) {
        removeVisualAttackSpeed(player, true);
    }

    private void removeVisualAttackSpeed(Player player, boolean logRemoval) {
        AttributeInstance attribute = player.getAttribute(Attribute.ATTACK_SPEED);
        if (attribute == null) return;
        for (AttributeModifier modifier : attribute.getModifiers()) {
            if (miningAttackSpeedKey.equals(modifier.getKey())) {
                attribute.removeModifier(modifier);
            }
        }
        if (miningAttackSpeedApplied.remove(player.getUniqueId()) && logRemoval) {
            debugEffect("removeVisualAttackSpeed player=" + player.getName());
        }
    }

    private void updateZoneFatigue(Player player) {
        MiningZone zone = activeFatigueZone(player);
        if (zone != null) {
            applyZoneEffects(player, "zone", zone);
        } else {
            restoreZoneEffects(player);
        }
    }

    private MiningZone activeFatigueZone(Player player) {
        if (!zoneFatigueEnabled()) return null;
        if (!enabled()) return null;
        if (canBypassWorldBreak(player)) return null;
        if (player.getGameMode() != GameMode.SURVIVAL && player.getGameMode() != GameMode.ADVENTURE) return null;
        boolean requiresTool = store.yaml().getBoolean("mining.zoneFatigue.applyOnlyWithMiningTool", false)
                || store.yaml().getBoolean("mining.zoneEffects.visualAttackSpeed.applyOnlyWithMiningTool", false);
        if (requiresTool
                && !holdingAnyMiningTool(player)) {
            return null;
        }
        return store.zones().stream()
                .filter(MiningZone::enabled)
                .filter(zone -> zone.contains(player.getLocation()))
                .min(Comparator.comparingLong(MiningZone::volume))
                .orElse(null);
    }

    private boolean holdingAnyMiningTool(Player player) {
        ItemStack tool = player.getInventory().getItemInMainHand();
        return store.resources().stream()
                .filter(MiningResource::enabled)
                .anyMatch(resource -> toolMatches(tool, resource.requiredToolTypes()));
    }

    private boolean zoneFatigueEnabled() {
        return store.yaml().getBoolean("mining.zoneFatigue.enabled", true);
    }

    private boolean visualAttackSpeedEnabled() {
        return store.yaml().getBoolean("mining.zoneEffects.visualAttackSpeed.enabled", true);
    }

    private double visualAttackSpeedAmount() {
        return store.yaml().getDouble("mining.zoneEffects.visualAttackSpeed.amount", 20.0);
    }

    private void playBreakFeedback(Block block) {
        Location location = block.getLocation().toCenterLocation();
        BlockData blockData = block.getBlockData();
        try {
            block.getWorld().playSound(location, blockData.getSoundGroup().getBreakSound(),
                    1.0f, 1.0f);
        } catch (Throwable ignored) {
        }
        try {
            block.getWorld().spawnParticle(Particle.BLOCK, location,
                    32, 0.35, 0.35, 0.35, 0.0, blockData);
        } catch (Throwable ignored) {
        }
    }

    private void sendCrackStage(Player player, MiningSession session, double progress) {
        if (!store.yaml().getBoolean("mining.feedback.blockCracks", true)) return;
        int stage = Math.max(0, Math.min(9, (int) Math.floor(progress * 10.0)));
        if (stage == session.lastCrackStage()) return;
        session.setLastCrackStage(stage);
        sendCrackPacket(player, session, stage);
        debugCracks("player=" + player.getName()
                + " resource=" + session.resourceId()
                + " progress=" + trim(progress)
                + " stage=" + stage
                + " id=" + session.crackAnimationId());
    }

    private void clearCrackStage(Player player, MiningSession session) {
        sendCrackPacket(player, session, -1);
        session.setLastCrackStage(-2);
    }

    private void sendCrackPacket(Player player, MiningSession session, int stage) {
        try {
            var packet = ProtocolLibrary.getProtocolManager()
                    .createPacket(PacketType.Play.Server.BLOCK_BREAK_ANIMATION);
            packet.getIntegers().write(0, session.crackAnimationId());
            packet.getBlockPositionModifier().write(0,
                    new BlockPosition(session.location().getBlockX(),
                            session.location().getBlockY(),
                            session.location().getBlockZ()));
            packet.getIntegers().write(1, stage);
            ProtocolLibrary.getProtocolManager().sendServerPacket(player, packet);
        } catch (Throwable t) {
            debugCracks("send failed player=" + player.getName() + " error=" + t.getMessage());
        }
    }

    private void sendBlockRefresh(Player player, Location location, BlockData data) {
        try {
            player.sendBlockChange(location, data);
        } catch (Throwable ignored) {
        }
    }

    private void resyncBlockNextTick(Player player, Location location, BlockData data) {
        plugin.getServer().getScheduler().runTask(plugin, () -> {
            if (player.isOnline()) {
                sendBlockRefresh(player, location, data);
            }
        });
    }

    private void hardRestoreNextTick(Location location, Material material, BlockData originalData) {
        plugin.getServer().getScheduler().runTask(plugin, () -> {
            BlockKey key = BlockKey.of(location);
            if (processingMiningBlocks.contains(key) || cooldowns.containsKey(key)) return;
            Block current = location.getBlock();
            if (current.getType() != material) {
                current.setType(material, false);
            }
            if (originalData != null && !current.getBlockData().matches(originalData)) {
                current.setBlockData(originalData, false);
            }
        });
    }

    private Match match(Location location, Material blockType, BlockData blockData,
                        Player player, boolean messages) {
        List<MiningZone> zones = store.zones().stream()
                .filter(MiningZone::enabled)
                .filter(zone -> zone.contains(location))
                .sorted(Comparator.comparingLong(MiningZone::volume)).toList();
        for (MiningZone zone : zones) {
            if (!zoneRequirements(player, zone, messages)) continue;
            List<MiningResource> candidates = store.resources().stream()
                    .filter(MiningResource::enabled)
                    .filter(resource -> store.matchesBlock(resource, blockType, blockData))
                    .filter(resource -> !zone.allowOnlyListedResources()
                            || zone.allowedResources().contains(resource.id()))
                    .sorted(Comparator.comparing(resource ->
                            zone.allowedResources().contains(resource.id()) ? 0 : 1)).toList();
            if (!candidates.isEmpty()) return new Match(candidates.getFirst(), zone);
        }
        boolean requireZone = store.yaml().getBoolean("mining.requireZoneByDefault",
                store.zones().stream().anyMatch(MiningZone::requireZone));
        boolean allowOutside = store.yaml().getBoolean("mining.settings.allowOutsideZones", !requireZone);
        if (requireZone && !allowOutside) {
            if (messages && isConfiguredBlock(blockType)) player.sendMessage("§cYou cannot mine this here.");
            return null;
        }
        return store.resources().stream().filter(MiningResource::enabled)
                .filter(resource -> store.matchesBlock(resource, blockType, blockData))
                .findFirst().map(resource -> new Match(resource, null)).orElse(null);
    }

    private boolean zoneRequirements(Player player, MiningZone zone, boolean messages) {
        if (stats.getLevel(player).getLevel() < zone.requiredPlayerLevel()) {
            if (messages) player.sendMessage("§cPlayer level " + zone.requiredPlayerLevel() + " required.");
            return false;
        }
        if (stats.getMining(player).getLevel() < zone.requiredMiningLevel()) {
            if (messages) player.sendMessage("§cMining level " + zone.requiredMiningLevel() + " required.");
            return false;
        }
        if (zone.requiredQuest() == null || quests == null) return true;
        String state = zone.requiredQuestState() == null ? "COMPLETED" : zone.requiredQuestState();
        boolean met = switch (state.toUpperCase(Locale.ROOT)) {
            case "ACTIVE" -> quests.isActive(player.getUniqueId(), zone.requiredQuest());
            case "READY_TO_CLAIM" -> quests.isReadyToClaim(player.getUniqueId(), zone.requiredQuest());
            default -> quests.isCompleted(player.getUniqueId(), zone.requiredQuest());
        };
        if (!met && messages) player.sendMessage("§cRequired quest: " + zone.requiredQuest());
        return met;
    }

    private boolean checkRequirements(Player player, Match match, boolean messages) {
        MiningResource resource = match.resource();
        if (stats.getMining(player).getLevel() < resource.requiredMiningLevel()) {
            if (messages) player.sendMessage("§cMining level " + resource.requiredMiningLevel() + " required.");
            return false;
        }
        double power = breakingPower(player);
        if (power < resource.requiredBreakingPower()) {
            if (messages) player.sendMessage("§cBreaking Power " + trim(resource.requiredBreakingPower())
                    + " required. Your Breaking Power: " + trim(power) + ".");
            return false;
        }
        if (!toolMatches(player.getInventory().getItemInMainHand(), resource.requiredToolTypes())) {
            if (messages) player.sendMessage("§cYou need the correct mining tool.");
            return false;
        }
        return true;
    }

    public double breakingPower(Player player) {
        return stats.getMining(player).finalBreakingPower(
                store.yaml().getDouble("mining.stats.baseBreakingPower", 1.0));
    }

    public double miningSpeed(Player player) {
        return stats.getMining(player).finalMiningSpeed(
                store.yaml().getDouble("mining.stats.baseMiningSpeed", 1.0));
    }

    public double miningLuck(Player player) {
        return stats.getMining(player).finalMiningLuck(
                store.yaml().getDouble("mining.stats.baseMiningLuck", 0.0));
    }

    public int miningPower(Player player) {
        return (int) Math.floor(breakingPower(player));
    }

    public boolean miningEnabled() {
        return enabled();
    }

    public boolean protectNonMiningBlocksEnabled() {
        return protectNonMiningBlocks();
    }

    public LookTest inspect(Player player, Block block) {
        Material material = block.getType();
        MiningResource resource = store.resources().stream()
                .filter(MiningResource::enabled)
                .filter(candidate -> store.matchesBlock(candidate, material, block.getBlockData()))
                .findFirst()
                .orElse(null);
        MiningZone zone = store.zones().stream()
                .filter(MiningZone::enabled)
                .filter(candidate -> candidate.contains(block.getLocation()))
                .sorted(Comparator.comparingLong(MiningZone::volume))
                .findFirst()
                .orElse(null);
        MiningSession session = sessions.get(player.getUniqueId());
        boolean activeSession = session != null && session.key().equals(BlockKey.of(block));
        double sessionProgress = activeSession ? session.progress() : 0.0D;
        String blockDataString = block.getBlockData().getAsString();
        Material lookupMaterial = activeSession ? session.originalMaterial() : material;
        BlockData lookupData = activeSession ? session.originalData() : block.getBlockData();
        Match match = match(block.getLocation(), lookupMaterial, lookupData, player, false);
        MiningResource matchedResource = match == null ? null : match.resource();
        MiningZone matchedZone = match == null ? null : match.zone();
        MiningResource requirementResource = matchedResource == null ? resource : matchedResource;
        boolean zoneAllows = resource != null && (zone == null
                || !zone.allowOnlyListedResources()
                || zone.allowedResources().contains(resource.id()));
        boolean toolValid = requirementResource != null
                && toolMatches(player.getInventory().getItemInMainHand(), requirementResource.requiredToolTypes());
        double requiredPower = requirementResource == null ? 0.0 : requirementResource.requiredBreakingPower();
        String reason = lookReason(resource, zone, match, zoneAllows, toolValid, player, requirementResource);
        return new LookTest(player.getGameMode().name(), player.isOp(),
                canBypassWorldBreak(player), hasConfiguredBypassPermission(player), allowOpBypass(),
                material, blockDataString, block.getLocation(),
                resource == null ? null : resource.id(),
                matchedResource == null ? null : matchedResource.id(),
                matchedZone == null ? null : matchedZone.id(),
                zone == null ? null : zone.id(),
                zoneAllows, requiredPower,
                player.getInventory().getItemInMainHand().getType().name(), toolValid, reason, activeSession,
                sessionProgress);
    }

    private String lookReason(MiningResource resource, MiningZone zone, Match match, boolean zoneAllows,
                              boolean toolValid, Player player, MiningResource requirementResource) {
        if (resource == null) return "not a configured mining resource";
        if (zone == null && store.yaml().getBoolean("mining.requireZoneByDefault",
                store.zones().stream().anyMatch(MiningZone::requireZone))
                && !store.yaml().getBoolean("mining.settings.allowOutsideZones", false)) {
            return "no valid mining zone";
        }
        if (!zoneAllows) return "zone does not allow resource";
        if (match == null) return "zone or resource requirements failed";
        if (!toolValid) return "wrong tool";
        if (requirementResource != null && stats.getMining(player).getLevel() < requirementResource.requiredMiningLevel()) {
            return "mining level too low";
        }
        if (requirementResource != null && breakingPower(player) < requirementResource.requiredBreakingPower()) {
            return "breaking power too low";
        }
        return "allowed";
    }

    private double actualMiningSeconds(Player player, Match match) {
        Map<String, Double> variables = new HashMap<>();
        variables.put("miningSeconds", match.resource().miningSeconds());
        variables.put("miningSpeed", miningSpeed(player));
        variables.put("minMiningSeconds",
                store.yaml().getDouble("mining.formulas.minMiningSeconds", 0.25));
        variables.put("zoneBreakTimeMultiplier",
                match.zone() == null ? 1.0 : match.zone().breakTimeMultiplier());
        String configured = store.yaml().getString(
                "mining.formulas.actualMiningSeconds", DEFAULT_TIME_FORMULA);
        try {
            return Math.max(variables.get("minMiningSeconds"), formulas.evaluate(configured, variables));
        } catch (IllegalArgumentException ex) {
            plugin.getLogger().warning("[Mining] Invalid actualMiningSeconds formula: "
                    + ex.getMessage() + ". Using default.");
            return formulas.evaluate(DEFAULT_TIME_FORMULA, variables);
        }
    }

    private boolean toolMatches(ItemStack tool, java.util.Set<String> requirements) {
        if (requirements.isEmpty() || requirements.contains("ANY")) return true;
        if (tool == null || tool.getType().isAir()) return false;
        String material = tool.getType().name();
        for (String requirement : requirements) {
            String normalized = requirement.toUpperCase(Locale.ROOT);
            if (normalized.equals("PICKAXE") && material.endsWith("_PICKAXE")) return true;
            if (normalized.equals("AXE") && material.endsWith("_AXE")) return true;
            if (normalized.equals("SHOVEL") && material.endsWith("_SHOVEL")) return true;
            if (normalized.equals("HOE") && material.endsWith("_HOE")) return true;
            if (material.equals(normalized)) return true;
        }
        return false;
    }

    private int giveDrops(Player player, MiningResource resource) {
        double luck = store.yaml().getBoolean("mining.luck.enabled", true) ? miningLuck(player) : 0.0;
        double luckPerExtra = Math.max(1.0,
                store.yaml().getDouble("mining.luck.luckPerGuaranteedExtra", 100.0));
        int maxExtra = Math.max(0, store.yaml().getInt("mining.luck.maxExtraAmount", 10));
        int totalItems = 0;
        for (int index = 0; index < resource.drops().size(); index++) {
            MiningResource.Drop drop = resource.drops().get(index);
            if (ThreadLocalRandom.current().nextDouble(100) >= drop.chance()) continue;
            int baseAmount = ThreadLocalRandom.current().nextInt(drop.minAmount(), drop.maxAmount() + 1);
            int guaranteed = Math.min(maxExtra, (int) Math.floor(luck / luckPerExtra));
            double remainderChance = (luck % luckPerExtra) / luckPerExtra * 100.0;
            int randomExtra = guaranteed < maxExtra
                    && ThreadLocalRandom.current().nextDouble(100) < remainderChance ? 1 : 0;
            int finalAmount = baseAmount + guaranteed + randomExtra;
            giveDrop(player, drop, finalAmount);
            totalItems += finalAmount;
            debugDrop("resource=" + resource.id() + " entry=" + index
                    + " range=" + drop.minAmount() + "-" + drop.maxAmount()
                    + " base=" + baseAmount + " miningLuck=" + trim(luck)
                    + " guaranteedExtra=" + guaranteed + " extraChance="
                    + trim(remainderChance) + " final=" + finalAmount);
        }
        return totalItems;
    }

    private void giveDrop(Player player, MiningResource.Drop drop, int amount) {
        ItemStack base = drop.type() == MiningResource.Drop.Type.ITEM_TEMPLATE
                ? templates.create(drop.templateId(), 1)
                : new ItemStack(drop.material(), 1);
        if (base == null || base.getType().isAir() || base.getType() == Material.BARRIER) return;
        int remaining = amount;
        int maxStack = Math.max(1, base.getMaxStackSize());
        while (remaining > 0) {
            ItemStack stack = base.clone();
            stack.setAmount(Math.min(maxStack, remaining));
            remaining -= stack.getAmount();
            player.getInventory().addItem(stack).values().forEach(leftover ->
                    player.getWorld().dropItemNaturally(player.getLocation(), leftover));
        }
    }

    private boolean enabled() {
        return store.yaml().getBoolean("mining.enabled",
                store.yaml().getBoolean("mining.settings.enabled", true));
    }

    private boolean canBypassWorldBreak(Player player) {
        if (!worldProtectionEnabled()) return true;
        if (player.getGameMode() == GameMode.CREATIVE && creativeBypass()) {
            return true;
        }
        if (player.isOp() && allowOpBypass()) {
            return true;
        }
        return hasConfiguredBypassPermission(player);
    }

    private boolean protectNonMiningBlocks() {
        if (!worldProtectionEnabled()) return false;
        return store.yaml().getBoolean("worldProtection.protectNonMiningBlocks",
                store.yaml().getBoolean("mining.protection.protectNonMiningBlocks", true));
    }

    private boolean worldProtectionEnabled() {
        return store.yaml().getBoolean("worldProtection.enabled", true);
    }

    private boolean creativeBypass() {
        return store.yaml().getBoolean("worldProtection.creativeBypass",
                store.yaml().getBoolean("mining.protection.creativeBypass",
                        store.yaml().getBoolean("mining.creativeBypass", true)));
    }

    private boolean allowOpBypass() {
        return store.yaml().getBoolean("worldProtection.allowOpBypass", false);
    }

    private boolean hasConfiguredBypassPermission(Player player) {
        String permission = store.yaml().getString("worldProtection.bypassPermission",
                store.yaml().getString("mining.protection.bypassPermission",
                        "statsplugin.bypass.worldbreak"));
        return permission != null && !permission.isBlank() && player.hasPermission(permission);
    }

    private void protectBlockDamage(BlockDamageEvent event) {
        if (!protectNonMiningBlocks()) return;
        event.setCancelled(true);
        event.setInstaBreak(false);
    }

    private void sendProtectionMessage(Player player) {
        long now = System.currentTimeMillis();
        Long last = protectionMessageCooldowns.get(player.getUniqueId());
        if (last != null && now - last < 1500L) return;
        protectionMessageCooldowns.put(player.getUniqueId(), now);
        player.sendMessage("§cYou cannot break this block.");
    }

    private boolean isConfiguredBlock(Material material, BlockData blockData) {
        return store.resources().stream().anyMatch(resource -> store.matchesBlock(resource, material, blockData));
    }

    private boolean isConfiguredBlock(Material material) {
        return isConfiguredBlock(material, null);
    }

    private int targetRange() {
        return Math.max(2, store.yaml().getInt("mining.session.targetRange", 6));
    }

    private double maxMiningDistanceSquared() {
        double distance = Math.max(1.0, store.yaml().getDouble("mining.session.maxDistance", 6.0));
        return distance * distance;
    }

    private long targetLostToleranceMillis() {
        return Math.max(100L, store.yaml().getLong("mining.session.targetLostToleranceMillis", 350L));
    }

    private String resourceId(Match match) {
        return match == null ? "none" : match.resource().id();
    }

    private String zoneId(Match match) {
        return match == null || match.zone() == null ? "none" : match.zone().id();
    }

    private String trim(double value) {
        return Math.abs(value - Math.rint(value)) < 0.0001
                ? String.valueOf((long) Math.rint(value))
                : String.format(Locale.US, "%.2f", value);
    }

    private void debugSession(String message) {
        if (plugin.getConfig().getBoolean("debug.miningSessions", false)) {
            plugin.getLogger().info("[MiningSession] " + message);
        }
    }

    private void debugPacket(String message) {
        if (plugin.getConfig().getBoolean("debug.miningPackets", false)) {
            plugin.getLogger().info("[MiningPacket] " + message);
        }
    }

    private void debugDrop(String message) {
        if (plugin.getConfig().getBoolean("debug.miningDrops", false)) {
            plugin.getLogger().info("[MiningDrop] " + message);
        }
    }

    private void debugFinalize(String message) {
        if (plugin.getConfig().getBoolean("debug.miningFinalize", false)
                || plugin.getConfig().getBoolean("debug.miningBreakFinalize", false)) {
            plugin.getLogger().info("[MiningFinalize] " + message);
        }
    }

    private void debugCracks(String message) {
        if (plugin.getConfig().getBoolean("debug.miningCracks", false)) {
            plugin.getLogger().info("[MiningCrack] " + message);
        }
    }

    private void debugProtection(String message) {
        if (plugin.getConfig().getBoolean("debug.miningProtection", false)) {
            plugin.getLogger().info("[Protection] " + message);
        }
    }

    private void debugMatch(String message) {
        if (plugin.getConfig().getBoolean("debug.miningMatch", false)) {
            plugin.getLogger().info("[MiningMatch] " + message);
        }
    }

    private void debugTiming(String message) {
        if (plugin.getConfig().getBoolean("debug.miningTiming", false)) {
            plugin.getLogger().info("[MiningTiming] " + message);
        }
    }

    private void debugCancel(String message) {
        if (plugin.getConfig().getBoolean("debug.miningTiming", false)
                || plugin.getConfig().getBoolean("debug.mining", false)) {
            plugin.getLogger().info("[MiningCancel] " + message);
        }
    }

    private void debugEffect(String message) {
        if (plugin.getConfig().getBoolean("debug.miningEffects", false)
                || plugin.getConfig().getBoolean("debug.mining", false)) {
            plugin.getLogger().info("[MiningEffect] " + message);
        }
    }

    private void debugEvent(String message) {
        if (plugin.getConfig().getBoolean("debug.miningEvents", false)
                || plugin.getConfig().getBoolean("debug.mining", false)) {
            plugin.getLogger().info("[MiningEvent] " + message);
        }
    }

    private void debugWarning(String message) {
        plugin.getLogger().warning("[MiningWarning] " + message);
    }

    public record LookTest(String gameMode, boolean op, boolean bypassActive,
                           boolean hasBypassPermission, boolean allowOpBypass,
                           Material material, String blockData, Location location, String configuredResourceId,
                           String matchedResourceId, String matchedZoneId, String containingZoneId,
                           boolean allowedInZone, double requiredBreakingPower,
                           String toolMaterial, boolean toolValid, String reason, boolean activeSessionForLocation,
                           double currentSessionProgress) {}

    private record Match(MiningResource resource, MiningZone zone) {}

    private static final class MiningSession {
        private final UUID playerId;
        private final BlockKey key;
        private final Location location;
        private final Material originalMaterial;
        private final BlockData originalData;
        private final String resourceId;
        private final String zoneId;
        private final long startedMillis;
        private long lastTargetMillis;
        private long lastActiveMiningMillis;
        private long lastPacketMillis;
        private final double requiredSeconds;
        private final Material toolMaterial;
        private final int crackAnimationId;
        private boolean readyToComplete;
        private boolean completed;
        private boolean earlyStopReceived;
        private int lastCrackStage = -2;

        private MiningSession(UUID playerId, BlockKey key, Location location,
                              Material originalMaterial, BlockData originalData,
                              String resourceId, String zoneId, long startedMillis,
                              long lastTargetMillis, long lastActiveMiningMillis, long lastPacketMillis,
                              double requiredSeconds,
                              Material toolMaterial, int crackAnimationId) {
            this.playerId = playerId;
            this.key = key;
            this.location = location;
            this.originalMaterial = originalMaterial;
            this.originalData = originalData;
            this.resourceId = resourceId;
            this.zoneId = zoneId;
            this.startedMillis = startedMillis;
            this.lastTargetMillis = lastTargetMillis;
            this.lastActiveMiningMillis = lastActiveMiningMillis;
            this.lastPacketMillis = lastPacketMillis;
            this.requiredSeconds = requiredSeconds;
            this.toolMaterial = toolMaterial;
            this.crackAnimationId = crackAnimationId;
        }

        private UUID playerId() { return playerId; }
        private BlockKey key() { return key; }
        private Location location() { return location; }
        private Material originalMaterial() { return originalMaterial; }
        private BlockData originalData() { return originalData; }
        private String resourceId() { return resourceId; }
        private long lastTargetMillis() { return lastTargetMillis; }
        private long lastActiveMiningMillis() { return lastActiveMiningMillis; }
        private long lastPacketMillis() { return lastPacketMillis; }
        private double requiredSeconds() { return requiredSeconds; }
        private Material toolMaterial() { return toolMaterial; }
        private int crackAnimationId() { return crackAnimationId; }
        private boolean readyToComplete() { return readyToComplete; }
        private void setReadyToComplete(boolean readyToComplete) {
            this.readyToComplete = readyToComplete;
        }
        private boolean earlyStopReceived() { return earlyStopReceived; }
        private void markStopReceived() {
            long now = System.currentTimeMillis();
            lastActiveMiningMillis = now;
            lastTargetMillis = now;
            lastPacketMillis = now;
            earlyStopReceived = true;
        }
        private boolean markCompleted() {
            if (completed) return false;
            completed = true;
            return true;
        }
        private int lastCrackStage() { return lastCrackStage; }
        private void setLastCrackStage(int lastCrackStage) { this.lastCrackStage = lastCrackStage; }

        private boolean matches(BlockKey blockKey, String expectedResourceId) {
            return key.equals(blockKey) && resourceId.equals(expectedResourceId);
        }

        private void markTargeted() {
            lastTargetMillis = System.currentTimeMillis();
        }

        private void markActiveMining() {
            long now = System.currentTimeMillis();
            lastActiveMiningMillis = now;
            lastTargetMillis = now;
            lastPacketMillis = now;
        }

        private double elapsedSeconds() {
            return elapsedSeconds(System.currentTimeMillis());
        }

        private double elapsedSeconds(long nowMillis) {
            return (nowMillis - startedMillis) / 1000.0;
        }

        private double progress() {
            return progress(System.currentTimeMillis());
        }

        private double progress(long nowMillis) {
            return Math.min(1.0, elapsedSeconds(nowMillis) / Math.max(0.01, requiredSeconds));
        }
    }

    private record BlockKey(UUID worldId, int x, int y, int z) {
        static BlockKey of(Block block) {
            return of(block.getLocation());
        }

        static BlockKey of(Location location) {
            return new BlockKey(location.getWorld().getUID(),
                    location.getBlockX(), location.getBlockY(), location.getBlockZ());
        }
    }

    private record Cooldown(BlockData original) {}
}
