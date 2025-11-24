package de.deinname.statsplugin.quests.visual;

import de.deinname.statsplugin.quests.QuestDefinition;
import de.deinname.statsplugin.quests.QuestItemService;
import de.deinname.statsplugin.quests.QuestManager;
import de.deinname.statsplugin.quests.QuestStageDefinition;
import de.deinname.statsplugin.quests.QuestObjectiveDefinition;
import de.deinname.statsplugin.quests.item.QuestItemObjectiveService;
import de.deinname.statsplugin.quests.npc.QuestNpcManager;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Bukkit;
import org.bukkit.Chunk;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.entity.Display;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.entity.TextDisplay;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerChangedWorldEvent;
import org.bukkit.event.player.PlayerGameModeChangeEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.world.ChunkLoadEvent;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.util.Transformation;
import org.joml.Vector3f;

import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.Iterator;

public final class QuestVisualService implements Listener {

    private enum MarkerState {
        AVAILABLE,
        READY,
        ACTIVE,
        NONE
    }

    private final JavaPlugin plugin;
    private final QuestManager quests;
    private final QuestNpcManager npcManager;
    private final QuestItemService questItems;
    private final Map<UUID, Entity> npcs = new HashMap<>();
    private final Map<UUID, EnumMap<MarkerState, TextDisplay>> markers = new HashMap<>();
    private final Set<UUID> pendingUpdates = new HashSet<>();
    private QuestVisualConfig config;
    private QuestItemObjectiveService itemObjectives;

    public QuestVisualService(JavaPlugin plugin, QuestManager quests, QuestNpcManager npcManager) {
        this.plugin = plugin;
        this.quests = quests;
        this.npcManager = npcManager;
        this.questItems = new QuestItemService(plugin);
        this.config = QuestVisualConfig.load(plugin);
    }

    public void start() {
        adoptLoadedNpcs();
        for (Player player : Bukkit.getOnlinePlayers()) {
            updateQuestVisuals(player);
        }
    }

    public void setItemObjectives(QuestItemObjectiveService itemObjectives) {
        this.itemObjectives = itemObjectives;
    }

    public void reload() {
        removeMarkers();
        config = QuestVisualConfig.load(plugin);
        npcs.clear();
        adoptLoadedNpcs();
        for (Player player : Bukkit.getOnlinePlayers()) {
            updateQuestVisuals(player);
        }
    }

    public void shutdown() {
        pendingUpdates.clear();
        removeMarkers();
        npcs.clear();
    }

    public void registerNpc(Entity entity) {
        String npcId = npcId(entity);
        if (npcId == null) return;
        EnumMap<MarkerState, TextDisplay> existing = markers.get(entity.getUniqueId());
        if (existing != null && existing.values().stream().noneMatch(Entity::isValid)) {
            markers.remove(entity.getUniqueId());
        }
        npcs.put(entity.getUniqueId(), entity);
        createMarkers(entity);
        for (Player player : Bukkit.getOnlinePlayers()) {
            if (player.getWorld().equals(entity.getWorld())) requestUpdate(player);
        }
    }

    public void requestUpdate(Player player) {
        requestUpdate(player.getUniqueId());
    }

    public void requestUpdate(UUID playerId) {
        if (!pendingUpdates.add(playerId)) return;
        Bukkit.getScheduler().runTask(plugin, () -> {
            pendingUpdates.remove(playerId);
            Player player = Bukkit.getPlayer(playerId);
            if (player != null && player.isOnline()) updateQuestVisuals(player);
        });
    }

    public void updateQuestVisuals(Player player) {
        removeInvalidEntries();
        for (Entity npc : npcs.values()) {
            if (!npc.isValid()) continue;
            String npcId = npcId(npc);
            if (npcId == null) continue;

            boolean visible = shouldShowNpc(player, npcId);
            if (visible) player.showEntity(plugin, npc);
            else player.hideEntity(plugin, npc);

            debugVisibility("npc=" + npcId + " player=" + player.getName() + " visible=" + visible
                    + " reason=" + visibilityReason(player, npcId));

            EnumMap<MarkerState, TextDisplay> npcMarkers = markers.get(npc.getUniqueId());
            if (npcMarkers == null) continue;

            MarkerState selected = visible && player.getWorld().equals(npc.getWorld())
                    ? markerState(player, npcId)
                    : MarkerState.NONE;
            for (Map.Entry<MarkerState, TextDisplay> entry : npcMarkers.entrySet()) {
                TextDisplay marker = entry.getValue();
                if (!marker.isValid()) continue;
                if (entry.getKey() == selected) player.showEntity(plugin, marker);
                else player.hideEntity(plugin, marker);
            }
            debug("marker npc=" + npcId + " player=" + player.getName() + " state=" + selected);
        }
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        requestUpdate(event.getPlayer());
    }

    @EventHandler
    public void onChangedWorld(PlayerChangedWorldEvent event) {
        requestUpdate(event.getPlayer());
    }

    @EventHandler
    public void onGameModeChange(PlayerGameModeChangeEvent event) {
        requestUpdate(event.getPlayer());
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        pendingUpdates.remove(event.getPlayer().getUniqueId());
    }

    @EventHandler
    public void onChunkLoad(ChunkLoadEvent event) {
        adoptChunk(event.getChunk());
        for (Player player : event.getWorld().getPlayers()) {
            requestUpdate(player);
        }
    }

    private void adoptLoadedNpcs() {
        for (World world : Bukkit.getWorlds()) {
            for (Entity entity : world.getEntities()) {
                if (npcId(entity) != null) registerNpc(entity);
            }
        }
    }

    private void adoptChunk(Chunk chunk) {
        for (Entity entity : chunk.getEntities()) {
            if (npcId(entity) != null) registerNpc(entity);
        }
    }

    private void createMarkers(Entity npc) {
        if (!config.markersEnabled() || markers.containsKey(npc.getUniqueId())) return;

        EnumMap<MarkerState, TextDisplay> created = new EnumMap<>(MarkerState.class);
        created.put(MarkerState.AVAILABLE, createMarker(npc, config.availableMarker(), NamedTextColor.GREEN));
        created.put(MarkerState.READY, createMarker(npc, config.readyMarker(), NamedTextColor.YELLOW));
        if (config.showActiveNotReady()) {
            created.put(MarkerState.ACTIVE, createMarker(npc, config.activeMarker(), NamedTextColor.GRAY));
        }
        markers.put(npc.getUniqueId(), created);
    }

    private TextDisplay createMarker(Entity npc, String text, NamedTextColor color) {
        Location location = npc.getLocation().add(0.0, npc.getHeight() + 0.75, 0.0);
        return npc.getWorld().spawn(location, TextDisplay.class, marker -> {
            marker.text(Component.text(text == null ? "" : text, color).decorate(TextDecoration.BOLD));
            marker.setBillboard(Display.Billboard.CENTER);
            marker.setAlignment(TextDisplay.TextAlignment.CENTER);
            marker.setShadowed(true);
            Transformation transformation = marker.getTransformation();
            marker.setTransformation(new Transformation(
                    transformation.getTranslation(),
                    transformation.getLeftRotation(),
                    new Vector3f(1.6F, 1.6F, 1.6F),
                    transformation.getRightRotation()
            ));
            marker.setInvulnerable(true);
            marker.setPersistent(false);
            marker.setVisibleByDefault(false);
            marker.getPersistentDataContainer().set(
                    npcManager.KEY_MARKER_OWNER,
                    PersistentDataType.STRING,
                    npc.getUniqueId().toString()
            );
        });
    }

    private MarkerState markerState(Player player, String npcId) {
        boolean relatedActiveQuest = false;
        for (QuestDefinition definition : quests.allDefs()) {
            if (quests.isReadyToClaim(player.getUniqueId(), definition.id())) {
                QuestStageDefinition claimStage = quests.currentStage(player.getUniqueId(), definition.id());
                if (npcManager.matchesNpc(definition.endNpc(), npcId)
                        || (claimStage != null && npcManager.matchesNpc(claimStage.npcId(), npcId))) {
                    debugMarker("npc=" + npcId + " player=" + player.getName()
                            + " state=READY reason=quest ready to claim");
                    return MarkerState.READY;
                }
                continue;
            }
            if (!quests.isActive(player.getUniqueId(), definition.id())) {
                continue;
            }

            QuestStageDefinition stage = quests.currentStage(player.getUniqueId(), definition.id());
            if (isRelatedNpc(definition, npcId)) relatedActiveQuest = true;
            if (stage == null) continue;

            for (QuestObjectiveDefinition objective : stage.objectives()) {
                if (!npcManager.matchesNpc(objective.npcId(), npcId)) continue;
                int current = quests.getObjectiveAmount(player.getUniqueId(), definition.id(), objective.id());
                if (current >= objective.requiredAmount()) continue;
                if (objective.type() == QuestObjectiveDefinition.Type.TALK_TO_NPC) {
                    debugMarker("npc=" + npcId + " player=" + player.getName()
                            + " state=READY reason=TALK_TO_NPC objective");
                    return MarkerState.READY;
                }
                if (objective.type() == QuestObjectiveDefinition.Type.DELIVER_ITEM) {
                    int available = itemObjectives == null ? 0
                            : itemObjectives.countInventoryForObjective(player, objective);
                    if (available >= objective.requiredAmount()) {
                        debugMarker("npc=" + npcId + " player=" + player.getName()
                                + " state=READY reason=DELIVER_ITEM enough items "
                                + available + "/" + objective.requiredAmount());
                        return MarkerState.READY;
                    }
                    relatedActiveQuest = true;
                    debugMarker("npc=" + npcId + " player=" + player.getName()
                            + " state=ACTIVE reason=DELIVER_ITEM missing items "
                            + available + "/" + objective.requiredAmount());
                }
            }
            if (npcManager.matchesNpc(stage.npcId(), npcId)
                    && quests.isCurrentStageComplete(player, definition.id(), questItems)) {
                debugMarker("npc=" + npcId + " player=" + player.getName()
                        + " state=READY reason=current stage interaction");
                return MarkerState.READY;
            }
        }

        for (QuestDefinition definition : quests.allDefs()) {
            if (startsAtNpc(definition, npcId) && canOffer(player, definition)) {
                debugMarker("npc=" + npcId + " player=" + player.getName()
                        + " state=AVAILABLE reason=quest available");
                return MarkerState.AVAILABLE;
            }
        }
        if (relatedActiveQuest && config.showActiveNotReady()) {
            debugMarker("npc=" + npcId + " player=" + player.getName()
                    + " state=ACTIVE reason=related active quest");
            return MarkerState.ACTIVE;
        }
        debugMarker("npc=" + npcId + " player=" + player.getName()
                + " state=NONE reason=no relevant quest state");
        return MarkerState.NONE;
    }

    private boolean isRelatedNpc(QuestDefinition definition, String npcId) {
        if (npcManager.matchesNpc(definition.startNpc(), npcId)
                || npcManager.matchesNpc(definition.endNpc(), npcId)) {
            return true;
        }
        return definition.stages().stream().anyMatch(stage ->
                npcManager.matchesNpc(stage.npcId(), npcId)
                        || stage.objectives().stream().anyMatch(objective ->
                        npcManager.matchesNpc(objective.npcId(), npcId)));
    }

    private boolean shouldShowNpc(Player player, String npcId) {
        if (config.creativeSeesAll() && player.getGameMode() == GameMode.CREATIVE) {
            return true;
        }
        QuestVisualConfig.NpcVisualDefinition definition = config.npc(npcId);
        boolean visible = definition.defaultVisible();
        if (matches(player, definition.showWhen())) visible = true;
        if (matches(player, definition.hideWhen())) visible = false;
        return visible;
    }

    private String visibilityReason(Player player, String npcId) {
        if (config.creativeSeesAll() && player.getGameMode() == GameMode.CREATIVE) {
            return "creativeSeesAll";
        }
        QuestVisualConfig.NpcVisualDefinition definition = config.npc(npcId);
        if (matches(player, definition.hideWhen())) return "hideWhen matched";
        if (matches(player, definition.showWhen())) return "showWhen matched";
        return "default=" + definition.defaultVisible();
    }

    private boolean matches(Player player, QuestVisualConfig.QuestStateCondition condition) {
        if (condition == null) return false;
        if (!quests.hasQuest(player.getUniqueId(), condition.questId())
                || quests.isCompleted(player.getUniqueId(), condition.questId())) {
            return false;
        }
        if (condition.stageId() == null || condition.stageId().isBlank()) return true;
        QuestStageDefinition stage = quests.currentStage(player.getUniqueId(), condition.questId());
        return stage != null && condition.stageId().equalsIgnoreCase(stage.id());
    }

    private boolean startsAtNpc(QuestDefinition definition, String npcId) {
        if (npcManager.matchesNpc(definition.startNpc(), npcId)) return true;
        if (definition.stages().isEmpty()) return false;
        return npcManager.matchesNpc(definition.stages().get(0).npcId(), npcId);
    }

    private boolean canOffer(Player player, QuestDefinition definition) {
        return quests.checkAvailability(player, definition).available();
    }

    private String npcId(Entity entity) {
        String id = entity.getPersistentDataContainer().get(npcManager.KEY_NPC_ID, PersistentDataType.STRING);
        return id == null || id.isBlank() ? null : id;
    }

    private void removeInvalidEntries() {
        npcs.entrySet().removeIf(entry -> !entry.getValue().isValid());
        Iterator<Map.Entry<UUID, EnumMap<MarkerState, TextDisplay>>> iterator = markers.entrySet().iterator();
        while (iterator.hasNext()) {
            Map.Entry<UUID, EnumMap<MarkerState, TextDisplay>> entry = iterator.next();
            EnumMap<MarkerState, TextDisplay> value = entry.getValue();
            value.entrySet().removeIf(marker -> !marker.getValue().isValid());
            if (!npcs.containsKey(entry.getKey())) {
                value.values().forEach(Entity::remove);
                iterator.remove();
            } else if (value.isEmpty()) {
                iterator.remove();
            }
        }
    }

    private void removeMarkers() {
        for (EnumMap<MarkerState, TextDisplay> npcMarkers : markers.values()) {
            for (TextDisplay marker : npcMarkers.values()) {
                if (marker.isValid()) marker.remove();
            }
        }
        markers.clear();
    }

    private String nullToEmpty(String value) {
        return value == null ? "" : value;
    }

    private void debug(String message) {
        if (plugin.getConfig().getBoolean("debug.questVisuals", false)) {
            plugin.getLogger().info("[QuestVisuals] " + message);
        }
    }

    private void debugMarker(String message) {
        if (plugin.getConfig().getBoolean("debug.questMarkers", false)) {
            plugin.getLogger().info("[QuestMarkers] " + message);
        }
    }

    private void debugVisibility(String message) {
        if (plugin.getConfig().getBoolean("debug.questNpcVisibility", false)) {
            plugin.getLogger().info("[QuestNPCVisibility] " + message);
        }
    }
}
