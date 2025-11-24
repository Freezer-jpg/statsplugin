package de.deinname.statsplugin.quests.gui;

import de.deinname.statsplugin.quests.QuestDefinition;
import de.deinname.statsplugin.quests.QuestManager;
import de.deinname.statsplugin.quests.QuestRewardDefinition;
import de.deinname.statsplugin.quests.QuestRewardService;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.ArrayList;
import java.util.List;

public final class RewardGui {

    public static final int BACK_SLOT = 45;
    public static final int CLAIM_SLOT = 49;
    private static final int[] ITEM_REWARD_SLOTS = {28, 30, 32, 34};
    public static final int[] CHOICE_REWARD_SLOTS = {37, 38, 39, 40, 41};

    private final JavaPlugin plugin;
    private final QuestManager quests;
    private final QuestRewardService rewardService;

    public RewardGui(JavaPlugin plugin, QuestManager quests, QuestRewardService rewardService) {
        this.plugin = plugin;
        this.quests = quests;
        this.rewardService = rewardService;
    }

    public void open(Player player, String questId) {
        open(player, questId, -1);
    }

    public void open(Player player, String questId, int selectedChoice) {
        QuestDefinition definition = quests.def(questId);
        if (definition == null) return;

        Inventory inventory = Bukkit.createInventory(new RewardHolder(questId, selectedChoice), 54, "§8Quest Rewards");
        QuestRewardDefinition rewards = definition.rewards();

        ItemStack filler = filler();
        for (int slot = 0; slot < inventory.getSize(); slot++) {
            inventory.setItem(slot, filler);
        }

        inventory.setItem(4, questInfo(definition));
        inventory.setItem(11, infoItem(Material.EXPERIENCE_BOTTLE, "§aXP Reward",
                rewards.xp() > 0 ? List.of("§f" + rewards.xp() + " XP") : List.of("§7None")));
        inventory.setItem(15, infoItem(Material.GOLD_NUGGET, "§6Currency Reward", currencyLore(rewards)));

        List<ItemStack> previews = rewardService.previewItems(questId);
        for (int index = 0; index < Math.min(previews.size(), ITEM_REWARD_SLOTS.length); index++) {
            inventory.setItem(ITEM_REWARD_SLOTS[index], previews.get(index).clone());
        }
        List<ItemStack> choicePreviews = rewardService.choicePreviewItems(questId, selectedChoice);
        for (int index = 0; index < Math.min(choicePreviews.size(), CHOICE_REWARD_SLOTS.length); index++) {
            inventory.setItem(CHOICE_REWARD_SLOTS[index], choicePreviews.get(index).clone());
        }
        if (!rewards.teleporters().isEmpty()) {
            List<String> teleporterLore = new ArrayList<>();
            for (QuestRewardDefinition.TeleporterReward reward : rewards.teleporters()) {
                teleporterLore.add("§b" + (reward.display() == null || reward.display().isBlank()
                        ? reward.teleporterId() : reward.display()));
            }
            inventory.setItem(24, infoItem(Material.ENDER_PEARL, "§bTeleporter Unlocks", teleporterLore));
        }

        List<String> claimLore = new ArrayList<>(rewardService.claimButtonLore(questId));
        if (previews.size() > ITEM_REWARD_SLOTS.length) {
            claimLore.add(claimLore.size() - 2,
                    "§7+" + (previews.size() - ITEM_REWARD_SLOTS.length) + " more item rewards");
        }
        if (!choicePreviews.isEmpty()) {
            claimLore.add(claimLore.size() - 2,
                    selectedChoice >= 0 ? "§aChoice reward selected" : "§cChoose a reward first");
        }

        inventory.setItem(BACK_SLOT, infoItem(Material.ARROW, "§cCancel / Back",
                List.of("§7Return to the quest menu.", "", "§eClick")));
        inventory.setItem(CLAIM_SLOT, infoItem(Material.LIME_DYE, "§aClaim Rewards",
                claimLore));
        player.openInventory(inventory);
        debug("reward GUI opened quest=" + questId + " player=" + player.getName());
    }

    private ItemStack questInfo(QuestDefinition definition) {
        List<String> lore = new ArrayList<>();
        if (definition.description() != null && !definition.description().isBlank()) {
            lore.add("§7" + definition.description());
            lore.add("");
        }
        lore.add("§aStatus: §fReady to claim");
        return infoItem(Material.BOOK, "§e" + definition.title(), lore);
    }

    private ItemStack infoItem(Material material, String name, List<String> lore) {
        ItemStack item = new ItemStack(material);
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            meta.setDisplayName(name);
            meta.setLore(lore);
            item.setItemMeta(meta);
        }
        return item;
    }

    private List<String> currencyLore(QuestRewardDefinition rewards) {
        return rewards.totalBronze() <= 0
                ? List.of("§7None")
                : List.of(rewardService.formatCurrency(rewards.totalBronze()));
    }

    private ItemStack filler() {
        return infoItem(Material.BLACK_STAINED_GLASS_PANE, " ", List.of());
    }

    private void debug(String message) {
        if (plugin.getConfig().getBoolean("debug.quests", false)) {
            plugin.getLogger().info("[Quests] " + message);
        }
    }
}
