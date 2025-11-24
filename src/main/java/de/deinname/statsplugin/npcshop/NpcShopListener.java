package de.deinname.statsplugin.npcshop;

import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Villager;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.persistence.PersistentDataType;

public final class NpcShopListener implements Listener {

    private final NpcShopManager manager;

    public NpcShopListener(NpcShopManager manager) {
        this.manager = manager;
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onNpcRightClick(PlayerInteractEntityEvent e) {
        Player p = e.getPlayer();
        Entity ent = e.getRightClicked();

        if (!(ent instanceof Villager v)) return;

        String shopId = v.getPersistentDataContainer().get(manager.KEY_SHOP_ID, PersistentDataType.STRING);
        if (shopId == null || shopId.isBlank()) return;

        var shop = manager.repo().getShop(shopId);
        if (shop == null) {
            p.sendMessage("§cThis shop is not configured.");
            return;
        }

        e.setCancelled(true);
        manager.gui().open(p, shop);
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onInvClick(InventoryClickEvent e) {
        if (!(e.getWhoClicked() instanceof Player p)) return;

        String title = e.getView().getTitle();
        if (manager.gui().isShopTitle(title)) {
            e.setCancelled(true);
            manager.gui().handleClick(p, e.getCurrentItem());
            return;
        }

        if (manager.buybackGui().isTitle(title)) {
            e.setCancelled(true);
            manager.buybackGui().handleClick(p, e.getCurrentItem());
        }
    }
}
