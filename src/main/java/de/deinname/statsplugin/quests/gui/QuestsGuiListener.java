package de.deinname.statsplugin.quests.gui;

import de.deinname.statsplugin.quests.QuestManager;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;

public final class QuestsGuiListener implements Listener {
    private final QuestManager quests;
    private final QuestsGui questsGui;
    private final CompletedQuestsGui completedGui;
    private final QuestGuiKeys keys;
    private final JavaPlugin plugin;
    private final RewardGui rewardGui;

    public QuestsGuiListener(JavaPlugin plugin, QuestManager quests, QuestsGui questsGui,
                             CompletedQuestsGui completedGui, QuestGuiKeys keys, RewardGui rewardGui) {
        this.plugin = plugin;
        this.quests = quests;
        this.questsGui = questsGui;
        this.completedGui = completedGui;
        this.keys = keys;
        this.rewardGui = rewardGui;
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onClick(InventoryClickEvent event) {
        if (!(event.getWhoClicked() instanceof Player player)) return;
        if (!(event.getView().getTopInventory().getHolder() instanceof QuestsHolder)) return;
        event.setCancelled(true);

        int slot = event.getRawSlot();
        if (slot < 0 || slot >= event.getView().getTopInventory().getSize()) return;
        if (slot == QuestsGui.BACK_BUTTON_SLOT) {
            player.closeInventory();
            player.performCommand("menu");
            return;
        }
        if (slot == QuestsGui.COMPLETED_BUTTON_SLOT) {
            completedGui.open(player);
            return;
        }

        ItemStack clicked = event.getCurrentItem();
        if (clicked == null || !clicked.hasItemMeta()) return;
        String questId = clicked.getItemMeta().getPersistentDataContainer()
                .get(keys.questIdKey, PersistentDataType.STRING);
        if (questId == null || questId.isBlank() || !quests.hasQuest(player.getUniqueId(), questId)
                || quests.isCompleted(player.getUniqueId(), questId)) return;

        if (quests.isReadyToClaim(player.getUniqueId(), questId)) {
            rewardGui.open(player, questId);
            return;
        }
        if (quests.isTracked(player.getUniqueId(), questId)) {
            quests.untrack(player.getUniqueId(), questId);
            player.sendMessage("§7Quest untracked.");
            debug("quest untracked quest=" + questId + " player=" + player.getName());
        } else if (quests.track(player.getUniqueId(), questId)) {
            player.sendMessage("§aQuest tracked.");
            debug("quest tracked quest=" + questId + " player=" + player.getName());
        } else {
            player.sendMessage("§cYou can only track up to 3 quests.");
        }
        questsGui.open(player);
    }

    private void debug(String message) {
        if (plugin.getConfig().getBoolean("debug.quests", false)) {
            plugin.getLogger().info("[Quests] " + message);
        }
    }
}
