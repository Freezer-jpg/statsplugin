package de.deinname.statsplugin.lootbag;

import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryAction;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;

import java.util.Map;

public final class LootBagListener implements Listener {

    private final LootBagManager lootBagManager;
    private final de.deinname.statsplugin.quests.integration.QuestIntegrationService quests;

    public LootBagListener(LootBagManager lootBagManager) {
        this(lootBagManager, null);
    }

    public LootBagListener(LootBagManager lootBagManager,
                           de.deinname.statsplugin.quests.integration.QuestIntegrationService quests) {
        this.lootBagManager = lootBagManager;
        this.quests = quests;
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onUse(PlayerInteractEvent event) {
        Action action = event.getAction();
        if (action != Action.RIGHT_CLICK_AIR && action != Action.RIGHT_CLICK_BLOCK) {
            return;
        }
        if (event.getHand() == null) {
            return;
        }

        ItemStack item = event.getItem();
        if (!lootBagManager.isLootBag(item)) {
            return;
        }

        event.setUseInteractedBlock(org.bukkit.event.Event.Result.DENY);
        event.setUseItemInHand(org.bukkit.event.Event.Result.DENY);
        event.setCancelled(true);
        String bagId = lootBagManager.getBagId(item);
        if (lootBagManager.openBag(event.getPlayer(), event.getHand(), item)
                && quests != null && bagId != null) {
            quests.lootbagOpened(event.getPlayer(), bagId);
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onInventoryClick(InventoryClickEvent event) {
        if (!(event.getView().getTopInventory().getHolder() instanceof LootBagHolder)) {
            return;
        }

        int topSize = event.getView().getTopInventory().getSize();

        if (event.getAction() == InventoryAction.COLLECT_TO_CURSOR) {
            event.setCancelled(true);
            return;
        }

        if (event.getRawSlot() < topSize) {
            if (event.getClick() == ClickType.NUMBER_KEY) {
                event.setCancelled(true);
                return;
            }

            ItemStack cursor = event.getCursor();
            if (cursor != null && cursor.getType() != Material.AIR) {
                event.setCancelled(true);
                return;
            }

            InventoryAction action = event.getAction();
            if (action == InventoryAction.SWAP_WITH_CURSOR
                    || action == InventoryAction.HOTBAR_SWAP
                    || action == InventoryAction.HOTBAR_MOVE_AND_READD
                    || action == InventoryAction.PLACE_ALL
                    || action == InventoryAction.PLACE_ONE
                    || action == InventoryAction.PLACE_SOME) {
                event.setCancelled(true);
            }
            return;
        }

        if (event.isShiftClick()) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onInventoryDrag(InventoryDragEvent event) {
        if (!(event.getView().getTopInventory().getHolder() instanceof LootBagHolder)) {
            return;
        }

        int topSize = event.getView().getTopInventory().getSize();
        for (int rawSlot : event.getRawSlots()) {
            if (rawSlot < topSize) {
                event.setCancelled(true);
                return;
            }
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onInventoryClose(InventoryCloseEvent event) {
        if (!(event.getInventory().getHolder() instanceof LootBagHolder)) {
            return;
        }
        if (!(event.getPlayer() instanceof Player player)) {
            return;
        }

        Inventory top = event.getInventory();
        for (ItemStack item : top.getContents()) {
            if (item == null || item.getType().isAir()) {
                continue;
            }

            Map<Integer, ItemStack> rest = player.getInventory().addItem(item.clone());
            for (ItemStack leftover : rest.values()) {
                player.getWorld().dropItemNaturally(player.getLocation(), leftover);
            }
        }

        top.clear();
    }
}
