package de.deinname.statsplugin.auction;

import de.deinname.statsplugin.auction.AuctionHouseRepository.Listing;
import de.deinname.statsplugin.auction.AuctionHouseRepository.MailEntry;
import de.deinname.statsplugin.currency.CurrencyManager;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.*;

/**
 * Auction House GUI (English-only player-facing text).
 * Tabs:
 * - All Auctions
 * - My Auctions
 * - Mailbox
 * Search: sign input
 * Sort: newest / price asc / price desc
 */
public final class AuctionHouseGui {

    public static final String TITLE_AH = "§8Auction House";
    public static final String TITLE_SELL = "§8Create Auction";
    public static final String TITLE_CONFIRM = "§8Confirm Purchase";
    public static final String TITLE_MANAGE = "§8Manage Auction";
    public static final String TITLE_MAILBOX = "§8Mailbox";

    private final JavaPlugin plugin;
    private final AuctionHouseRepository repo;
    private final CurrencyManager currency;
    private final SignInput signInput;

    private final Map<UUID, SellState> sellStates = new HashMap<>();
    private final Map<UUID, BrowseState> browseStates = new HashMap<>();
    private final Map<UUID, Long> manageListingId = new HashMap<>();

    public AuctionHouseGui(JavaPlugin plugin, AuctionHouseRepository repo, CurrencyManager currency, SignInput signInput) {
        this.plugin = plugin;
        this.repo = repo;
        this.currency = currency;
        this.signInput = signInput;
    }

    // ---------- state ----------

    public boolean isViewingMyAuctions(Player p) {
        return browseStates.getOrDefault(p.getUniqueId(), new BrowseState()).view == View.MY;
    }

    public void clearSellState(UUID player) {
        sellStates.remove(player);
    }

    // ---------- open tabs ----------

    public void openAll(Player p, int page) {
        BrowseState st = browseStates.computeIfAbsent(p.getUniqueId(), k -> new BrowseState());
        st.view = View.ALL;
        openBrowseInternal(p, page);
    }

    public void openMy(Player p, int page) {
        BrowseState st = browseStates.computeIfAbsent(p.getUniqueId(), k -> new BrowseState());
        st.view = View.MY;
        openBrowseInternal(p, page);
    }

    public void openCurrentView(Player p, int page) {
        openBrowseInternal(p, page);
    }

    private void openBrowseInternal(Player p, int page) {
        int pageSize = 45;
        BrowseState st = browseStates.computeIfAbsent(p.getUniqueId(), k -> new BrowseState());
        UUID playerId = p.getUniqueId();

        Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
            List<Listing> listings;
            int total;
            int mailboxCount;

            if (st.view == View.MY) {
                total = repo.countMyActive(playerId, st.search);
                listings = repo.loadMyActivePage(playerId, page, pageSize, st.sort, st.search);
            } else {
                total = repo.countActive(st.search);
                listings = repo.loadActivePage(page, pageSize, st.sort, st.search);
            }
            mailboxCount = repo.countMailboxUnclaimed(playerId);

            int maxPage = Math.max(0, (total - 1) / pageSize);

            Bukkit.getScheduler().runTask(plugin, () -> {
                String tab = (st.view == View.MY) ? " §7- Your Auctions" : " §7- All Auctions";
                String title = TITLE_AH + tab + " §7(" + (page + 1) + "/" + (maxPage + 1) + ")";
                Inventory inv = Bukkit.createInventory(p, 54, title);

                for (int i = 0; i < listings.size() && i < pageSize; i++) {
                    Listing l = listings.get(i);

                    ItemStack icon = (l.item() == null) ? new ItemStack(Material.BARRIER) : l.item().clone();
                    ItemMeta meta = icon.getItemMeta();

                    List<String> lore = (meta != null && meta.hasLore()) ? new ArrayList<>(meta.getLore()) : new ArrayList<>();
                    lore.add(" ");
                    lore.add("§7Seller: §f" + l.sellerName());
                    lore.add("§7Price: " + formatBronze(l.priceBronze()));
                    long left = Math.max(0L, l.expiresAt() - System.currentTimeMillis());
                    lore.add("§7Expires in: §f" + formatDuration(left));
                    lore.add(" ");
                    lore.add(st.view == View.MY ? "§eClick to manage" : "§aClick to buy");

                    if (meta != null) {
                        meta.setLore(lore);
                        icon.setItemMeta(meta);
                    }

                    inv.setItem(i, tag(icon, "ah_listing_id", String.valueOf(l.id())));
                }

                // nav
                if (page > 0) {
                    inv.setItem(45, navButton(Material.ARROW, "§ePrevious", "§7Previous page", "ah_page", String.valueOf(page - 1)));
                } else {
                    inv.setItem(45, filler());
                }

                if (page < maxPage) {
                    inv.setItem(53, navButton(Material.ARROW, "§eNext", "§7Next page", "ah_page", String.valueOf(page + 1)));
                } else {
                    inv.setItem(53, filler());
                }


                // bottom tabs/actions
                inv.setItem(47, navButton(Material.HOPPER, "§bSort: §f" + sortName(st.sort), "§7Click to change sorting (right click to reset)", "ah_action", "toggle_sort"));
                if (st.view == View.ALL) {
                    ItemStack it = navButton(Material.BOOK, "§aAll Auctions", "§7You are here", "", "");
                    inv.setItem(48, it); // kein ah_action -> nicht klickbar
                } else {
                    inv.setItem(48, navButton(Material.BOOK, "§fAll Auctions", "§7Browse all auctions", "ah_action", "view_all"));
                }

                if (st.view == View.MY) {
                    ItemStack it = navButton(Material.PLAYER_HEAD, "§aYour Auctions", "§7You are here", "", "");
                    inv.setItem(49, it);
                } else {
                    inv.setItem(49, navButton(Material.PLAYER_HEAD, "§fYour Auctions", "§7Browse your auctions", "ah_action", "view_my"));
                }


                inv.setItem(50, navButton(Material.CHEST, "§fMailbox §7(" + mailboxCount + ")", "§7Claim items / coins", "ah_action", "view_mail"));

                inv.setItem(51, navButton(Material.EMERALD, "§aSell Item", "§7Create an auction", "ah_action", "sell"));
                inv.setItem(52, navButton(Material.NAME_TAG, "§eSearch", "§7Click to search (right click to reset)\n§7Current: §f" + (st.search.isBlank() ? "(none)" : st.search), "ah_action", "set_search"));

                // filler
                for (int i : new int[]{46}) inv.setItem(i, filler());

                p.openInventory(inv);
            });
        });
    }

    public void toggleSort(Player p) {
        BrowseState st = browseStates.computeIfAbsent(p.getUniqueId(), k -> new BrowseState());
        st.sort = switch (st.sort) {
            case NEWEST -> AuctionHouseRepository.SortMode.PRICE_ASC;
            case PRICE_ASC -> AuctionHouseRepository.SortMode.PRICE_DESC;
            case PRICE_DESC -> AuctionHouseRepository.SortMode.NEWEST;
        };
        openBrowseInternal(p, 0);
    }

    public void promptSearchSign(Player p) {
        BrowseState st = browseStates.computeIfAbsent(p.getUniqueId(), k -> new BrowseState());
        signInput.open(
                p,
                "Enter search text",
                "Examples: sword / bow / helmet",
                "Leave empty to clear",
                "Press done",
                lines -> Bukkit.getScheduler().runTask(plugin, () -> {
                    String q = safeLine(lines, 0).trim();
                    st.search = q;
                    openBrowseInternal(p, 0);
                })
        );
    }

    // ---------- Sell ----------

    public void openSell(Player p) {
        SellState state = sellStates.computeIfAbsent(p.getUniqueId(), k -> new SellState());
        Inventory inv = Bukkit.createInventory(p, 27, TITLE_SELL);

        inv.setItem(11, navButton(
                Material.NAME_TAG,
                "§eEdit Price",
                "§7Current: " + formatBronze(state.priceBronze),
                "ah_action",
                "open_price_editor"
        ));

        inv.setItem(12, navButton(
                Material.CLOCK,
                "§eEdit Duration",
                "§7Current: §f" + formatDuration(state.durationMs),
                "ah_action",
                "open_duration_editor"
        ));

        inv.setItem(13, state.item == null ? null : state.item.clone());
        inv.setItem(15, navButton(Material.LIME_CONCRETE, "§aCreate", "§7List this item in the Auction House", "ah_action", "create"));
        inv.setItem(26, navButton(Material.BARRIER, "§cBack", "§7Back to Auction House", "ah_action", "back_to_all"));

        for (int i = 0; i < 27; i++) {
            if (i == 13) continue;
            if (inv.getItem(i) == null) inv.setItem(i, filler());
        }
        p.openInventory(inv);
    }

    public void setSellItem(Player p, ItemStack item) {
        SellState state = sellStates.computeIfAbsent(p.getUniqueId(), k -> new SellState());
        state.item = item;
    }

    public void promptPriceSign(Player p) {
        SellState state = sellStates.computeIfAbsent(p.getUniqueId(), k -> new SellState());
        beginSignEdit(p);
        signInput.open(
                p,
                "Enter price in bronze",
                "Example: 2500",
                "Leave empty to cancel",
                "Press done",
                lines -> Bukkit.getScheduler().runTask(plugin, () -> {
                    String raw = safeLine(lines, 0).trim();
                    if (raw.isBlank()) {
                        plugin.getServer().getScheduler().runTask(plugin, () -> openSell(p));
                        endSignEdit(p);
                        return;
                    }
                    long v = parseLongDigits(raw);
                    if (v <= 0) v = 1;
                    state.priceBronze = v;
                    plugin.getServer().getScheduler().runTask(plugin, () -> openSell(p));
                    endSignEdit(p);
                })
        );
    }

    public void promptDurationSign(Player p) {
        SellState state = sellStates.computeIfAbsent(p.getUniqueId(), k -> new SellState());
        beginSignEdit(p);
        signInput.open(
                p,
                "Enter duration (m/h/d)",
                "Examples: 90m, 24h, 2d",
                "Leave empty to cancel",
                "Press done",
                lines -> Bukkit.getScheduler().runTask(plugin, () -> {
                    String raw = safeLine(lines, 0).trim();
                    if (raw.isBlank()) { openSell(p); return; }
                    long ms = parseDurationMs(raw);
                    if (ms <= 0) {
                        p.sendMessage("§cInvalid duration. Use e.g. 24h, 2d, 90m.");
                        plugin.getServer().getScheduler().runTask(plugin, () -> openSell(p));
                        endSignEdit(p);
                        return;
                    }
                    state.durationMs = ms;
                    plugin.getServer().getScheduler().runTask(plugin, () -> openSell(p));
                    endSignEdit(p);
                })
        );
    }

    public void createListingFromState(Player p) {
        SellState state = sellStates.get(p.getUniqueId());
        if (state == null || state.item == null || state.item.getType() == Material.AIR) {
            p.sendMessage("§cPut an item into the middle slot first.");
            p.playSound(p.getLocation(), Sound.ENTITY_VILLAGER_NO, 1f, 1f);
            return;
        }
        if (state.priceBronze <= 0) {
            p.sendMessage("§cSet a price first.");
            p.playSound(p.getLocation(), Sound.ENTITY_VILLAGER_NO, 1f, 1f);
            return;
        }

        ItemStack itemToList = state.item.clone();
        UUID sellerId = p.getUniqueId();
        String sellerName = p.getName();
        state.item = null;

        // clear GUI slot to prevent giving back on close
        try {
            p.getOpenInventory().getTopInventory().setItem(13, new ItemStack(Material.AIR));
        } catch (Throwable ignored) {}

        Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
            long id = repo.createListing(sellerId, sellerName, itemToList, state.priceBronze, state.durationMs);
            Bukkit.getScheduler().runTask(plugin, () -> {
                p.sendMessage("§aAuction created for " + formatBronze(state.priceBronze) + "§a.");
                p.playSound(p.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 1f, 1.2f);
                openAll(p, 0);
            });
        });
    }

    // ---------- Buy confirm ----------

    public void openConfirmBuy(Player p, long listingId) {
        Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
            Optional<Listing> opt = repo.loadListing(listingId);
            Bukkit.getScheduler().runTask(plugin, () -> {
                if (opt.isEmpty()) {
                    p.sendMessage("§cThat listing is no longer available.");
                    openAll(p, 0);
                    return;
                }
                Listing l = opt.get();
                if (!"ACTIVE".equalsIgnoreCase(l.status())) {
                    p.sendMessage("§cThat listing is no longer active.");
                    openAll(p, 0);
                    return;
                }

                Inventory inv = Bukkit.createInventory(p, 27, TITLE_CONFIRM);
                ItemStack icon = (l.item() == null) ? new ItemStack(Material.BARRIER) : l.item().clone();
                ItemMeta meta = icon.getItemMeta();
                List<String> lore = (meta != null && meta.hasLore()) ? new ArrayList<>(meta.getLore()) : new ArrayList<>();
                lore.add(" ");
                lore.add("§7Seller: §f" + l.sellerName());
                lore.add("§7Price: " + formatBronze(l.priceBronze()));
                if (meta != null) {
                    meta.setLore(lore);
                    icon.setItemMeta(meta);
                }

                inv.setItem(13, icon);
                inv.setItem(11, navButton(Material.LIME_CONCRETE, "§aBuy", "§7Coins will be deducted and the item delivered to your mailbox", "ah_action", "buy:" + l.id()));
                inv.setItem(15, navButton(Material.BARRIER, "§cCancel", "§7Back", "ah_action", "back_to_browse"));

                for (int i = 0; i < 27; i++) if (inv.getItem(i) == null) inv.setItem(i, filler());
                p.openInventory(inv);
            });
        });
    }

    public void executeBuy(Player p, long listingId) {
        UUID buyerId = p.getUniqueId();
        String buyerName = p.getName();
        Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
            var res = repo.buyListing(listingId, buyerId, buyerName);
            Bukkit.getScheduler().runTask(plugin, () -> {
                switch (res) {
                    case OK -> {
                        refreshCoinCacheAsync(p.getUniqueId());
                        p.sendMessage("§aPurchased! Check your §bMailbox§a.");
                        p.playSound(p.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 1f, 1.6f);
                        openMailbox(p, 0);
                    }
                    case NOT_ENOUGH_COINS -> {
                        p.sendMessage("§cYou do not have enough coins.");
                        p.playSound(p.getLocation(), Sound.ENTITY_VILLAGER_NO, 1f, 1f);
                        openAll(p, 0);
                    }
                    case SELF_BUY -> {
                        p.sendMessage("§cYou cannot buy your own auction.");
                        openAll(p, 0);
                    }
                    default -> {
                        p.sendMessage("§cThat listing is no longer available.");
                        openAll(p, 0);
                    }
                }
            });
        });
    }

    // ---------- My auctions: manage / cancel / edit price ----------

    public void openManage(Player p, long listingId) {
        manageListingId.put(p.getUniqueId(), listingId);

        Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
            Optional<Listing> opt = repo.loadListing(listingId);
            Bukkit.getScheduler().runTask(plugin, () -> {
                if (opt.isEmpty()) {
                    p.sendMessage("§cThat listing no longer exists.");
                    openMy(p, 0);
                    return;
                }
                Listing l = opt.get();
                if (!p.getUniqueId().equals(l.sellerUuid()) || !"ACTIVE".equalsIgnoreCase(l.status())) {
                    p.sendMessage("§cYou can only manage your active auctions.");
                    openMy(p, 0);
                    return;
                }

                Inventory inv = Bukkit.createInventory(p, 27, TITLE_MANAGE);
                ItemStack icon = (l.item() == null) ? new ItemStack(Material.BARRIER) : l.item().clone();

                ItemMeta meta = icon.getItemMeta();
                List<String> lore = (meta != null && meta.hasLore()) ? new ArrayList<>(meta.getLore()) : new ArrayList<>();
                lore.add(" ");
                lore.add("§7Price: " + formatBronze(l.priceBronze()));
                long left = Math.max(0L, l.expiresAt() - System.currentTimeMillis());
                lore.add("§7Expires in: §f" + formatDuration(left));
                if (meta != null) {
                    meta.setLore(lore);
                    icon.setItemMeta(meta);
                }

                inv.setItem(13, icon);
                inv.setItem(11, navButton(Material.NAME_TAG, "§eEdit Price", "§7Enter a new price (sign input)", "ah_action", "edit_price"));
                inv.setItem(15, navButton(Material.RED_CONCRETE, "§cCancel Auction", "§7Item will be sent to your mailbox", "ah_action", "cancel_listing"));
                inv.setItem(26, navButton(Material.BARRIER, "§cBack", "§7Back to your auctions", "ah_action", "cancel_manage"));

                for (int i = 0; i < 27; i++) if (inv.getItem(i) == null) inv.setItem(i, filler());
                p.openInventory(inv);
            });
        });
    }

    public void promptEditPriceSign(Player p) {
        Long id = manageListingId.get(p.getUniqueId());
        if (id == null) { openMy(p, 0); return; }

        signInput.open(
                p,
                "Enter new price (bronze)",
                "Example: 2500",
                "Leave empty to cancel",
                "Press done",
                lines -> Bukkit.getScheduler().runTask(plugin, () -> {
                    String raw = safeLine(lines, 0).trim();
                    if (raw.isBlank()) { openManage(p, id); return; }
                    long v = parseLongDigits(raw);
                    if (v <= 0) v = 1;
                    final long vFinal = v;

                    Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
                        boolean ok = repo.updateListingPrice(id, p.getUniqueId(), vFinal);
                        Bukkit.getScheduler().runTask(plugin, () -> {
                            if (!ok) p.sendMessage("§cCould not update price.");
                            else p.sendMessage("§aPrice updated.");
                            openManage(p, id);
                        });
                    });
                })
        );
    }

    public void cancelListingFromManage(Player p) {
        Long id = manageListingId.get(p.getUniqueId());
        if (id == null) { openMy(p, 0); return; }

        Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
            boolean ok = repo.cancelListing(id, p.getUniqueId());
            Bukkit.getScheduler().runTask(plugin, () -> {
                if (ok) {
                    p.sendMessage("§aAuction cancelled. Check your mailbox.");
                    p.playSound(p.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 1f, 1.2f);
                } else {
                    p.sendMessage("§cCould not cancel that auction.");
                    p.playSound(p.getLocation(), Sound.ENTITY_VILLAGER_NO, 1f, 1f);
                }
                openMy(p, 0);
            });
        });
    }

    public void backFromManage(Player p) {
        openMy(p, 0);
    }

    // ---------- Mailbox ----------

    public void openMailbox(Player p, int page) {
        int pageSize = 45;
        UUID playerId = p.getUniqueId();
        Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
            List<MailEntry> entries = repo.loadMailboxPage(playerId, page, pageSize);
            int total = repo.countMailboxUnclaimed(playerId);
            int maxPage = Math.max(0, (total - 1) / pageSize);

            Bukkit.getScheduler().runTask(plugin, () -> {
                Inventory inv = Bukkit.createInventory(p, 54, TITLE_MAILBOX + " §7(" + (page + 1) + "/" + (maxPage + 1) + ")");

                for (int i = 0; i < entries.size() && i < pageSize; i++) {
                    MailEntry e = entries.get(i);
                    ItemStack icon;

                    if ("ITEM".equalsIgnoreCase(e.type())) {
                        icon = (e.item() == null) ? new ItemStack(Material.BARRIER) : e.item().clone();
                        ItemMeta meta = icon.getItemMeta();
                        List<String> lore = (meta != null && meta.hasLore()) ? new ArrayList<>(meta.getLore()) : new ArrayList<>();
                        lore.add(" ");
                        if (e.note() != null && !e.note().isBlank()) lore.add("§7" + e.note());
                        lore.add(" ");
                        lore.add("§aClick to claim");
                        if (meta != null) {
                            meta.setLore(lore);
                            icon.setItemMeta(meta);
                        }
                    } else {
                        icon = new ItemStack(Material.GOLD_INGOT);
                        ItemMeta meta = icon.getItemMeta();
                        meta.setDisplayName("§6Coins");
                        meta.setLore(List.of(
                                (e.note() == null ? "§7Coins payout" : "§7" + e.note()),
                                "§7Amount: " + formatBronze(e.coinsBronze() == null ? 0L : e.coinsBronze()),
                                " ",
                                "§aClick to claim"
                        ));
                        icon.setItemMeta(meta);
                    }

                    inv.setItem(i, tag(icon, "ah_mail_id", String.valueOf(e.id())));
                }

                if (page > 0) {
                    inv.setItem(45, navButton(Material.ARROW, "§ePrevious", "§7Previous page", "ah_page", String.valueOf(page - 1)));
                } else {
                    inv.setItem(45, filler());
                }

                if (page < maxPage) {
                    inv.setItem(53, navButton(Material.ARROW, "§eNext", "§7Next page", "ah_page", String.valueOf(page + 1)));
                } else {
                    inv.setItem(53, filler());
                }


                inv.setItem(49, navButton(Material.BARRIER, "§cBack", "§7Back to Auction House", "ah_action", "back_to_all"));

                for (int i : new int[]{46,47,48,50,51,52}) inv.setItem(i, filler());

                p.openInventory(inv);
            });
        });
    }

    public void claimMailbox(Player p, long entryId) {
        UUID playerId = p.getUniqueId();
        Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
            var res = repo.claimMailbox(entryId, playerId);
            Bukkit.getScheduler().runTask(plugin, () -> {
                if (!res.ok()) {
                    p.sendMessage("§cCould not claim that mail.");
                    p.playSound(p.getLocation(), Sound.ENTITY_VILLAGER_NO, 1f, 1f);
                    openMailbox(p, 0);
                    return;
                }

                if (res.item() != null) {
                    var left = p.getInventory().addItem(res.item());
                    if (!left.isEmpty()) {
                        left.values().forEach(it -> p.getWorld().dropItemNaturally(p.getLocation(), it));
                        p.sendMessage("§eYour inventory was full — the item was dropped.");
                    }
                    p.sendMessage("§aItem claimed.");
                    p.playSound(p.getLocation(), Sound.ENTITY_ITEM_PICKUP, 1f, 1.2f);
                }

                if (res.coinsBronze() != null && res.coinsBronze() > 0) {
                    refreshCoinCacheAsync(p.getUniqueId());
                    p.sendMessage("§aCoins claimed: " + formatBronze(res.coinsBronze()));
                    p.playSound(p.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 1f, 1.2f);
                }

                openMailbox(p, 0);
            });
        });
    }

    // ---------- helpers ----------

    private void refreshCoinCacheAsync(UUID uuid) {
        Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
            long bronze = repo.loadBronze(uuid);
            Bukkit.getScheduler().runTask(plugin, () -> currency.setBronze(uuid, bronze));
        });
    }

    private ItemStack filler() {
        ItemStack it = new ItemStack(Material.BLACK_STAINED_GLASS_PANE);
        ItemMeta meta = it.getItemMeta();
        meta.setDisplayName(" ");
        it.setItemMeta(meta);
        return it;
    }

    private ItemStack navButton(Material mat, String name, String lore, String key, String val) {
        ItemStack it = new ItemStack(mat);
        ItemMeta meta = it.getItemMeta();
        meta.setDisplayName(name);
        if (lore != null && !lore.isEmpty()) meta.setLore(List.of(lore.split("\\n")));
        meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES);
        it.setItemMeta(meta);
        if (key != null && !key.isEmpty()) it = tag(it, key, val);
        return it;
    }

    private ItemStack tag(ItemStack it, String key, String value) {
        try {
            var meta = it.getItemMeta();
            var ns = new org.bukkit.NamespacedKey(plugin, key);
            meta.getPersistentDataContainer().set(ns, org.bukkit.persistence.PersistentDataType.STRING, value);
            it.setItemMeta(meta);
        } catch (Throwable ignored) {}
        return it;
    }

    private static String sortName(AuctionHouseRepository.SortMode s) {
        return switch (s) {
            case PRICE_ASC -> "Price ↑";
            case PRICE_DESC -> "Price ↓";
            default -> "Newest";
        };
    }

    public String formatBronze(long bronze) {
        return currency.formatter().legacy(bronze);
    }

    public static String formatDuration(long ms) {
        long sec = ms / 1000L;
        long m = sec / 60L;
        long h = m / 60L;
        long d = h / 24L;
        m %= 60L;
        h %= 24L;
        if (d > 0) return d + "d " + h + "h";
        if (h > 0) return h + "h " + m + "m";
        return m + "m";
    }

    private static long parseLongDigits(String s) {
        String digits = s.replaceAll("[^0-9]", "");
        if (digits.isBlank()) return 0;
        try { return Long.parseLong(digits); } catch (Exception e) { return 0; }
    }

    private static long parseDurationMs(String s) {
        s = s.trim().toLowerCase(Locale.ROOT);
        if (s.isBlank()) return 0;

        // allow plain number = minutes
        if (s.matches("^[0-9]+$")) {
            long v = parseLongDigits(s);
            return v * 60_000L;
        }

        // format like 90m / 24h / 2d
        try {
            long num = Long.parseLong(s.replaceAll("[^0-9]", ""));
            if (s.endsWith("m")) return num * 60_000L;
            if (s.endsWith("h")) return num * 3_600_000L;
            if (s.endsWith("d")) return num * 86_400_000L;
        } catch (Exception ignored) {}
        return 0;
    }

    private static String safeLine(String[] lines, int idx) {
        if (lines == null || idx < 0 || idx >= lines.length) return "";
        return lines[idx] == null ? "" : lines[idx];
    }

    private enum View { ALL, MY }

    private static final class BrowseState {
        private View view = View.ALL;
        private AuctionHouseRepository.SortMode sort = AuctionHouseRepository.SortMode.NEWEST;
        private String search = "";
    }

    public static final class SellState {
        public ItemStack item;
        public long priceBronze = 100;
        public long durationMs = AuctionHouseRepository.DEFAULT_DURATION_MS;
        public boolean suppressCloseReturn = false;
    }

    public void beginSignEdit(Player p) {
        SellState st = sellStates.computeIfAbsent(p.getUniqueId(), k -> new SellState());
        st.suppressCloseReturn = true;
    }

    public void endSignEdit(Player p) {
        SellState st = sellStates.get(p.getUniqueId());
        if (st == null) return;

        // Delay disabling to survive InventoryClose timing from the sign editor
        plugin.getServer().getScheduler().runTaskLater(plugin, () -> {
            SellState st2 = sellStates.get(p.getUniqueId());
            if (st2 != null) st2.suppressCloseReturn = false;
        }, 3L);
    }


    public boolean isSuppressingCloseReturn(Player p) {
        SellState st = sellStates.get(p.getUniqueId());
        return st != null && st.suppressCloseReturn;
    }


    public void resetSort(Player p) {
        BrowseState st = browseStates.computeIfAbsent(p.getUniqueId(), k -> new BrowseState());
        st.sort = AuctionHouseRepository.SortMode.NEWEST;
        openBrowseInternal(p, 0);
    }

    public void clearSearch(Player p) {
        BrowseState st = browseStates.computeIfAbsent(p.getUniqueId(), k -> new BrowseState());
        st.search = "";
        openBrowseInternal(p, 0);
    }

    public void stashSellSlot(Player p, Inventory topInv) {
        SellState st = sellStates.computeIfAbsent(p.getUniqueId(), k -> new SellState());

        ItemStack cur = topInv.getItem(13);
        st.item = (cur == null || cur.getType() == Material.AIR) ? null : cur.clone();

        // IMPORTANT: clear the slot so InventoryClose can't return it (prevents dupes)
        topInv.setItem(13, null);
    }

    public void restoreSellSlot(Player p, Inventory topInv) {
        SellState st = sellStates.get(p.getUniqueId());
        if (st == null || st.item == null || st.item.getType() == Material.AIR) {
            topInv.setItem(13, null);
            return;
        }
        topInv.setItem(13, st.item.clone());
    }

    public static final String TITLE_DURATION = "§8Edit Duration";
    public static final String TITLE_PRICE = "§8Edit Price";

    public void openDurationEditor(Player p) {
        SellState st = sellStates.computeIfAbsent(p.getUniqueId(), k -> new SellState());
        Inventory inv = Bukkit.createInventory(p, 27, TITLE_DURATION);

        inv.setItem(13, infoItem(Material.CLOCK, "§eCurrent Duration", List.of(
                "§7" + formatDuration(st.durationMs),
                "§7(Click buttons to adjust)"
        )));
        inv.setItem(20, navButton(Material.OAK_SIGN, "§eEnter via Sign", "§7Type any duration (e.g. 24h, 2d, 90m)", "ah_action", "dur:sign"));

        inv.setItem(10, navButton(Material.REDSTONE, "§c- 1 minute", "§7Decrease by 1 minute", "ah_action", "dur:-1m"));
        inv.setItem(11, navButton(Material.REDSTONE, "§c- 1 hour", "§7Decrease by 1 hour", "ah_action", "dur:-1h"));
        inv.setItem(12, navButton(Material.REDSTONE, "§c- 1 day", "§7Decrease by 1 day", "ah_action", "dur:-1d"));

        inv.setItem(14, navButton(Material.GLOWSTONE_DUST, "§a+ 1 minute", "§7Increase by 1 minute", "ah_action", "dur:+1m"));
        inv.setItem(15, navButton(Material.GLOWSTONE_DUST, "§a+ 1 hour", "§7Increase by 1 hour", "ah_action", "dur:+1h"));
        inv.setItem(16, navButton(Material.GLOWSTONE_DUST, "§a+ 1 day", "§7Increase by 1 day", "ah_action", "dur:+1d"));

        inv.setItem(22, navButton(Material.BARRIER, "§cBack", "§7Return to sell screen", "ah_action", "dur:back"));
        inv.setItem(26, navButton(Material.LIME_CONCRETE, "§aDone", "§7Apply and return", "ah_action", "dur:done"));

        for (int i = 0; i < 27; i++) {
            if (inv.getItem(i) == null) inv.setItem(i, filler());
        }
        p.openInventory(inv);
    }

    public void adjustDuration(Player p, long deltaMs) {
        SellState st = sellStates.computeIfAbsent(p.getUniqueId(), k -> new SellState());
        long min = 60_000L; // 1 minute minimum
        long max = 14L * 24L * 60L * 60L * 1000L; // 14 days cap (change if you want)
        st.durationMs = clamp(st.durationMs + deltaMs, min, max);
        openDurationEditor(p);
    }

    private static long clamp(long v, long min, long max) {
        if (v < min) return min;
        if (v > max) return max;
        return v;
    }

    private ItemStack infoItem(Material mat, String name, List<String> lore) {
        ItemStack it = new ItemStack(mat);
        ItemMeta meta = it.getItemMeta();
        meta.setDisplayName(name);
        meta.setLore(lore);
        meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES);
        it.setItemMeta(meta);
        return it;
    }

    public void openPriceEditor(Player p) {
        SellState st = sellStates.computeIfAbsent(p.getUniqueId(), k -> new SellState());

        long[] gsb = CurrencyManager.fromBronze(st.priceBronze);

        Inventory inv = Bukkit.createInventory(p, 54, TITLE_PRICE);

        inv.setItem(4, infoItem(Material.NAME_TAG, "§eCurrent Price", List.of(
                "§7" + formatBronze(st.priceBronze),
                "§7Gold: §f" + gsb[0],
                "§7Silver: §f" + gsb[1],
                "§7Bronze: §f" + gsb[2]
        )));

        // Columns: Gold (19), Silver (22), Bronze (25)
        // + buttons above, - buttons below
        inv.setItem(48, navButton(Material.OAK_SIGN, "§eEnter via Sign", "§7Type any price (e.g. 1g 20s 5b or 2500)", "ah_action", "pr:sign"));

        inv.setItem(19, infoItem(Material.GOLD_INGOT, "§6Gold", List.of("§7Adjust gold")));
        inv.setItem(22, infoItem(Material.IRON_INGOT, "§7Silver", List.of("§7Adjust silver")));
        inv.setItem(25, infoItem(Material.COPPER_INGOT, "§cBronze", List.of("§7Adjust bronze")));

        inv.setItem(10, navButton(Material.LIME_DYE, "§a+ 1 Gold", "§7Increase by 1 gold", "ah_action", "pr:+1g"));
        inv.setItem(13, navButton(Material.LIME_DYE, "§a+ 1 Silver", "§7Increase by 1 silver", "ah_action", "pr:+1s"));
        inv.setItem(16, navButton(Material.LIME_DYE, "§a+ 1 Bronze", "§7Increase by 1 bronze", "ah_action", "pr:+1b"));

        inv.setItem(28, navButton(Material.RED_DYE, "§c- 1 Gold", "§7Decrease by 1 gold", "ah_action", "pr:-1g"));
        inv.setItem(31, navButton(Material.RED_DYE, "§c- 1 Silver", "§7Decrease by 1 silver", "ah_action", "pr:-1s"));
        inv.setItem(34, navButton(Material.RED_DYE, "§c- 1 Bronze", "§7Decrease by 1 bronze", "ah_action", "pr:-1b"));

        // Bigger steps
        inv.setItem(11, navButton(Material.LIME_DYE, "§a+ 10 Gold", "§7Increase by 10 gold", "ah_action", "pr:+10g"));
        inv.setItem(14, navButton(Material.LIME_DYE, "§a+ 10 Silver", "§7Increase by 10 silver", "ah_action", "pr:+10s"));
        inv.setItem(17, navButton(Material.LIME_DYE, "§a+ 10 Bronze", "§7Increase by 10 bronze", "ah_action", "pr:+10b"));

        inv.setItem(29, navButton(Material.RED_DYE, "§c- 10 Gold", "§7Decrease by 10 gold", "ah_action", "pr:-10g"));
        inv.setItem(32, navButton(Material.RED_DYE, "§c- 10 Silver", "§7Decrease by 10 silver", "ah_action", "pr:-10s"));
        inv.setItem(35, navButton(Material.RED_DYE, "§c- 10 Bronze", "§7Decrease by 10 bronze", "ah_action", "pr:-10b"));

        inv.setItem(49, navButton(Material.BARRIER, "§cBack", "§7Return to sell screen", "ah_action", "pr:back"));
        inv.setItem(53, navButton(Material.LIME_CONCRETE, "§aDone", "§7Apply and return", "ah_action", "pr:done"));

        for (int i = 0; i < 54; i++) {
            if (inv.getItem(i) == null) inv.setItem(i, filler());
        }
        p.openInventory(inv);
    }

    public void adjustPrice(Player p, long deltaBronze) {
        SellState st = sellStates.computeIfAbsent(p.getUniqueId(), k -> new SellState());
        long min = 1L;
        long max = 10_000_000_000L; // cap (tweak)
        st.priceBronze = clamp(st.priceBronze + deltaBronze, min, max);
        openPriceEditor(p);
    }

    public void promptDurationSignFromEditor(Player p) {
        SellState st = sellStates.computeIfAbsent(p.getUniqueId(), k -> new SellState());
        beginSignEdit(p);

        signInput.open(
                p,
                "Enter duration (m/h/d)",
                "Examples: 90m, 24h, 2d",
                "Empty = cancel",
                "Done",
                lines -> Bukkit.getScheduler().runTask(plugin, () -> {
                    String raw = safeLine(lines, 0).trim();
                    if (!raw.isBlank()) {
                        long ms = parseDurationMs(raw);
                        if (ms > 0) st.durationMs = ms;
                    }
                    openDurationEditor(p);
                    endSignEdit(p);
                })
        );
    }

    public void promptPriceSignFromEditor(Player p) {
        SellState st = sellStates.computeIfAbsent(p.getUniqueId(), k -> new SellState());
        beginSignEdit(p);

        signInput.open(
                p,
                "Enter price",
                "Formats: 1g 20s 5b",
                "or: 2500 (bronze)",
                "Done",
                lines -> Bukkit.getScheduler().runTask(plugin, () -> {
                    String raw = safeLine(lines, 0).trim().toLowerCase(Locale.ROOT);
                    if (!raw.isBlank()) {
                        long bronze = parsePriceToBronze(raw);
                        if (bronze > 0) st.priceBronze = bronze;
                    }
                    openPriceEditor(p);
                    endSignEdit(p);
                })
        );
    }

    private long parsePriceToBronze(String raw) {
        // If only digits -> bronze
        if (raw.matches("^[0-9,._ ]+$")) {
            return parseLongDigits(raw);
        }

        // Parse tokens like "1g 20s 5b" or "1g20s5b"
        long g = 0, s = 0, b = 0;

        // normalize: remove commas/underscores
        raw = raw.replace(",", "").replace("_", "").replace(" ", "");

        // find patterns like 12g, 34s, 56b
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("(\\d+)([gsb])").matcher(raw);
        boolean any = false;
        while (m.find()) {
            any = true;
            long val = Long.parseLong(m.group(1));
            switch (m.group(2)) {
                case "g" -> g += val;
                case "s" -> s += val;
                case "b" -> b += val;
            }
        }
        if (!any) return 0;

        return CurrencyManager.toBronze(g, s, b);
    }

    public ItemStack takeSellItemAndClear(java.util.UUID uuid) {
        SellState st = sellStates.remove(uuid);
        if (st == null) return null;
        return st.item == null ? null : st.item.clone();
    }

    public boolean hasSellState(java.util.UUID uuid) {
        return sellStates.containsKey(uuid);
    }


}
