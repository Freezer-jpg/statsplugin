package de.deinname.statsplugin.quests;

import de.deinname.statsplugin.combat.LastHitTracker;
import de.deinname.statsplugin.mobs.CustomMobManager;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.Random;

public final class QuestDropListener implements Listener {

    private final JavaPlugin plugin;
    private final QuestManager quests;
    private final CustomMobManager mobs;
    private final Random rnd = new Random();
    private final LastHitTracker lastHitTracker;
    private final QuestItemService questItems;


    public QuestDropListener(JavaPlugin plugin, QuestManager quests, CustomMobManager mobs, LastHitTracker lastHitTracker) {
        this.plugin = plugin;
        this.quests = quests;
        this.mobs = mobs;
        this.lastHitTracker = lastHitTracker;
        this.questItems = new QuestItemService(plugin);
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void clearWildBoarVanillaDrops(EntityDeathEvent event) {
        String mobId = event.getEntity().getPersistentDataContainer().get(mobs.keyId(), PersistentDataType.STRING);
        if ("wild_boar".equalsIgnoreCase(mobId) || "baby_wild_boar".equalsIgnoreCase(mobId)) {
            event.getDrops().clear();
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onDeath(EntityDeathEvent e) {
        LivingEntity dead = e.getEntity();
        Player killer = dead.getKiller();
        if (killer == null) {
            killer = lastHitTracker.resolve(dead, plugin, 10_000); // 10s window
        }
        if (killer == null) return;


        String mobId = dead.getPersistentDataContainer().get(mobs.keyId(), PersistentDataType.STRING);
        String entityType = dead.getType().name();
        debug("killed mobId=" + mobId + ", entityType=" + entityType + ", player=" + killer.getName());

        incrementKillObjectives(killer, mobId, entityType);
        handleConfiguredDrops(killer, mobId, entityType);
        for (QuestDefinition definition : quests.allDefs()) {
            if (!quests.isActive(killer.getUniqueId(), definition.id())) continue;
            if (quests.advanceStageIfComplete(killer, definition.id(), questItems)) {
                debug("stage advanced after mob death quest=" + definition.id());
            }
        }
    }

    private void incrementKillObjectives(Player player, String mobId, String entityType) {
        for (QuestDefinition def : quests.allDefs()) {
            if (!quests.isActive(player.getUniqueId(), def.id())) continue;
            debug("checking active quest=" + def.id());
            for (QuestObjectiveDefinition objective : quests.currentObjectives(player.getUniqueId(), def.id())) {
                if (objective.type() == QuestObjectiveDefinition.Type.KILL_MOB && !objective.matchesMob(mobId)) continue;
                if (objective.type() == QuestObjectiveDefinition.Type.KILL_ENTITY && !objective.matchesEntityType(entityType)) continue;
                if (objective.type() != QuestObjectiveDefinition.Type.KILL_MOB
                        && objective.type() != QuestObjectiveDefinition.Type.KILL_ENTITY) continue;
                quests.incrementObjective(player.getUniqueId(), def.id(), objective.id(), 1, objective.requiredAmount());
            }
        }
    }

    private void handleConfiguredDrops(Player player, String mobId, String entityType) {
        for (QuestItemDropDefinition drop : quests.itemDrops()) {
            if (!drop.matchesMob(mobId) && !drop.matchesEntityType(entityType)) {
                debug("drop " + drop.questItemId() + " skipped: mobId/entityType mismatch");
                continue;
            }
            if (drop.onlyIfQuestActive()
                    && (drop.relatedQuest() == null
                    || !quests.isActive(player.getUniqueId(), drop.relatedQuest()))) {
                debug("drop " + drop.questItemId() + " skipped: quest not active");
                continue;
            }

            QuestDefinition def = drop.relatedQuest() == null ? null : quests.def(drop.relatedQuest());
            QuestObjectiveDefinition objective = findObjective(player, def, drop.objectiveId(), drop.questItemId());
            if (drop.relatedQuest() != null && def == null) {
                debug("drop " + drop.questItemId() + " skipped: relatedQuest missing");
                continue;
            }
            if (drop.relatedQuest() != null && objective == null) {
                debug("drop " + drop.questItemId() + " skipped: objective missing");
                continue;
            }
            if (objective != null && questItems.countQuestItems(player, drop.questItemId()) >= objective.requiredAmount()) {
                debug("drop " + drop.questItemId() + " skipped: objective complete");
                continue;
            }

            double roll = rnd.nextDouble() * 100.0;
            if (roll > drop.chance()) {
                debug("drop " + drop.questItemId() + " skipped: roll=" + roll + " chance=" + drop.chance());
                continue;
            }

            ItemStack item = questItems.createQuestItem(drop.questItemId());
            var leftovers = player.getInventory().addItem(item);
            if (!leftovers.isEmpty()) {
                leftovers.values().forEach(leftover -> player.getWorld().dropItemNaturally(player.getLocation(), leftover));
                debug("drop " + drop.questItemId() + " dropped at player location because inventory was full");
                continue;
            }

            debug("drop " + drop.questItemId() + " added to inventory");

            if (drop.relatedQuest() != null && objective != null) {
                int amount = questItems.countQuestItems(player, drop.questItemId());
                quests.setObjectiveAmount(
                        player.getUniqueId(),
                        drop.relatedQuest(),
                        objective.id(),
                        Math.min(objective.requiredAmount(), amount)
                );
            }
        }
    }

    private QuestObjectiveDefinition findObjective(Player player, QuestDefinition def, String objectiveId, String questItemId) {
        if (def == null) return null;
        for (QuestObjectiveDefinition objective : quests.currentObjectives(player.getUniqueId(), def.id())) {
            if (objectiveId != null && objective.id().equalsIgnoreCase(objectiveId)) return objective;
            if (objective.type() == QuestObjectiveDefinition.Type.COLLECT_ITEM && objective.matchesQuestItem(questItemId)) return objective;
        }
        return null;
    }

    private void debug(String message) {
        if (!plugin.getConfig().getBoolean("debug.quests", false)) return;
        plugin.getLogger().info("[QuestDrops] " + message);
    }
}
