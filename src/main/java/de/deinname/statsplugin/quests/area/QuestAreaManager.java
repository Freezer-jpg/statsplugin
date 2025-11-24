package de.deinname.statsplugin.quests.area;

import de.deinname.statsplugin.quests.QuestDefinition;
import de.deinname.statsplugin.quests.QuestItemService;
import de.deinname.statsplugin.quests.QuestManager;
import de.deinname.statsplugin.quests.QuestObjectiveDefinition;
import de.deinname.statsplugin.quests.QuestStageDefinition;
import de.deinname.statsplugin.quests.QuestStartTrigger;
import de.deinname.statsplugin.StatsManager;
import de.deinname.statsplugin.currency.CurrencyManager;
import de.deinname.statsplugin.mobs.mobspawnpoint.MobSpawnStore;
import de.deinname.statsplugin.teleporters.TeleporterManager;
import de.deinname.statsplugin.teleporters.TeleporterProgressStorage;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

public final class QuestAreaManager {
    private final JavaPlugin plugin;
    private final QuestManager quests;
    private final QuestAreaStore store;
    private final QuestActionService actions;
    private final QuestItemService questItems;
    private final Map<String, QuestArea> areas = new LinkedHashMap<>();
    private final Map<UUID, Set<String>> inside = new HashMap<>();
    private final Map<String, Long> lastTriggers = new HashMap<>();
    private final Set<String> triggeredOnce = new HashSet<>();

    public QuestAreaManager(JavaPlugin plugin, QuestManager quests) {
        this(plugin, quests, null, null);
    }

    public QuestAreaManager(JavaPlugin plugin, QuestManager quests, StatsManager stats, CurrencyManager currency) {
        this(plugin, quests, stats, currency, null, null, null);
    }

    public QuestAreaManager(JavaPlugin plugin, QuestManager quests, StatsManager stats, CurrencyManager currency,
                            MobSpawnStore spawnpoints, TeleporterManager teleporters,
                            TeleporterProgressStorage teleporterProgress) {
        this.plugin = plugin;
        this.quests = quests;
        this.store = new QuestAreaStore(plugin);
        this.actions = new QuestActionService(plugin, quests, stats, currency,
                spawnpoints, teleporters, teleporterProgress);
        this.questItems = new QuestItemService(plugin);
    }

    public void start() {
        reload();
        for (Player player : Bukkit.getOnlinePlayers()) recalculate(player, false);
    }

    public void reload() {
        areas.clear();
        areas.putAll(store.load());
        inside.clear();
        validateQuestReferences();
    }

    public Collection<QuestArea> all() {
        return areas.values();
    }

    public Set<String> ids() {
        return Set.copyOf(areas.keySet());
    }

    public QuestArea get(String id) {
        return id == null ? null : areas.get(id.toLowerCase(Locale.ROOT));
    }

    public void put(QuestArea area) {
        areas.put(area.id().toLowerCase(Locale.ROOT), area);
        store.save(areas);
    }

    public boolean delete(String id) {
        boolean removed = areas.remove(id.toLowerCase(Locale.ROOT)) != null;
        if (removed) {
            inside.values().forEach(set -> set.remove(id.toLowerCase(Locale.ROOT)));
            store.save(areas);
        }
        return removed;
    }

    public void recalculate(Player player, boolean triggerChanges) {
        Set<String> previous = inside.getOrDefault(player.getUniqueId(), Set.of());
        Set<String> current = new HashSet<>();
        for (QuestArea area : areas.values()) {
            if (area.contains(player.getLocation())) current.add(area.id().toLowerCase(Locale.ROOT));
        }
        if (triggerChanges) {
            current.stream().filter(id -> !previous.contains(id)).forEach(id -> enter(player, areas.get(id)));
            previous.stream().filter(id -> !current.contains(id)).forEach(id -> exit(player, areas.get(id)));
        }
        inside.put(player.getUniqueId(), current);
    }

    public void clear(Player player) {
        inside.remove(player.getUniqueId());
    }

    public void showOutline(Player player, QuestArea area) {
        World world = Bukkit.getWorld(area.worldName());
        if (world == null || !player.getWorld().equals(world)) return;
        double minX = Math.min(area.x1(), area.x2());
        double maxX = Math.max(area.x1(), area.x2());
        double minY = Math.min(area.y1(), area.y2());
        double maxY = Math.max(area.y1(), area.y2());
        double minZ = Math.min(area.z1(), area.z2());
        double maxZ = Math.max(area.z1(), area.z2());
        double step = Math.max(0.5, Math.max(maxX - minX, Math.max(maxY - minY, maxZ - minZ)) / 30.0);
        for (double x = minX; x <= maxX; x += step) {
            particle(player, x, minY, minZ); particle(player, x, minY, maxZ);
            particle(player, x, maxY, minZ); particle(player, x, maxY, maxZ);
        }
        for (double y = minY; y <= maxY; y += step) {
            particle(player, minX, y, minZ); particle(player, minX, y, maxZ);
            particle(player, maxX, y, minZ); particle(player, maxX, y, maxZ);
        }
        for (double z = minZ; z <= maxZ; z += step) {
            particle(player, minX, minY, z); particle(player, minX, maxY, z);
            particle(player, maxX, minY, z); particle(player, maxX, maxY, z);
        }
    }

    private void enter(Player player, QuestArea area) {
        if (area == null) return;
        debug(player.getName() + " entered " + area.id());
        runActions(player, area, area.onEnter(), "enter");
        autoStartQuests(player, area.id());
        progress(player, area.id(), QuestObjectiveDefinition.Type.ENTER_AREA);
    }

    private void exit(Player player, QuestArea area) {
        if (area == null) return;
        debug(player.getName() + " exited " + area.id());
        runActions(player, area, area.onExit(), "exit");
        progress(player, area.id(), QuestObjectiveDefinition.Type.EXIT_AREA);
    }

    private void progress(Player player, String areaId, QuestObjectiveDefinition.Type type) {
        for (QuestDefinition definition : quests.allDefs()) {
            if (!quests.isActive(player.getUniqueId(), definition.id())) continue;
            for (QuestObjectiveDefinition objective : quests.currentObjectives(player.getUniqueId(), definition.id())) {
                if (objective.type() != type || !objective.matchesArea(areaId)) continue;
                if (quests.incrementObjective(player.getUniqueId(), definition.id(), objective.id(),
                        1, objective.requiredAmount())) {
                    debug("progressed quest=" + definition.id() + " objective=" + objective.id());
                }
            }
            quests.advanceStageIfComplete(player, definition.id(), questItems);
        }
    }

    private void autoStartQuests(Player player, String areaId) {
        for (QuestDefinition definition : quests.allDefs()) {
            boolean matches = definition.startTriggers().stream()
                    .anyMatch(trigger -> trigger.type() == QuestStartTrigger.Type.ENTER_AREA
                            && trigger.areaId().equalsIgnoreCase(areaId));
            if (matches) actions.startQuest(player, definition.id());
        }
    }

    private void runActions(Player player, QuestArea area, List<QuestAreaAction> areaActions, String hook) {
        long now = System.currentTimeMillis();
        String key = player.getUniqueId() + ":" + area.id() + ":" + hook;
        if (area.oncePerPlayer() && triggeredOnce.contains(key)) return;
        long nextAllowed = lastTriggers.getOrDefault(key, 0L);
        if (now < nextAllowed) return;
        for (QuestAreaAction action : areaActions) actions.execute(player, area, action, null, null);
        if (!areaActions.isEmpty()) {
            if (area.oncePerPlayer()) triggeredOnce.add(key);
            if (area.cooldownSeconds() > 0) lastTriggers.put(key, now + area.cooldownSeconds() * 1000L);
        }
    }

    private void validateQuestReferences() {
        for (QuestDefinition definition : quests.allDefs()) {
            for (QuestObjectiveDefinition objective : definition.objectives()) {
                if ((objective.type() == QuestObjectiveDefinition.Type.ENTER_AREA
                        || objective.type() == QuestObjectiveDefinition.Type.EXIT_AREA)
                        && get(objective.areaId()) == null) {
                    plugin.getLogger().warning("[Quests] Quest " + definition.id() + " objective "
                            + objective.id() + " references unknown areaId: " + objective.areaId());
                }
            }
            for (QuestStartTrigger trigger : definition.startTriggers()) {
                if (trigger.type() == QuestStartTrigger.Type.ENTER_AREA && get(trigger.areaId()) == null) {
                    plugin.getLogger().warning("[Quests] Quest " + definition.id()
                            + " start trigger references unknown areaId: " + trigger.areaId());
                }
            }
        }
    }

    private void particle(Player player, double x, double y, double z) {
        player.spawnParticle(Particle.END_ROD, new Location(player.getWorld(), x, y, z), 1, 0, 0, 0, 0);
    }

    private void debug(String message) {
        if (plugin.getConfig().getBoolean("debug.questAreas", false)) {
            plugin.getLogger().info("[QuestAreas] " + message);
        }
    }
}
