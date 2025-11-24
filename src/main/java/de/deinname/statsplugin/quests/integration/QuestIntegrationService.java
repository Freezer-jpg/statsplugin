package de.deinname.statsplugin.quests.integration;

import de.deinname.statsplugin.lootbag.LootBagManager;
import de.deinname.statsplugin.npcshop.NpcShopManager;
import de.deinname.statsplugin.quests.QuestDefinition;
import de.deinname.statsplugin.quests.QuestItemService;
import de.deinname.statsplugin.quests.QuestManager;
import de.deinname.statsplugin.quests.QuestObjectiveDefinition;
import de.deinname.statsplugin.quests.QuestStageDefinition;
import de.deinname.statsplugin.teleporters.TeleporterManager;
import de.deinname.statsplugin.teleporters.TeleporterAccessService;
import de.deinname.statsplugin.teleporters.TeleporterProgressStorage;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.List;

public final class QuestIntegrationService {
    private final JavaPlugin plugin;
    private final QuestManager quests;
    private final QuestItemService questItems;
    private final LootBagManager lootbags;
    private final NpcShopManager shops;
    private final TeleporterManager teleporters;
    private final TeleporterProgressStorage teleporterProgress;
    private TeleporterAccessService teleporterAccess;

    public QuestIntegrationService(JavaPlugin plugin, QuestManager quests, LootBagManager lootbags,
                                   NpcShopManager shops, TeleporterManager teleporters,
                                   TeleporterProgressStorage teleporterProgress) {
        this.plugin = plugin;
        this.quests = quests;
        this.questItems = new QuestItemService(plugin);
        this.lootbags = lootbags;
        this.shops = shops;
        this.teleporters = teleporters;
        this.teleporterProgress = teleporterProgress;
    }

    public void lootbagOpened(Player player, String lootbagId) {
        progress(player, QuestObjectiveDefinition.Type.OPEN_LOOTBAG, 1,
                objective -> equals(objective.lootbagId(), lootbagId), "questLootbags",
                "lootbag=" + lootbagId);
    }

    public void recipeCrafted(Player player, String recipeId, int crafts) {
        progress(player, QuestObjectiveDefinition.Type.CRAFT_RECIPE, Math.max(1, crafts),
                objective -> equals(objective.recipeId(), recipeId), "questRecipes",
                "recipe=" + recipeId + " crafts=" + crafts);
    }

    public void shopOpened(Player player, String shopId) {
        progress(player, QuestObjectiveDefinition.Type.OPEN_SHOP, 1,
                objective -> equals(objective.shopId(), shopId), "questShops",
                "shop=" + shopId + " opened");
    }

    public void shopTransaction(Player player, String shopId, String templateId, Material material,
                                int amount, boolean purchase) {
        QuestObjectiveDefinition.Type type = purchase
                ? QuestObjectiveDefinition.Type.BUY_FROM_SHOP
                : QuestObjectiveDefinition.Type.SELL_TO_SHOP;
        progress(player, type, Math.max(1, amount), objective ->
                        equals(objective.shopId(), shopId)
                                && (objective.templateId() != null
                                ? equals(objective.templateId(), templateId)
                                : templateId == null && materialMatches(objective.item(), material)),
                "questShops", "shop=" + shopId + " mode=" + (purchase ? "BUY" : "SELL")
                        + " template=" + templateId + " material=" + material + " amount=" + amount);
    }

    public void teleporterUnlocked(Player player, String teleporterId) {
        progress(player, QuestObjectiveDefinition.Type.UNLOCK_TELEPORTER, 1,
                objective -> equals(objective.teleporterId(), teleporterId), "questTeleporters",
                "teleporter=" + teleporterId + " unlocked");
    }

    public void teleporterUsed(Player player, String teleporterId) {
        progress(player, QuestObjectiveDefinition.Type.USE_TELEPORTER, 1,
                objective -> equals(objective.teleporterId(), teleporterId), "questTeleporters",
                "teleporter=" + teleporterId + " used");
    }

    public void resourceMined(Player player, String resourceId, Material block) {
        progress(player, QuestObjectiveDefinition.Type.MINE_RESOURCE, 1,
                objective -> equals(objective.resourceId(), resourceId), "questMining",
                "resource=" + resourceId + " block=" + block);
        progress(player, QuestObjectiveDefinition.Type.MINE_BLOCK, 1,
                objective -> objective.blocks().stream().anyMatch(value ->
                        block != null && value.equalsIgnoreCase(block.name())), "questMining",
                "block=" + block);
    }

    public void resourceForaged(Player player, String resourceId, Material block) {
        progress(player, QuestObjectiveDefinition.Type.FORAGE_RESOURCE, 1,
                objective -> equals(objective.resourceId(), resourceId), "questForaging",
                "resource=" + resourceId + " block=" + block);
        progress(player, QuestObjectiveDefinition.Type.FORAGE_BLOCK, 1,
                objective -> equals(objective.resourceId(), resourceId), "questForaging",
                "resource=" + resourceId + " block=" + block);
        progress(player, QuestObjectiveDefinition.Type.CHOP_TREE, 1,
                objective -> equals(objective.resourceId(), resourceId), "questForaging",
                "resource=" + resourceId + " block=" + block);
        progress(player, QuestObjectiveDefinition.Type.CHOP_LOG, 1,
                objective -> equals(objective.resourceId(), resourceId), "questForaging",
                "resource=" + resourceId + " block=" + block);
    }

    public void setTeleporterAccess(TeleporterAccessService teleporterAccess) {
        this.teleporterAccess = teleporterAccess;
    }

    public void refreshPersistentObjectives(Player player) {
        for (QuestDefinition definition : quests.allDefs()) {
            if (!quests.isActive(player.getUniqueId(), definition.id())) continue;
            QuestStageDefinition stage = quests.currentStage(player.getUniqueId(), definition.id());
            if (stage == null) continue;
            boolean changed = false;
            for (QuestObjectiveDefinition objective : stage.objectives()) {
                if (objective.type() != QuestObjectiveDefinition.Type.UNLOCK_TELEPORTER
                        || objective.teleporterId() == null
                        || !teleporterProgress.isUnlocked(player, objective.teleporterId())) continue;
                int before = quests.getObjectiveAmount(player.getUniqueId(), definition.id(), objective.id());
                if (before >= objective.requiredAmount()) continue;
                quests.setObjectiveAmount(player.getUniqueId(), definition.id(), objective.id(),
                        objective.requiredAmount());
                changed = true;
                debug("questTeleporters", "auto-completed already unlocked player=" + player.getName()
                        + " quest=" + definition.id() + " stage=" + stage.id()
                        + " teleporter=" + objective.teleporterId());
            }
            if (changed) {
                quests.checkStageCompletionAndAdvance(player, definition.id(), questItems);
                quests.saveProgress();
            }
        }
    }

    public boolean giveLootbag(Player player, String lootbagId, int amount) {
        if (lootbags == null || !lootbags.hasBag(lootbagId)) return false;
        List<ItemStack> stacks = lootbags.createBagStacks(lootbagId, Math.max(1, amount));
        if (stacks.isEmpty()) return false;
        for (ItemStack stack : stacks) {
            player.getInventory().addItem(stack).values().forEach(leftover ->
                    player.getWorld().dropItemNaturally(player.getLocation(), leftover));
        }
        return true;
    }

    public boolean openShop(Player player, String shopId) {
        if (shops == null) return false;
        var shop = shops.repo().getShop(shopId);
        if (shop == null) return false;
        shops.gui().open(player, shop);
        return true;
    }

    public boolean unlockTeleporter(Player player, String teleporterId) {
        if (teleporterAccess != null) {
            return teleporterAccess.unlock(player, teleporterId, TeleporterAccessService.Method.QUEST).success();
        }
        return teleporterProgress != null && teleporterProgress.isUnlocked(player, teleporterId);
    }

    public boolean hasLootbag(String id) {
        return lootbags != null && lootbags.hasBag(id);
    }

    public boolean hasRecipe(String id, de.deinname.statsplugin.crafting.TemplateRecipeManager recipes) {
        return recipes != null && recipes.get(id) != null;
    }

    public boolean hasShop(String id) {
        return shops != null && shops.repo().getShop(id) != null;
    }

    public boolean hasTeleporter(String id) {
        return teleporters != null && teleporters.getById(id).isPresent();
    }

    private void progress(Player player, QuestObjectiveDefinition.Type type, int amount,
                          java.util.function.Predicate<QuestObjectiveDefinition> matcher,
                          String debugKey, String context) {
        debug(debugKey, "event player=" + player.getName() + " " + context);
        for (QuestDefinition definition : quests.allDefs()) {
            if (!quests.isActive(player.getUniqueId(), definition.id())) continue;
            QuestStageDefinition stage = quests.currentStage(player.getUniqueId(), definition.id());
            if (stage == null) continue;
            for (QuestObjectiveDefinition objective : stage.objectives()) {
                if (objective.type() != type || !matcher.test(objective)) continue;
                int before = quests.getObjectiveAmount(player.getUniqueId(), definition.id(), objective.id());
                if (before >= objective.requiredAmount()) continue;
                if (quests.incrementObjective(player.getUniqueId(), definition.id(), objective.id(),
                        amount, objective.requiredAmount())) {
                    debug(debugKey, "progress quest=" + definition.id() + " stage=" + stage.id()
                            + " objective=" + objective.id() + " amount=" + amount);
                    quests.checkStageCompletionAndAdvance(player, definition.id(), questItems);
                    quests.saveProgress();
                }
            }
        }
    }

    private boolean materialMatches(String configured, Material actual) {
        return configured != null && actual != null
                && Material.matchMaterial(configured) == actual;
    }

    private boolean equals(String first, String second) {
        return first != null && second != null && first.equalsIgnoreCase(second);
    }

    private void debug(String key, String message) {
        if (plugin.getConfig().getBoolean("debug." + key, false)) {
            plugin.getLogger().info("[QuestIntegration] " + message);
        }
    }
}
