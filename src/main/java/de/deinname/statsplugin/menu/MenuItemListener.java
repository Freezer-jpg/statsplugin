package de.deinname.statsplugin.menu;

import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.inventory.*;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;

public final class MenuItemListener implements Listener {

    private final MenuItemService menuItemService;
    private final StatsMenuGui menuGui;

    public MenuItemListener(MenuItemService menuItemService, StatsMenuGui menuGui) {
        this.menuItemService = menuItemService;
        this.menuGui = menuGui;
    }

    // Open menu via left/right click (air/block)
    @EventHandler(priority = EventPriority.HIGHEST)
    public void onInteract(PlayerInteractEvent event) {
        Action a = event.getAction();
        if (a != Action.RIGHT_CLICK_AIR && a != Action.RIGHT_CLICK_BLOCK &&
                a != Action.LEFT_CLICK_AIR && a != Action.LEFT_CLICK_BLOCK) return;

        ItemStack item = event.getItem();
        if (!menuItemService.isMenuItem(item)) return;

        event.setCancelled(true);
        menuGui.open(event.getPlayer());
    }

    // Prevent moving menu hotbar item + open menu when clicking it in inventory
    @EventHandler(priority = EventPriority.HIGHEST)
    public void onInventoryClick(InventoryClickEvent event) {
        if (!(event.getWhoClicked() instanceof Player player)) return;

        Inventory top = event.getView().getTopInventory();
        boolean isMenuGui = top.getHolder() instanceof MenuHolder;

        ItemStack current = event.getCurrentItem();
        ItemStack cursor = event.getCursor();

        // 1) Block ANY interaction with items inside the menu GUI (can't take them out)
        if (isMenuGui && event.getRawSlot() < top.getSize()) {
            event.setCancelled(true);

            // Optional: clicks inside the menu GUI can trigger actions later
            // e.g. if (clickedSlot == 11) open profile details etc.
            return;
        }

        // 2) Block moving the MMO menu item anywhere
        if (menuItemService.isMenuItem(current) || menuItemService.isMenuItem(cursor)) {
            event.setCancelled(true);

            // If they clicked the menu item in their inventory -> open menu
            if (menuItemService.isMenuItem(current)) {
                menuGui.open(player);
            }
            return;
        }

        // 3) Block swapping with number keys into/out of slot 8
        if (event.getClick() == ClickType.NUMBER_KEY) {
            int hotbar = event.getHotbarButton();
            if (hotbar == MenuItemService.MENU_SLOT) {
                event.setCancelled(true);
                return;
            }
        }

        // 4) Block shift-clicking items INTO the menu GUI
        if (isMenuGui && event.isShiftClick()) {
            event.setCancelled(true);
        }
    }

    // Block dragging items into the menu GUI
    @EventHandler(priority = EventPriority.HIGHEST)
    public void onInventoryDrag(InventoryDragEvent event) {
        Inventory top = event.getView().getTopInventory();
        boolean isMenuGui = top.getHolder() instanceof MenuHolder;
        if (!isMenuGui) return;

        // If any dragged slot is inside the top menu inventory -> cancel
        for (int rawSlot : event.getRawSlots()) {
            if (rawSlot < top.getSize()) {
                event.setCancelled(true);
                return;
            }
        }
    }

    // Block dropping the hotbar menu item
    @EventHandler(priority = EventPriority.HIGHEST)
    public void onDrop(PlayerDropItemEvent event) {
        if (menuItemService.isMenuItem(event.getItemDrop().getItemStack())) {
            event.setCancelled(true);
        }
    }
}
