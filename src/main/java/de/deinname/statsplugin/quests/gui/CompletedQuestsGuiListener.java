package de.deinname.statsplugin.quests.gui;

import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;

public final class CompletedQuestsGuiListener implements Listener {

    private final QuestsGui questsGui;

    public CompletedQuestsGuiListener(QuestsGui questsGui) {
        this.questsGui = questsGui;
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onClick(InventoryClickEvent e) {
        if (!(e.getWhoClicked() instanceof Player p)) return;
        if (!(e.getView().getTopInventory().getHolder() instanceof CompletedQuestsHolder)) return;

        e.setCancelled(true);

        if (e.getRawSlot() == 49) {
            questsGui.open(p);
        }
    }
}
