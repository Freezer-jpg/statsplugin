package de.deinname.statsplugin.teleporters;

import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.player.PlayerInteractEvent;

public final class TeleporterUnlockListener implements Listener {
    private final TeleporterManager teleporters;
    private final TeleporterAccessService access;

    public TeleporterUnlockListener(TeleporterManager teleporters, TeleporterAccessService access) {
        this.teleporters = teleporters;
        this.access = access;
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onInteract(PlayerInteractEvent event) {
        if (event.getAction() != Action.RIGHT_CLICK_BLOCK || event.getClickedBlock() == null) return;
        TeleporterPoint point = teleporters.getByBlock(event.getClickedBlock()).orElse(null);
        if (point == null) return;

        event.setCancelled(true);
        Player player = event.getPlayer();
        TeleporterAccessService.Method method =
                point.unlockMode() == TeleporterPoint.UnlockMode.AUTO_DISCOVER
                        ? TeleporterAccessService.Method.AUTO_DISCOVER
                        : TeleporterAccessService.Method.RIGHT_CLICK;
        TeleporterAccessService.Result result = access.unlock(player, point.id(), method);
        if (!result.success()) {
            player.sendMessage("§c" + result.message());
            player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_NO, 0.8f, 1.0f);
        } else if (result.newlyUnlocked()) {
            player.sendMessage("§aTeleporter unlocked: §e" + point.name());
            player.playSound(player.getLocation(), Sound.BLOCK_BEACON_ACTIVATE, 0.8f, 1.4f);
        } else {
            player.sendMessage("§7Teleporter already unlocked: §e" + point.name());
            player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.6f, 1.2f);
        }
    }
}
