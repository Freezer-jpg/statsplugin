package de.deinname.statsplugin.quests.gui;

import de.deinname.statsplugin.quests.QuestRewardService;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;

public final class RewardGuiListener implements Listener {

    private final QuestRewardService rewardService;
    private final QuestsGui questsGui;
    private final RewardGui rewardGui;

    public RewardGuiListener(QuestRewardService rewardService, QuestsGui questsGui, RewardGui rewardGui) {
        this.rewardService = rewardService;
        this.questsGui = questsGui;
        this.rewardGui = rewardGui;
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onClick(InventoryClickEvent event) {
        if (!(event.getWhoClicked() instanceof Player player)) return;
        if (!(event.getView().getTopInventory().getHolder() instanceof RewardHolder holder)) return;

        event.setCancelled(true);
        if (event.getRawSlot() == RewardGui.BACK_SLOT) {
            questsGui.open(player);
            return;
        }
        for (int index = 0; index < RewardGui.CHOICE_REWARD_SLOTS.length; index++) {
            if (event.getRawSlot() == RewardGui.CHOICE_REWARD_SLOTS[index]
                    && event.getCurrentItem() != null
                    && !event.getCurrentItem().getType().isAir()
                    && event.getCurrentItem().getType() != org.bukkit.Material.BLACK_STAINED_GLASS_PANE) {
                holder.setSelectedChoice(index);
                rewardService.logChoiceSelection(player, holder.questId(), index);
                rewardGui.open(player, holder.questId(), index);
                return;
            }
        }
        if (event.getRawSlot() != RewardGui.CLAIM_SLOT) return;

        QuestRewardService.ClaimResult result = rewardService.claim(player, holder.questId(), holder.selectedChoice());
        if (!result.success()) {
            player.sendMessage("§c" + result.error());
            return;
        }

        player.closeInventory();
        player.sendMessage("§aQuest completed: §f" + result.questName());
        player.sendMessage("§aRewards: §f" + (result.rewards().isEmpty() ? "None" : String.join(", ", result.rewards())));
    }
}
