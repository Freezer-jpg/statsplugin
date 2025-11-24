package de.deinname.statsplugin.quests.object;

import de.deinname.statsplugin.StatsManager;
import de.deinname.statsplugin.currency.CurrencyManager;
import de.deinname.statsplugin.core.PluginKeys;
import de.deinname.statsplugin.mobs.mobspawnpoint.MobSpawnStore;
import de.deinname.statsplugin.teleporters.TeleporterManager;
import de.deinname.statsplugin.teleporters.TeleporterProgressStorage;
import de.deinname.statsplugin.npcshop.ConfigTemplateItemProvider;
import de.deinname.statsplugin.quests.QuestDefinition;
import de.deinname.statsplugin.quests.QuestItemService;
import de.deinname.statsplugin.quests.QuestManager;
import de.deinname.statsplugin.quests.QuestObjectiveDefinition;
import de.deinname.statsplugin.quests.QuestStageDefinition;
import de.deinname.statsplugin.quests.QuestStartTrigger;
import de.deinname.statsplugin.quests.area.QuestActionService;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.entity.Entity;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.util.RayTraceResult;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.UnaryOperator;

public final class QuestObjectManager {
    private final JavaPlugin plugin;
    private final QuestManager quests;
    private final QuestObjectStore store;
    private final QuestActionService actions;
    private final QuestItemService questItems;
    private final ConfigTemplateItemProvider templates;
    private final NamespacedKey objectIdKey;
    private final Map<String, QuestObject> objects = new LinkedHashMap<>();
    private final Map<String, UUID> entityByObject = new HashMap<>();
    private final Map<UUID, Set<String>> unavailableByPlayer = new HashMap<>();
    private final Set<String> globallyUnavailable = new HashSet<>();
    private final List<BukkitTask> respawnTasks = new ArrayList<>();
    private final Map<String, Long> interactionCooldown = new HashMap<>();

    public QuestObjectManager(JavaPlugin plugin, QuestManager quests, StatsManager stats,
                              CurrencyManager currency) {
        this(plugin, quests, stats, currency, null, null, null);
    }

    public QuestObjectManager(JavaPlugin plugin, QuestManager quests, StatsManager stats,
                              CurrencyManager currency, MobSpawnStore spawnpoints,
                              TeleporterManager teleporters, TeleporterProgressStorage teleporterProgress) {
        this.plugin = plugin;
        this.quests = quests;
        this.store = new QuestObjectStore(plugin);
        this.actions = new QuestActionService(plugin, quests, stats, currency,
                spawnpoints, teleporters, teleporterProgress);
        this.questItems = new QuestItemService(plugin);
        this.templates = new ConfigTemplateItemProvider(plugin);
        this.objectIdKey = new PluginKeys(plugin).QUEST_OBJECT_ID;
    }

    public void start() {
        reload();
    }

    public void reload() {
        cancelRespawns();
        removeLoadedEntities();
        objects.clear();
        objects.putAll(store.load());
        entityByObject.clear();
        unavailableByPlayer.clear();
        globallyUnavailable.clear();
        spawnAllLoaded();
        validateQuestReferences();
        for (Player player : Bukkit.getOnlinePlayers()) updateVisibility(player);
    }

    public void shutdown() {
        cancelRespawns();
        removeLoadedEntities();
        entityByObject.clear();
        unavailableByPlayer.clear();
        globallyUnavailable.clear();
    }

    public Collection<QuestObject> all() {
        return objects.values();
    }

    public Set<String> ids() {
        return Set.copyOf(objects.keySet());
    }

    public QuestObject get(String id) {
        return id == null ? null : objects.get(id.toLowerCase(Locale.ROOT));
    }

    public void put(QuestObject object) {
        objects.put(object.id().toLowerCase(Locale.ROOT), object);
        store.save(objects);
        refresh(object.id());
    }

    public QuestObject update(String id, UnaryOperator<QuestObject> updater) {
        QuestObject current = get(id);
        if (current == null) return null;
        QuestObject updated = updater.apply(current);
        if (updated == null) return current;
        put(updated);
        return updated;
    }

    public Set<String> templateIds() {
        var section = plugin.getConfig().getConfigurationSection("saved-items");
        return section == null ? Set.of() : Set.copyOf(section.getKeys(false));
    }

    public boolean hasTemplate(String templateId) {
        return templateId != null && !templateId.isBlank()
                && plugin.getConfig().getItemStack("saved-items." + templateId) != null;
    }

    public boolean delete(String id) {
        QuestObject removed = objects.remove(id.toLowerCase(Locale.ROOT));
        if (removed == null) return false;
        removeEntity(id);
        store.save(objects);
        return true;
    }

    public void respawn(String id) {
        refresh(id);
    }

    public void refresh(String id) {
        removeAllLoadedEntities(id);
        QuestObject object = get(id);
        if (object != null) spawn(object);
    }

    public void spawnObjectsInChunk(World world, int chunkX, int chunkZ) {
        for (QuestObject object : objects.values()) {
            if (!object.enabled() || !object.worldName().equals(world.getName())) continue;
            int objectChunkX = ((int) Math.floor(object.x())) >> 4;
            int objectChunkZ = ((int) Math.floor(object.z())) >> 4;
            if (objectChunkX == chunkX && objectChunkZ == chunkZ && entity(object.id()) == null) {
                spawn(object);
            }
        }
    }

    public void reconcileLoadedChunk(org.bukkit.Chunk chunk) {
        for (Entity candidate : chunk.getEntities()) {
            String id = objectId(candidate);
            if (id == null) continue;
            QuestObject object = get(id);
            Location configured = object == null ? null : object.location();
            boolean wrongLocation = configured != null
                    && (!configured.getWorld().equals(candidate.getWorld())
                    || configured.distanceSquared(candidate.getLocation()) > 0.01);
            if (object == null || configured == null || !object.enabled()
                    || !(candidate instanceof ItemDisplay) || wrongLocation) {
                candidate.remove();
                continue;
            }
            Entity tracked = entity(id);
            if (tracked == null) {
                applyDisplayState((ItemDisplay) candidate, object);
                entityByObject.put(id.toLowerCase(Locale.ROOT), candidate.getUniqueId());
            } else if (!tracked.getUniqueId().equals(candidate.getUniqueId())) {
                candidate.remove();
            } else {
                applyDisplayState((ItemDisplay) candidate, object);
            }
        }
        spawnObjectsInChunk(chunk.getWorld(), chunk.getX(), chunk.getZ());
        Bukkit.getOnlinePlayers().forEach(this::updateVisibility);
    }

    public boolean handleInteraction(Player player, String objectId, boolean rightClick) {
        QuestObject object = get(objectId);
        if (object == null || !object.enabled()) return false;
        if (rightClick && !object.interaction().rightClick()) return false;
        if (!rightClick && !object.interaction().leftClick()) return false;
        if (!isVisibleTo(player, object) || !isAvailableTo(player, object)) return false;
        Location location = object.location();
        if (location == null || !player.getWorld().equals(location.getWorld())
                || player.getEyeLocation().distanceSquared(location) > object.interaction().range() * object.interaction().range()) {
            return false;
        }
        String cooldownKey = player.getUniqueId() + ":" + object.id();
        long now = System.currentTimeMillis();
        if (now < interactionCooldown.getOrDefault(cooldownKey, 0L)) return false;
        interactionCooldown.put(cooldownKey, now + 250L);

        debug("player=" + player.getName() + " interacted object=" + object.id());
        autoStartQuests(player, object.id());
        runActions(player, object, object.onInteract());
        progress(player, object.id(), QuestObjectiveDefinition.Type.INTERACT_OBJECT);

        if (object.gather().enabled()) {
            boolean matchingQuest = hasMatchingObjective(player, object.id(), QuestObjectiveDefinition.Type.GATHER_OBJECT);
            if (object.gather().questOnly() && !matchingQuest) {
                debug("gather skipped object=" + object.id() + " reason=no matching active quest");
                return true;
            }
            runActions(player, object, object.onGather());
            progress(player, object.id(), QuestObjectiveDefinition.Type.GATHER_OBJECT);
            consumeGather(player, object);
        }
        return true;
    }

    public boolean handleRayTrace(Player player, boolean rightClick) {
        double maxRange = objects.values().stream()
                .mapToDouble(object -> object.interaction().range()).max().orElse(3.0);
        RayTraceResult result = player.getWorld().rayTraceEntities(
                player.getEyeLocation(),
                player.getEyeLocation().getDirection(),
                maxRange,
                0.45,
                entity -> objectId(entity) != null && player.canSee(entity));
        if (result == null || result.getHitEntity() == null) return false;
        String id = objectId(result.getHitEntity());
        return id != null && handleInteraction(player, id, rightClick);
    }

    public String objectId(Entity entity) {
        return entity.getPersistentDataContainer().get(objectIdKey, PersistentDataType.STRING);
    }

    public boolean isQuestObject(Entity entity) {
        return objectId(entity) != null;
    }

    public void updateVisibility(Player player) {
        for (QuestObject object : objects.values()) {
            Entity entity = entity(object.id());
            if (entity == null) continue;
            if (isVisibleTo(player, object) && isAvailableTo(player, object)) {
                player.showEntity(plugin, entity);
            } else {
                player.hideEntity(plugin, entity);
            }
        }
    }

    public void show(Player player, String id) {
        Entity entity = entity(id);
        if (entity != null) player.showEntity(plugin, entity);
    }

    public void hide(Player player, String id) {
        Entity entity = entity(id);
        if (entity != null) player.hideEntity(plugin, entity);
    }

    private void progress(Player player, String objectId, QuestObjectiveDefinition.Type type) {
        for (QuestDefinition definition : quests.allDefs()) {
            if (!quests.isActive(player.getUniqueId(), definition.id())) continue;
            boolean changed = false;
            for (QuestObjectiveDefinition objective : quests.currentObjectives(player.getUniqueId(), definition.id())) {
                if (objective.type() != type || !objective.matchesObject(objectId)) continue;
                changed |= quests.incrementObjective(player.getUniqueId(), definition.id(), objective.id(),
                        1, objective.requiredAmount());
            }
            if (changed) {
                QuestManager.StageCompletionResult result =
                        quests.checkStageCompletionAndAdvance(player, definition.id(), questItems);
                quests.saveProgress();
                debug("objective progressed quest=" + definition.id() + " object=" + objectId
                        + " transition=" + result);
            }
        }
    }

    private void autoStartQuests(Player player, String objectId) {
        for (QuestDefinition definition : quests.allDefs()) {
            boolean matches = definition.startTriggers().stream()
                    .anyMatch(trigger -> trigger.type() == QuestStartTrigger.Type.INTERACT_OBJECT
                            && trigger.objectId() != null && trigger.objectId().equalsIgnoreCase(objectId));
            if (matches && actions.startQuest(player, definition.id())) {
                debug("quest auto-started quest=" + definition.id() + " object=" + objectId);
            }
        }
    }

    private boolean hasMatchingObjective(Player player, String objectId, QuestObjectiveDefinition.Type type) {
        for (QuestDefinition definition : quests.allDefs()) {
            if (!quests.isActive(player.getUniqueId(), definition.id())) continue;
            for (QuestObjectiveDefinition objective : quests.currentObjectives(player.getUniqueId(), definition.id())) {
                if (objective.type() == type && objective.matchesObject(objectId)
                        && quests.getObjectiveAmount(player.getUniqueId(), definition.id(), objective.id())
                        < objective.requiredAmount()) return true;
            }
        }
        return false;
    }

    private void runActions(Player player, QuestObject object,
                            List<de.deinname.statsplugin.quests.area.QuestAreaAction> objectActions) {
        String questId = relatedActiveQuest(player, object.id());
        QuestStageDefinition stage = questId == null ? null : quests.currentStage(player.getUniqueId(), questId);
        for (var action : objectActions) {
            if (action.type() == de.deinname.statsplugin.quests.area.QuestAreaAction.Type.COMPLETE_OBJECTIVE
                    && isAutomaticObjectObjective(player, object.id(), action.values().get("objectiveId"))) {
                debug("skipped duplicate COMPLETE_OBJECTIVE action object=" + object.id());
                continue;
            }
            actions.executeObject(player, object.id(), action, questId, stage == null ? null : stage.id());
        }
    }

    private String relatedActiveQuest(Player player, String objectId) {
        for (QuestDefinition definition : quests.allDefs()) {
            if (!quests.isActive(player.getUniqueId(), definition.id())) continue;
            if (quests.currentObjectives(player.getUniqueId(), definition.id()).stream()
                    .anyMatch(objective -> objective.matchesObject(objectId))) return definition.id();
        }
        return null;
    }

    private boolean isAutomaticObjectObjective(Player player, String objectId, Object objectiveIdValue) {
        if (objectiveIdValue == null) return false;
        String objectiveId = String.valueOf(objectiveIdValue);
        for (QuestDefinition definition : quests.allDefs()) {
            if (!quests.isActive(player.getUniqueId(), definition.id())) continue;
            for (QuestObjectiveDefinition objective : quests.currentObjectives(player.getUniqueId(), definition.id())) {
                if (objective.id().equalsIgnoreCase(objectiveId) && objective.matchesObject(objectId)
                        && (objective.type() == QuestObjectiveDefinition.Type.INTERACT_OBJECT
                        || objective.type() == QuestObjectiveDefinition.Type.GATHER_OBJECT)) {
                    return true;
                }
            }
        }
        return false;
    }

    private void consumeGather(Player player, QuestObject object) {
        int delay = Math.max(0, object.gather().respawnSeconds()) * 20;
        if (object.gather().mode() == QuestObject.GatherMode.GLOBAL) {
            globallyUnavailable.add(object.id().toLowerCase(Locale.ROOT));
            Entity entity = entity(object.id());
            if (entity != null) Bukkit.getOnlinePlayers().forEach(online -> online.hideEntity(plugin, entity));
            schedule(delay, () -> {
                globallyUnavailable.remove(object.id().toLowerCase(Locale.ROOT));
                Bukkit.getOnlinePlayers().forEach(this::updateVisibility);
            });
        } else {
            unavailableByPlayer.computeIfAbsent(player.getUniqueId(), ignored -> new HashSet<>())
                    .add(object.id().toLowerCase(Locale.ROOT));
            Entity entity = entity(object.id());
            if (entity != null) player.hideEntity(plugin, entity);
            schedule(delay, () -> {
                Set<String> unavailable = unavailableByPlayer.get(player.getUniqueId());
                if (unavailable != null) {
                    unavailable.remove(object.id().toLowerCase(Locale.ROOT));
                    if (unavailable.isEmpty()) unavailableByPlayer.remove(player.getUniqueId());
                }
                if (player.isOnline()) updateVisibility(player);
            });
        }
        debug("gathered object=" + object.id() + " player=" + player.getName()
                + " mode=" + object.gather().mode());
    }

    private void schedule(long delay, Runnable runnable) {
        if (delay <= 0) {
            runnable.run();
            return;
        }
        respawnTasks.add(Bukkit.getScheduler().runTaskLater(plugin, runnable, delay));
    }

    private boolean isAvailableTo(Player player, QuestObject object) {
        if (globallyUnavailable.contains(object.id().toLowerCase(Locale.ROOT))) return false;
        return !unavailableByPlayer.getOrDefault(player.getUniqueId(), Set.of())
                .contains(object.id().toLowerCase(Locale.ROOT));
    }

    private boolean isVisibleTo(Player player, QuestObject object) {
        if (!object.enabled()) return false;
        if (object.visibility().mode() == QuestObject.VisibilityMode.ALWAYS) return true;
        String questId = object.visibility().questId();
        if (questId == null || !quests.isActive(player.getUniqueId(), questId)) return false;
        QuestStageDefinition stage = quests.currentStage(player.getUniqueId(), questId);
        return stage != null && object.visibility().stageId() != null
                && object.visibility().stageId().equalsIgnoreCase(stage.id());
    }

    private void spawnAllLoaded() {
        for (QuestObject object : objects.values()) spawn(object);
    }

    private void spawn(QuestObject object) {
        if (!object.enabled()) return;
        Location location = object.location();
        if (location == null) return;
        World world = location.getWorld();
        int chunkX = location.getBlockX() >> 4;
        int chunkZ = location.getBlockZ() >> 4;
        if (!world.isChunkLoaded(chunkX, chunkZ)) {
            debug("spawn deferred object=" + object.id() + " reason=chunk unloaded");
            return;
        }
        ItemDisplay display = world.spawn(location, ItemDisplay.class, entity -> applyDisplayState(entity, object));
        entityByObject.put(object.id().toLowerCase(Locale.ROOT), display.getUniqueId());
        for (Player player : Bukkit.getOnlinePlayers()) updateVisibility(player);
        debug("spawned object=" + object.id() + " entity=" + display.getUniqueId());
    }

    private ItemStack displayItem(QuestObject object) {
        String templateId = object.display().itemTemplateId();
        if (templateId != null && !templateId.isBlank()) {
            ItemStack item = templates.create(templateId, 1);
            if (item != null && item.getType() != Material.BARRIER) return item;
            plugin.getLogger().warning("[QuestObjects] QuestObject " + object.id()
                    + " uses unknown itemTemplateId " + templateId + ". Falling back to material "
                    + object.display().material() + ".");
        } else {
            ItemStack exactItem = object.display().exactItem();
            if (exactItem != null && !exactItem.getType().isAir()) {
                exactItem.setAmount(1);
                return exactItem;
            }
        }
        Material material = Material.matchMaterial(object.display().material());
        if (material == null || material.isAir()) {
            plugin.getLogger().warning("[QuestObjects] Quest object " + object.id()
                    + " has invalid material " + object.display().material() + ". Falling back to STONE.");
            material = Material.STONE;
        }
        return new ItemStack(material);
    }

    private void applyDisplayState(ItemDisplay entity, QuestObject object) {
        Location location = object.location();
        if (location != null && (!entity.getWorld().equals(location.getWorld())
                || entity.getLocation().distanceSquared(location) > 0.0001
                || entity.getLocation().getYaw() != location.getYaw()
                || entity.getLocation().getPitch() != location.getPitch())) {
            entity.teleport(location);
        }
        entity.getPersistentDataContainer().set(objectIdKey, PersistentDataType.STRING, object.id());
        entity.setPersistent(true);
        entity.setInvulnerable(true);
        entity.setGlowing(object.display().glowing());
        entity.setItemStack(displayItem(object));
        var transformation = entity.getTransformation();
        float scale = Math.max(0.1f, object.display().scale());
        transformation.getScale().set(new Vector3f(scale, scale, scale));
        entity.setTransformation(transformation);
    }

    private Entity entity(String id) {
        UUID uuid = entityByObject.get(id.toLowerCase(Locale.ROOT));
        return uuid == null ? null : Bukkit.getEntity(uuid);
    }

    private void removeEntity(String id) {
        Entity entity = entity(id);
        if (entity != null) entity.remove();
        entityByObject.remove(id.toLowerCase(Locale.ROOT));
    }

    private void removeAllLoadedEntities(String id) {
        removeEntity(id);
        for (World world : Bukkit.getWorlds()) {
            for (ItemDisplay display : world.getEntitiesByClass(ItemDisplay.class)) {
                String candidateId = objectId(display);
                if (candidateId != null && candidateId.equalsIgnoreCase(id)) display.remove();
            }
        }
        entityByObject.remove(id.toLowerCase(Locale.ROOT));
    }

    private void removeLoadedEntities() {
        for (World world : Bukkit.getWorlds()) {
            for (ItemDisplay display : world.getEntitiesByClass(ItemDisplay.class)) {
                if (isQuestObject(display)) display.remove();
            }
        }
    }

    private void cancelRespawns() {
        respawnTasks.forEach(BukkitTask::cancel);
        respawnTasks.clear();
    }

    private void validateQuestReferences() {
        for (QuestDefinition definition : quests.allDefs()) {
            for (QuestObjectiveDefinition objective : definition.objectives()) {
                if ((objective.type() == QuestObjectiveDefinition.Type.INTERACT_OBJECT
                        || objective.type() == QuestObjectiveDefinition.Type.GATHER_OBJECT)
                        && get(objective.objectId()) == null) {
                    plugin.getLogger().warning("[Quests] Quest " + definition.id() + " objective "
                            + objective.id() + " references unknown objectId: " + objective.objectId());
                }
            }
            for (QuestStartTrigger trigger : definition.startTriggers()) {
                if (trigger.type() == QuestStartTrigger.Type.INTERACT_OBJECT && get(trigger.objectId()) == null) {
                    plugin.getLogger().warning("[Quests] Quest " + definition.id()
                            + " start trigger references unknown objectId: " + trigger.objectId());
                }
            }
        }
        for (QuestObject object : objects.values()) {
            if (object.display().itemTemplateId() != null
                    && !hasTemplate(object.display().itemTemplateId())) {
                plugin.getLogger().warning("[QuestObjects] QuestObject " + object.id()
                        + " uses unknown itemTemplateId " + object.display().itemTemplateId()
                        + ". Falling back to material " + object.display().material() + ".");
            }
            if (object.visibility().mode() == QuestObject.VisibilityMode.QUEST_STAGE) {
                QuestDefinition definition = quests.def(object.visibility().questId());
                if (definition == null) {
                    plugin.getLogger().warning("[QuestObjects] Object " + object.id()
                            + " visibility references unknown quest: " + object.visibility().questId());
                } else if (object.visibility().stageId() == null || definition.stages().stream().noneMatch(stage ->
                        stage.id().equalsIgnoreCase(object.visibility().stageId()))) {
                    plugin.getLogger().warning("[QuestObjects] Object " + object.id()
                            + " visibility references unknown stage: " + object.visibility().stageId());
                }
            }
        }
    }

    private void debug(String message) {
        if (plugin.getConfig().getBoolean("debug.questObjects", false)) {
            plugin.getLogger().info("[QuestObjects] " + message);
        }
    }
}
