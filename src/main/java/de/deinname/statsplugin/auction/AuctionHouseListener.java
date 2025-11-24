package de.deinname.statsplugin.auction;

import de.deinname.statsplugin.currency.CurrencyManager;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;

public final class AuctionHouseListener implements Listener {

    private final JavaPlugin plugin;
    private final AuctionHouseGui gui;

    public AuctionHouseListener(JavaPlugin plugin, AuctionHouseGui gui) {
        this.plugin = plugin;
        this.gui = gui;
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onInvClick(InventoryClickEvent e) {
        if (!(e.getWhoClicked() instanceof Player p)) return;
        String title = e.getView().getTitle();
        if (title == null) return;

        boolean isBrowse = title.startsWith(AuctionHouseGui.TITLE_AH);
        boolean isSell = title.startsWith(AuctionHouseGui.TITLE_SELL);
        boolean isConfirm = title.startsWith(AuctionHouseGui.TITLE_CONFIRM);
        boolean isManage = title.startsWith(AuctionHouseGui.TITLE_MANAGE);
        boolean isMailbox = title.startsWith(AuctionHouseGui.TITLE_MAILBOX);
        boolean isDuration = title.startsWith(AuctionHouseGui.TITLE_DURATION);
        boolean isPrice = title.startsWith(AuctionHouseGui.TITLE_PRICE);


        if (!(isBrowse || isSell || isConfirm || isManage || isMailbox || isDuration || isPrice)) return;

        ItemStack clicked = e.getCurrentItem();

        // Sell GUI: only allow slot 13 to be edited
        if (isSell) {
            int raw = e.getRawSlot();

            // Keep state in sync with slot 13 before sign editor might close the inventory
            ItemStack cur = e.getInventory().getItem(13);
            gui.setSellItem(p, (cur == null || cur.getType() == Material.AIR) ? null : cur.clone());

            if (raw >= 27) return; // player inventory
            if (raw == 13) {
                Bukkit.getScheduler().runTask(plugin, () -> {
                    ItemStack newItem = e.getInventory().getItem(13);
                    gui.setSellItem(p, (newItem == null || newItem.getType() == Material.AIR) ? null : newItem.clone());
                });
                return; // do not cancel
            }
        }

        e.setCancelled(true);
        if (clicked == null || clicked.getType() == Material.AIR) return;

        String action = getTag(clicked, "ah_action");
        boolean right = e.isRightClick();

        if (action != null) {
            switch (action) {
                case "view_all" -> gui.openAll(p, 0);
                case "view_my" -> gui.openMy(p, 0);
                case "view_mail" -> gui.openMailbox(p, 0);

                case "sell" -> gui.openSell(p);

                case "dur:sign" -> gui.promptDurationSignFromEditor(p);
                case "pr:sign" -> gui.promptPriceSignFromEditor(p);

                case "open_duration_editor" -> gui.openDurationEditor(p);
                case "open_price_editor" -> gui.openPriceEditor(p);

// Duration adjustments
                case "dur:+1m" -> gui.adjustDuration(p, 60_000L);
                case "dur:-1m" -> gui.adjustDuration(p, -60_000L);
                case "dur:+1h" -> gui.adjustDuration(p, 3_600_000L);
                case "dur:-1h" -> gui.adjustDuration(p, -3_600_000L);
                case "dur:+1d" -> gui.adjustDuration(p, 86_400_000L);
                case "dur:-1d" -> gui.adjustDuration(p, -86_400_000L);
                case "dur:back", "dur:done" -> gui.openSell(p);

// Price adjustments (convert g/s/b to bronze using your currency system)
                case "pr:+1g" -> gui.adjustPrice(p, CurrencyManager.toBronze(1, 0, 0));
                case "pr:-1g" -> gui.adjustPrice(p, -CurrencyManager.toBronze(1, 0, 0));
                case "pr:+10g" -> gui.adjustPrice(p, CurrencyManager.toBronze(10, 0, 0));
                case "pr:-10g" -> gui.adjustPrice(p, -CurrencyManager.toBronze(10, 0, 0));

                case "pr:+1s" -> gui.adjustPrice(p, CurrencyManager.toBronze(0, 1, 0));
                case "pr:-1s" -> gui.adjustPrice(p, -CurrencyManager.toBronze(0, 1, 0));
                case "pr:+10s" -> gui.adjustPrice(p, CurrencyManager.toBronze(0, 10, 0));
                case "pr:-10s" -> gui.adjustPrice(p, -CurrencyManager.toBronze(0, 10, 0));

                case "pr:+1b" -> gui.adjustPrice(p, 1);
                case "pr:-1b" -> gui.adjustPrice(p, -1);
                case "pr:+10b" -> gui.adjustPrice(p, 10);
                case "pr:-10b" -> gui.adjustPrice(p, -10);

                case "pr:back", "pr:done" -> gui.openSell(p);



                case "toggle_sort" -> {
                    if (right) gui.resetSort(p);
                    else gui.toggleSort(p);
                }
                case "set_search" -> {
                    if (right) gui.clearSearch(p);
                    else gui.promptSearchSign(p);
                }


                case "create" -> gui.createListingFromState(p);

                case "back_to_all", "back_to_browse" -> gui.openAll(p, 0);
                case "cancel_manage" -> gui.backFromManage(p);

                case "cancel_listing" -> gui.cancelListingFromManage(p);
                case "edit_price" -> gui.promptEditPriceSign(p);

                default -> {
                    if (action.startsWith("buy:")) {
                        try {
                            long id = Long.parseLong(action.substring("buy:".length()));
                            gui.executeBuy(p, id);
                        } catch (NumberFormatException ignored) {}
                    }
                }
            }
            return;
        }

        String pageStr = getTag(clicked, "ah_page");
        if (pageStr != null) {
            try {
                int page = Integer.parseInt(pageStr);
                gui.openCurrentView(p, Math.max(0, page));
            } catch (NumberFormatException ignored) {}
            return;
        }

        String pageMailStr = getTag(clicked, "ah_page_mail");
        if (pageMailStr != null) {
            try {
                int page = Integer.parseInt(pageMailStr);
                if (page < 0) page = 0;
                gui.openMailbox(p, page);
            } catch (NumberFormatException ignored) {}
            return;
        }

        String listingId = getTag(clicked, "ah_listing_id");
        if (listingId != null) {
            try {
                long id = Long.parseLong(listingId);
                if (gui.isViewingMyAuctions(p)) gui.openManage(p, id);
                else gui.openConfirmBuy(p, id);
            } catch (NumberFormatException ignored) {}
            return;
        }

        String mailId = getTag(clicked, "ah_mail_id");
        if (mailId != null) {
            try {
                long id = Long.parseLong(mailId);
                gui.claimMailbox(p, id);
            } catch (NumberFormatException ignored) {}
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onClose(InventoryCloseEvent e) {
        if (!(e.getPlayer() instanceof Player p)) return;

        String title = e.getView().getTitle();
        if (title == null) return;

        boolean isSell = title.startsWith(AuctionHouseGui.TITLE_SELL);
        boolean isDuration = title.startsWith(AuctionHouseGui.TITLE_DURATION);
        boolean isPrice = title.startsWith(AuctionHouseGui.TITLE_PRICE);

        if (!(isSell || isDuration || isPrice)) return;

        // Delay by 1 tick to see if the player immediately opened another AH screen
        Bukkit.getScheduler().runTask(plugin, () -> {
            String nowTitle = p.getOpenInventory() != null ? p.getOpenInventory().getTitle() : "";

            boolean movedToAhScreen =
                    nowTitle.startsWith(AuctionHouseGui.TITLE_SELL) ||
                            nowTitle.startsWith(AuctionHouseGui.TITLE_DURATION) ||
                            nowTitle.startsWith(AuctionHouseGui.TITLE_PRICE) ||
                            nowTitle.startsWith(AuctionHouseGui.TITLE_AH) ||
                            nowTitle.startsWith(AuctionHouseGui.TITLE_CONFIRM) ||
                            nowTitle.startsWith(AuctionHouseGui.TITLE_MANAGE) ||
                            nowTitle.startsWith(AuctionHouseGui.TITLE_MAILBOX);

            // If we just navigated to another AH GUI, do NOT clear state or return item.
            if (movedToAhScreen) return;

            // Real close (ESC, walking away, etc.)
            // Return the stashed sell item (if any) and clear the sell state.
            ItemStack give = gui.takeSellItemAndClear(p.getUniqueId());
            if (give != null && give.getType() != Material.AIR) {
                var left = p.getInventory().addItem(give);
                if (!left.isEmpty()) left.values().forEach(x -> p.getWorld().dropItemNaturally(p.getLocation(), x));
            }
        });
    }



    private String getTag(ItemStack it, String key) {
        try {
            ItemMeta meta = it.getItemMeta();
            if (meta == null) return null;
            var ns = new org.bukkit.NamespacedKey(plugin, key);
            return meta.getPersistentDataContainer().get(ns, PersistentDataType.STRING);
        } catch (Throwable t) {
            return null;
        }
    }
}
