package de.deinname.statsplugin.quests.item;

import de.deinname.statsplugin.StatsManager;
import de.deinname.statsplugin.currency.CurrencyManager;
import de.deinname.statsplugin.menu.EquipmentStorage;
import de.deinname.statsplugin.mobs.mobspawnpoint.MobSpawnStore;
import de.deinname.statsplugin.quests.QuestDefinition;
import de.deinname.statsplugin.quests.QuestItemService;
import de.deinname.statsplugin.quests.QuestManager;
import de.deinname.statsplugin.quests.QuestObjectiveDefinition;
import de.deinname.statsplugin.quests.QuestStageDefinition;
import de.deinname.statsplugin.quests.area.QuestActionService;
import de.deinname.statsplugin.teleporters.TeleporterManager;
import de.deinname.statsplugin.teleporters.TeleporterProgressStorage;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public final class QuestItemObjectiveService {
    private final JavaPlugin plugin;
    private final QuestManager quests;
    private final EquipmentStorage equipment;
    private final QuestItemIdentity identity;
    private final QuestItemService questItems;
    private final QuestActionService actions;
    private final Map<String, Long> recentUses = new HashMap<>();

    public QuestItemObjectiveService(JavaPlugin plugin, QuestManager quests, EquipmentStorage equipment,
                                     StatsManager stats, CurrencyManager currency, MobSpawnStore spawnpoints,
                                     TeleporterManager teleporters, TeleporterProgressStorage teleporterProgress) {
        this.plugin = plugin;
        this.quests = quests;
        this.equipment = equipment;
        this.identity = new QuestItemIdentity(plugin);
        this.questItems = new QuestItemService(plugin);
        this.actions = new QuestActionService(plugin, quests, stats, currency,
                spawnpoints, teleporters, teleporterProgress);
    }

    public boolean useItem(Player player, ItemStack item) {
        for (QuestDefinition definition : quests.allDefs()) {
            if (!quests.isActive(player.getUniqueId(), definition.id())) continue;
            QuestStageDefinition stage = quests.currentStage(player.getUniqueId(), definition.id());
            if (stage == null) continue;
            for (QuestObjectiveDefinition objective : stage.objectives()) {
                if (objective.type() != QuestObjectiveDefinition.Type.USE_ITEM || !matches(item, objective)) continue;
                if (isDuplicateUse(player.getUniqueId(), definition.id(), objective.id())) continue;
                int before = quests.getObjectiveAmount(player.getUniqueId(), definition.id(), objective.id());
                if (before >= objective.requiredAmount()) continue;
                if (!quests.incrementObjective(player.getUniqueId(), definition.id(), objective.id(),
                        1, objective.requiredAmount())) continue;
                if (objective.consume()) consumeOne(player, item);
                runActions(player, definition.id(), stage.id(), objective.onUse());
                runCompleteActionsIfNeeded(player, definition.id(), stage.id(), objective, before);
                finish(player, definition.id());
                return true;
            }
        }
        return false;
    }

    public DeliveryResult deliver(Player player, String physicalNpcId, String logicalNpcId) {
        boolean matched = false;
        boolean progressed = false;
        int required = 0;
        int available = 0;
        String itemName = "quest items";
        for (QuestDefinition definition : quests.allDefs()) {
            if (!quests.isActive(player.getUniqueId(), definition.id())) continue;
            QuestStageDefinition stage = quests.currentStage(player.getUniqueId(), definition.id());
            if (stage == null) continue;
            for (QuestObjectiveDefinition objective : stage.objectives()) {
                if (objective.type() != QuestObjectiveDefinition.Type.DELIVER_ITEM
                        || !matchesNpc(objective.npcId(), physicalNpcId, logicalNpcId)) continue;
                int before = quests.getObjectiveAmount(player.getUniqueId(), definition.id(), objective.id());
                if (before >= objective.requiredAmount()) continue;
                matched = true;
                int count = countInventory(player, objective);
                required = objective.requiredAmount();
                available = count;
                itemName = readableItemName(objective);
                debugNpc("quest=" + definition.id() + " stage=" + stage.id()
                        + " objective=" + objective.id() + " objectiveNpc=" + objective.npcId()
                        + " physicalNpc=" + physicalNpcId + " logicalNpc=" + logicalNpcId
                        + " matched=true available=" + count + " required=" + objective.requiredAmount());
                if (count < objective.requiredAmount()) continue;
                if (objective.consume() && !removeInventory(player, objective, objective.requiredAmount())) continue;
                quests.setObjectiveAmount(player.getUniqueId(), definition.id(), objective.id(), objective.requiredAmount());
                runCompleteActionsIfNeeded(player, definition.id(), stage.id(), objective, before);
                finish(player, definition.id());
                progressed = true;
            }
        }
        return new DeliveryResult(matched, progressed, available, required, itemName);
    }

    public void refresh(Player player) {
        for (QuestDefinition definition : quests.allDefs()) {
            if (!quests.isActive(player.getUniqueId(), definition.id())) continue;
            QuestStageDefinition stage = quests.currentStage(player.getUniqueId(), definition.id());
            if (stage == null) continue;
            boolean relevant = false;
            for (QuestObjectiveDefinition objective : stage.objectives()) {
                int actual;
                if (objective.type() == QuestObjectiveDefinition.Type.HAVE_ITEM) {
                    actual = Math.min(objective.requiredAmount(), countInventory(player, objective));
                } else if (objective.type() == QuestObjectiveDefinition.Type.EQUIP_ITEM) {
                    actual = Math.min(objective.requiredAmount(), countEquipped(player, objective));
                } else {
                    continue;
                }
                relevant = true;
                int before = quests.getObjectiveAmount(player.getUniqueId(), definition.id(), objective.id());
                if (before != actual) quests.setObjectiveAmount(player.getUniqueId(), definition.id(), objective.id(), actual);
                runCompleteActionsIfNeeded(player, definition.id(), stage.id(), objective, before);
            }
            if (relevant) finish(player, definition.id());
        }
        quests.refreshVisuals(player);
    }

    public int actualCount(Player player, QuestObjectiveDefinition objective) {
        return switch (objective.type()) {
            case HAVE_ITEM -> countInventory(player, objective);
            case EQUIP_ITEM -> countEquipped(player, objective);
            default -> -1;
        };
    }

    public int countInventoryForObjective(Player player, QuestObjectiveDefinition objective) {
        return countInventory(player, objective);
    }

    private void finish(Player player, String questId) {
        quests.checkStageCompletionAndAdvance(player, questId, questItems);
        quests.saveProgress();
    }

    private void runCompleteActionsIfNeeded(Player player, String questId, String stageId,
                                            QuestObjectiveDefinition objective, int before) {
        int current = quests.getObjectiveAmount(player.getUniqueId(), questId, objective.id());
        if (before < objective.requiredAmount() && current >= objective.requiredAmount()) {
            runActions(player, questId, stageId, objective.onComplete());
        }
    }

    private void runActions(Player player, String questId, String stageId,
                            List<de.deinname.statsplugin.quests.area.QuestAreaAction> objectiveActions) {
        for (var action : objectiveActions) actions.executeItem(player, action, questId, stageId);
    }

    private int countInventory(Player player, QuestObjectiveDefinition objective) {
        int count = 0;
        for (ItemStack item : player.getInventory().getStorageContents()) {
            if (matches(item, objective)) count += item.getAmount();
        }
        ItemStack offhand = player.getInventory().getItemInOffHand();
        if (matches(offhand, objective)) count += offhand.getAmount();
        return count;
    }

    private int countEquipped(Player player, QuestObjectiveDefinition objective) {
        int count = 0;
        List<ItemStack> equipped = new ArrayList<>();
        equipped.add(player.getInventory().getItemInMainHand());
        equipped.add(player.getInventory().getItemInOffHand());
        java.util.Collections.addAll(equipped, player.getInventory().getArmorContents());
        equipped.addAll(equipment.getAll(player.getUniqueId()).values());
        for (ItemStack item : equipped) {
            if (matches(item, objective)) count += Math.max(1, item.getAmount());
        }
        return count;
    }

    private boolean matches(ItemStack item, QuestObjectiveDefinition objective) {
        return identity.matches(item, objective.templateId(), objective.questItemId());
    }

    private boolean matchesNpc(String expected, String physicalNpcId, String logicalNpcId) {
        if (expected == null || expected.isBlank()) return false;
        return expected.equalsIgnoreCase(physicalNpcId == null ? "" : physicalNpcId)
                || expected.equalsIgnoreCase(logicalNpcId == null ? "" : logicalNpcId);
    }

    private String readableItemName(QuestObjectiveDefinition objective) {
        String id = objective.questItemId() != null ? objective.questItemId() : objective.templateId();
        if (id == null || id.isBlank()) return "quest items";
        StringBuilder result = new StringBuilder();
        for (String part : id.toLowerCase(java.util.Locale.ROOT).split("_")) {
            if (part.isBlank()) continue;
            if (!result.isEmpty()) result.append(' ');
            result.append(Character.toUpperCase(part.charAt(0))).append(part.substring(1));
        }
        return result.toString();
    }

    private boolean isDuplicateUse(UUID playerId, String questId, String objectiveId) {
        long now = System.currentTimeMillis();
        String key = playerId + ":" + questId + ":" + objectiveId;
        Long previous = recentUses.put(key, now);
        return previous != null && now - previous < 250L;
    }

    private void consumeOne(Player player, ItemStack used) {
        if (used == null || used.getType().isAir()) return;
        if (used.getAmount() <= 1) used.setAmount(0);
        else used.setAmount(used.getAmount() - 1);
        player.updateInventory();
    }

    private boolean removeInventory(Player player, QuestObjectiveDefinition objective, int amount) {
        if (countInventory(player, objective) < amount) return false;
        int remaining = amount;
        for (int slot = 0; slot < player.getInventory().getSize() && remaining > 0; slot++) {
            ItemStack item = player.getInventory().getItem(slot);
            if (!matches(item, objective)) continue;
            int take = Math.min(item.getAmount(), remaining);
            item.setAmount(item.getAmount() - take);
            remaining -= take;
            player.getInventory().setItem(slot, item.getAmount() <= 0 ? null : item);
        }
        return remaining == 0;
    }

    private void debugNpc(String message) {
        if (plugin.getConfig().getBoolean("debug.questNpcInteraction", false)) {
            plugin.getLogger().info("[QuestNpcInteraction] " + message);
        }
    }

    public record DeliveryResult(boolean matched, boolean progressed, int available, int required, String itemName) {
        public boolean hasEnoughItems() {
            return matched && available >= required;
        }
    }
}
