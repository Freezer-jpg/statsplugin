package de.deinname.statsplugin.quests.npc;

import org.bukkit.NamespacedKey;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Entity;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.Mob;
import org.bukkit.entity.LivingEntity;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;
import de.deinname.statsplugin.quests.visual.QuestVisualService;

import java.io.File;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public final class QuestNpcManager {
    public final NamespacedKey KEY_NPC_ID;
    public final NamespacedKey KEY_QUEST_ID;
    public final NamespacedKey KEY_MARKER_OWNER;
    public final NamespacedKey KEY_ADMIN_NPC_ID;
    private final JavaPlugin plugin;
    private final QuestNpcStore store;
    private final Map<String, QuestNpcDefinition> definitions = new HashMap<>();
    private final Map<String, UUID> entities = new HashMap<>();
    private QuestVisualService visuals;

    public QuestNpcManager(JavaPlugin plugin) {
        this.plugin = plugin;
        this.store = new QuestNpcStore(plugin);
        this.KEY_NPC_ID = new NamespacedKey(plugin, "quest_npc_id");
        this.KEY_QUEST_ID = new NamespacedKey(plugin, "mmo_quest_id");
        this.KEY_MARKER_OWNER = new NamespacedKey(plugin, "quest_marker_owner");
        this.KEY_ADMIN_NPC_ID = new NamespacedKey(plugin, "quest_admin_npc_id");
    }

    public void setVisuals(QuestVisualService visuals) {
        this.visuals = visuals;
    }

    public void start() {
        definitions.clear();
        definitions.putAll(store.load());
        entities.clear();
        adoptLoadedEntities();
        for (QuestNpcDefinition definition : List.copyOf(definitions.values())) {
            if (!entities.containsKey(definition.npcId())) spawn(definition);
        }
        save();
    }

    public void reload() {
        for (UUID uuid : List.copyOf(entities.values())) {
            Entity entity = Bukkit.getEntity(uuid);
            if (entity != null) entity.remove();
        }
        start();
        updateAllVisuals();
    }

    public Collection<QuestNpcDefinition> all() {
        return definitions.values().stream()
                .sorted(Comparator.comparing(QuestNpcDefinition::npcId))
                .toList();
    }

    public Entity create(String npcId, EntityType type, String name, Location location) {
        if (npcId == null || npcId.isBlank() || location.getWorld() == null) return null;
        if (!type.isAlive()) type = EntityType.VILLAGER;
        delete(npcId);
        QuestNpcDefinition definition = new QuestNpcDefinition(
                npcId,
                configString("npcs." + npcId + ".logicalNpc", npcId),
                name == null || name.isBlank() ? configString("npcs." + npcId + ".name", readable(npcId)) : name,
                type,
                location.getWorld().getName(),
                location.getX(),
                location.getY(),
                location.getZ(),
                location.getYaw(),
                location.getPitch()
        );
        definitions.put(npcId, definition);
        Entity entity = spawn(definition);
        save();
        debug("created npc=" + npcId);
        return entity;
    }

    public boolean delete(String npcId) {
        UUID uuid = entities.remove(npcId);
        Entity entity = uuid == null ? null : Bukkit.getEntity(uuid);
        if (entity != null) entity.remove();
        boolean removed = definitions.remove(npcId) != null;
        if (removed) {
            save();
            updateAllVisuals();
            debug("deleted npc=" + npcId);
        }
        return removed;
    }

    public Entity respawn(String npcId) {
        QuestNpcDefinition definition = definitions.get(npcId);
        if (definition == null) return null;
        UUID oldId = entities.remove(npcId);
        Entity old = oldId == null ? null : Bukkit.getEntity(oldId);
        if (old != null) old.remove();
        Entity entity = spawn(definition);
        updateAllVisuals();
        debug("respawned npc=" + npcId);
        return entity;
    }

    public Entity entity(String npcId) {
        UUID uuid = entities.get(npcId);
        return uuid == null ? null : Bukkit.getEntity(uuid);
    }

    public QuestNpcDefinition definition(String npcId) {
        return definitions.get(npcId);
    }

    public String logicalNpc(String npcId) {
        QuestNpcDefinition definition = definitions.get(npcId);
        return definition == null || definition.logicalNpc() == null || definition.logicalNpc().isBlank()
                ? npcId
                : definition.logicalNpc();
    }

    public boolean matchesNpc(String expectedNpcId, String physicalNpcId) {
        if (expectedNpcId == null || expectedNpcId.isBlank() || physicalNpcId == null) return false;
        return expectedNpcId.equalsIgnoreCase(physicalNpcId)
                || expectedNpcId.equalsIgnoreCase(logicalNpc(physicalNpcId));
    }

    public boolean visibilityDefault(String npcId) {
        File file = new File(plugin.getDataFolder(), "quests.yml");
        return YamlConfiguration.loadConfiguration(file)
                .getBoolean("npcs." + npcId + ".visibility.default", true);
    }

    public void save() {
        store.save(definitions);
    }

    public void shutdown() {
        save();
    }

    public boolean isQuestNpc(Entity entity) {
        if (entity == null) return false;
        String npcId = entity.getPersistentDataContainer().get(KEY_NPC_ID, PersistentDataType.STRING);
        return npcId != null && !npcId.isBlank();
    }

    public String npcId(Entity entity) {
        if (entity == null) return null;
        return entity.getPersistentDataContainer().get(KEY_NPC_ID, PersistentDataType.STRING);
    }

    public void protect(Entity entity) {
        if (!isQuestNpc(entity)) return;
        entity.setInvulnerable(true);
        entity.setPersistent(true);
        if (entity instanceof LivingEntity living) {
            living.setCollidable(false);
            living.setSilent(true);
            var maxHealth = living.getAttribute(org.bukkit.attribute.Attribute.MAX_HEALTH);
            if (maxHealth != null) living.setHealth(Math.max(1.0, maxHealth.getValue()));
        }
        if (entity instanceof Mob mob) {
            mob.setAI(false);
            mob.setRemoveWhenFarAway(false);
            mob.setAware(false);
        }
    }

    private void adoptLoadedEntities() {
        for (World world : Bukkit.getWorlds()) {
            for (Entity entity : world.getEntities()) {
                String npcId = entity.getPersistentDataContainer().get(KEY_NPC_ID, PersistentDataType.STRING);
                if (npcId == null || npcId.isBlank()) continue;
                if (entities.containsKey(npcId)) {
                    entity.remove();
                    plugin.getLogger().warning("[QuestNPC] Removed duplicate loaded NPC entity for id " + npcId);
                    continue;
                }
                protect(entity);
                entities.put(npcId, entity.getUniqueId());
                definitions.computeIfAbsent(npcId, ignored -> fromEntity(npcId, entity));
            }
        }
    }

    private Entity spawn(QuestNpcDefinition definition) {
        Location location = definition.location();
        if (location == null || location.getWorld() == null) {
            plugin.getLogger().warning("[QuestNPC] World is not loaded for npc " + definition.npcId());
            return null;
        }
        Entity entity = location.getWorld().spawnEntity(location, definition.entityType());
        entity.getPersistentDataContainer().set(KEY_NPC_ID, PersistentDataType.STRING, definition.npcId());
        entity.setCustomName("§a" + definition.name());
        entity.setCustomNameVisible(true);
        protect(entity);
        entities.put(definition.npcId(), entity.getUniqueId());
        if (visuals != null) visuals.registerNpc(entity);
        return entity;
    }

    private QuestNpcDefinition fromEntity(String npcId, Entity entity) {
        Location location = entity.getLocation();
        return new QuestNpcDefinition(
                npcId,
                configString("npcs." + npcId + ".logicalNpc", npcId),
                configString("npcs." + npcId + ".name", readable(npcId)),
                entity.getType(),
                entity.getWorld().getName(),
                location.getX(),
                location.getY(),
                location.getZ(),
                location.getYaw(),
                location.getPitch()
        );
    }

    private String configString(String path, String fallback) {
        File file = new File(plugin.getDataFolder(), "quests.yml");
        return YamlConfiguration.loadConfiguration(file).getString(path, fallback);
    }

    private String readable(String id) {
        StringBuilder result = new StringBuilder();
        for (String part : id.split("_")) {
            if (part.isBlank()) continue;
            if (!result.isEmpty()) result.append(' ');
            result.append(Character.toUpperCase(part.charAt(0))).append(part.substring(1));
        }
        return result.toString();
    }

    private void updateAllVisuals() {
        if (visuals == null) return;
        for (org.bukkit.entity.Player player : Bukkit.getOnlinePlayers()) visuals.requestUpdate(player);
    }

    private void debug(String message) {
        if (plugin.getConfig().getBoolean("debug.questNpcVisibility", false)) {
            plugin.getLogger().info("[QuestNPC] " + message);
        }
    }
}
