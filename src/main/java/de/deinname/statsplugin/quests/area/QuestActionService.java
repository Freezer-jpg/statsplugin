package de.deinname.statsplugin.quests.area;

import de.deinname.statsplugin.quests.QuestAvailability;
import de.deinname.statsplugin.quests.QuestDefinition;
import de.deinname.statsplugin.quests.QuestManager;
import de.deinname.statsplugin.quests.QuestItemService;
import de.deinname.statsplugin.StatsManager;
import de.deinname.statsplugin.currency.CurrencyManager;
import de.deinname.statsplugin.npcshop.ConfigTemplateItemProvider;
import de.deinname.statsplugin.mobs.mobspawnpoint.MobSpawnStore;
import de.deinname.statsplugin.teleporters.TeleporterManager;
import de.deinname.statsplugin.teleporters.TeleporterProgressStorage;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.Locale;
import java.util.Map;

public final class QuestActionService {
    private final JavaPlugin plugin;
    private final QuestManager quests;
    private final QuestItemService questItems;
    private final StatsManager stats;
    private final CurrencyManager currency;
    private final ConfigTemplateItemProvider templates;
    private final MobSpawnStore spawnpoints;
    private final TeleporterManager teleporters;
    private final TeleporterProgressStorage teleporterProgress;

    public QuestActionService(JavaPlugin plugin, QuestManager quests) {
        this(plugin, quests, null, null);
    }

    public QuestActionService(JavaPlugin plugin, QuestManager quests, StatsManager stats, CurrencyManager currency) {
        this(plugin, quests, stats, currency, null, null, null);
    }

    public QuestActionService(JavaPlugin plugin, QuestManager quests, StatsManager stats, CurrencyManager currency,
                              MobSpawnStore spawnpoints, TeleporterManager teleporters,
                              TeleporterProgressStorage teleporterProgress) {
        this.plugin = plugin;
        this.quests = quests;
        this.questItems = new QuestItemService(plugin);
        this.stats = stats;
        this.currency = currency;
        this.templates = new ConfigTemplateItemProvider(plugin);
        this.spawnpoints = spawnpoints;
        this.teleporters = teleporters;
        this.teleporterProgress = teleporterProgress;
    }

    public void execute(Player player, QuestArea area, QuestAreaAction action, String questId, String stageId) {
        execute(player, area == null ? null : area.id(), null, action, questId, stageId);
    }

    public void executeObject(Player player, String objectId, QuestAreaAction action, String questId, String stageId) {
        execute(player, null, objectId, action, questId, stageId);
    }

    public void executeItem(Player player, QuestAreaAction action, String questId, String stageId) {
        execute(player, null, null, action, questId, stageId);
    }

    private void execute(Player player, String areaId, String objectId, QuestAreaAction action,
                         String questId, String stageId) {
        Map<String, Object> values = action.values();
        try {
            switch (action.type()) {
                case MESSAGE -> player.sendMessage(text(values, "text", player, areaId, objectId, questId, stageId));
                case TITLE -> player.showTitle(net.kyori.adventure.title.Title.title(
                        Component.text(text(values, "title", player, areaId, objectId, questId, stageId)),
                        Component.text(text(values, "subtitle", player, areaId, objectId, questId, stageId)),
                        net.kyori.adventure.title.Title.Times.times(
                                java.time.Duration.ofMillis(integer(values, "fadeIn", 10) * 50L),
                                java.time.Duration.ofMillis(integer(values, "stay", 40) * 50L),
                                java.time.Duration.ofMillis(integer(values, "fadeOut", 10) * 50L)
                        )));
                case SOUND -> player.playSound(player.getLocation(),
                        Sound.valueOf(string(values, "sound", "BLOCK_NOTE_BLOCK_PLING").toUpperCase(Locale.ROOT)),
                        decimal(values, "volume", 1.0).floatValue(),
                        decimal(values, "pitch", 1.0).floatValue());
                case PARTICLE -> player.spawnParticle(
                        Particle.valueOf(string(values, "particle", "SOUL").toUpperCase(Locale.ROOT)),
                        player.getLocation(),
                        integer(values, "count", 10),
                        decimal(values, "offsetX", 0.5),
                        decimal(values, "offsetY", 0.5),
                        decimal(values, "offsetZ", 0.5));
                case POTION_EFFECT -> {
                    PotionEffectType effect = PotionEffectType.getByName(
                            string(values, "effect", "").toUpperCase(Locale.ROOT));
                    if (effect == null) throw new IllegalArgumentException("invalid potion effect");
                    player.addPotionEffect(new PotionEffect(effect,
                            integer(values, "durationTicks", 60),
                            integer(values, "amplifier", 0)));
                }
                case TELEPORT -> {
                    World world = Bukkit.getWorld(string(values, "world", player.getWorld().getName()));
                    if (world == null) throw new IllegalArgumentException("invalid teleport world");
                    player.teleport(new Location(world,
                            decimal(values, "x", player.getX()),
                            decimal(values, "y", player.getY()),
                            decimal(values, "z", player.getZ()),
                            decimal(values, "yaw", 0).floatValue(),
                            decimal(values, "pitch", 0).floatValue()));
                }
                case START_QUEST -> startQuest(player, string(values, "questId", questId));
                case COMPLETE_OBJECTIVE -> {
                    String targetQuest = string(values, "questId", questId);
                    String objectiveId = string(values, "objectiveId", null);
                    if (targetQuest == null && objectiveId != null) {
                        targetQuest = findActiveQuest(player, objectiveId);
                    }
                    if (targetQuest == null || objectiveId == null) throw new IllegalArgumentException("missing questId/objectiveId");
                    if (quests.incrementObjective(player.getUniqueId(), targetQuest, objectiveId,
                            integer(values, "amount", 1), Integer.MAX_VALUE)) {
                        quests.advanceStageIfComplete(player, targetQuest, questItems);
                    }
                }
                case GIVE_ITEM_TEMPLATE -> giveItem(player,
                        templates.create(string(values, "templateId", null), integer(values, "amount", 1)));
                case GIVE_QUEST_ITEM -> {
                    String itemId = string(values, "questItemId", null);
                    int amount = Math.max(1, integer(values, "amount", 1));
                    for (int index = 0; index < amount; index++) {
                        giveItem(player, questItems.createQuestItem(itemId));
                    }
                    quests.refreshItemObjectives(player);
                }
                case GIVE_LOOTBAG -> {
                    String id = string(values, "lootbagId", "");
                    int amount = Math.max(1, integer(values, "amount", 1));
                    if (quests.integrations() == null || !quests.integrations().giveLootbag(player, id, amount)) {
                        throw new IllegalArgumentException("unknown lootbagId " + id);
                    }
                }
                case OPEN_SHOP -> {
                    String id = string(values, "shopId", "");
                    if (quests.integrations() == null || !quests.integrations().openShop(player, id)) {
                        player.sendMessage("§cShop is not available: " + id);
                        throw new IllegalArgumentException("unknown shopId " + id);
                    }
                }
                case GIVE_XP -> {
                    if (stats == null) throw new IllegalStateException("player stats service unavailable");
                    stats.getLevel(player).addXP(Math.max(0, integer(values, "amount", 0)));
                }
                case GIVE_CURRENCY -> {
                    if (currency == null) throw new IllegalStateException("currency service unavailable");
                    long bronze = Math.max(0, integer(values, "bronze", 0));
                    long silver = Math.max(0, integer(values, "silver", 0));
                    long gold = Math.max(0, integer(values, "gold", 0));
                    currency.addBronze(player, CurrencyManager.toBronze(gold, silver, bronze));
                }
                case SET_SPAWNPOINT_ENABLED -> {
                    String id = string(values, "spawnpointId", "");
                    boolean enabled = Boolean.parseBoolean(string(values, "enabled", "true"));
                    if (spawnpoints == null) throw new IllegalStateException("spawnpoint service unavailable");
                    var spawnpoint = spawnpoints.get(id)
                            .orElseThrow(() -> new IllegalArgumentException("unknown spawnpointId " + id));
                    spawnpoint.setEnabled(enabled);
                    spawnpoints.upsert(spawnpoint);
                }
                case UNLOCK_TELEPORTER -> {
                    String id = string(values, "teleporterId", "");
                    if (quests.integrations() != null) {
                        if (!quests.integrations().unlockTeleporter(player, id)) {
                            throw new IllegalArgumentException("unknown teleporterId " + id);
                        }
                    } else {
                        if (teleporters == null || teleporterProgress == null) {
                            throw new IllegalStateException("teleporter service unavailable");
                        }
                        if (teleporters.getById(id).isEmpty()) {
                            throw new IllegalArgumentException("unknown teleporterId " + id);
                        }
                        teleporterProgress.unlock(player, id);
                    }
                }
                case RUN_CONSOLE_COMMAND -> Bukkit.dispatchCommand(Bukkit.getConsoleSender(),
                        text(values, "command", player, areaId, objectId, questId, stageId).replaceFirst("^/", ""));
                case RUN_PLAYER_COMMAND -> player.performCommand(
                        text(values, "command", player, areaId, objectId, questId, stageId).replaceFirst("^/", ""));
            }
            debug("executed " + action.type() + " player=" + player.getName()
                    + " source=" + (objectId == null ? areaId : objectId));
        } catch (RuntimeException ex) {
            plugin.getLogger().warning("[QuestActions] Skipped " + action.type() + " at "
                    + (objectId == null ? areaId : objectId)
                    + ": " + ex.getMessage());
        }
    }

    public boolean startQuest(Player player, String questId) {
        QuestDefinition definition = questId == null ? null : quests.def(questId);
        if (definition == null) return false;
        QuestAvailability availability = quests.accept(player, questId);
        if (!availability.available()) return false;
        player.sendMessage("§aQuest started: §f" + definition.title());
        debug("auto-started quest=" + questId + " player=" + player.getName());
        return true;
    }

    private String text(Map<String, Object> values, String key, Player player, String areaId, String objectId,
                        String questId, String stageId) {
        return string(values, key, "")
                .replace("{player}", player.getName())
                .replace("{areaId}", areaId == null ? "" : areaId)
                .replace("{objectId}", objectId == null ? "" : objectId)
                .replace("{questId}", questId == null ? "" : questId)
                .replace("{stageId}", stageId == null ? "" : stageId);
    }

    private void giveItem(Player player, org.bukkit.inventory.ItemStack item) {
        if (item == null || item.getType().isAir() || item.getType() == org.bukkit.Material.BARRIER) {
            throw new IllegalArgumentException("item template or quest item could not be created");
        }
        int remaining = item.getAmount();
        int maxStack = Math.max(1, item.getMaxStackSize());
        while (remaining > 0) {
            org.bukkit.inventory.ItemStack stack = item.clone();
            stack.setAmount(Math.min(maxStack, remaining));
            remaining -= stack.getAmount();
            player.getInventory().addItem(stack).values().forEach(leftover ->
                    player.getWorld().dropItemNaturally(player.getLocation(), leftover));
        }
        quests.refreshItemObjectives(player);
    }

    private String findActiveQuest(Player player, String objectiveId) {
        for (QuestDefinition definition : quests.allDefs()) {
            if (!quests.isActive(player.getUniqueId(), definition.id())) continue;
            if (quests.isObjectiveInCurrentStage(player.getUniqueId(), definition.id(), objectiveId)) {
                return definition.id();
            }
        }
        return null;
    }

    private String string(Map<String, Object> values, String key, String fallback) {
        Object value = values.get(key);
        return value == null ? fallback : String.valueOf(value);
    }

    private int integer(Map<String, Object> values, String key, int fallback) {
        Object value = values.get(key);
        if (value instanceof Number number) return number.intValue();
        try {
            return value == null ? fallback : Integer.parseInt(String.valueOf(value));
        } catch (NumberFormatException ex) {
            return fallback;
        }
    }

    private Double decimal(Map<String, Object> values, String key, double fallback) {
        Object value = values.get(key);
        if (value instanceof Number number) return number.doubleValue();
        try {
            return value == null ? fallback : Double.parseDouble(String.valueOf(value));
        } catch (NumberFormatException ex) {
            return fallback;
        }
    }

    private void debug(String message) {
        if (plugin.getConfig().getBoolean("debug.questActions", false)) {
            plugin.getLogger().info("[QuestActions] " + message);
        }
    }
}
