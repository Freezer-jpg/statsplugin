package de.deinname.statsplugin.backpack.gui;

import de.deinname.statsplugin.backpack.BackpackService;
import de.deinname.statsplugin.backpack.BackpackStorage;
import de.deinname.statsplugin.menu.EquipmentStorage;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.*;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

public final class BackpackListener implements Listener {

    private final EquipmentStorage equipmentStorage;
    private final BackpackService service;
    private final BackpackStorage storage;
    private final BackpackMenuGui menuGui;
    private final BackpackPageGui pageGui;

    private final Map<UUID, Session> sessions = new HashMap<>();

    public BackpackListener(EquipmentStorage equipmentStorage,
                            BackpackService service,
                            BackpackStorage storage,
                            BackpackMenuGui menuGui,
                            BackpackPageGui pageGui) {
        this.equipmentStorage = equipmentStorage;
        this.service = service;
        this.storage = storage;
        this.menuGui = menuGui;
        this.pageGui = pageGui;
    }

    /** Used by /menu click (slot 13). */
    public void openMenu(Player p) {
        ItemStack equipped = equipmentStorage.get(p.getUniqueId(), 33);
        if (equipped != null && service.isBackpack(equipped)) {
            // ensure backpack has an id (on equipped stack)
            service.getOrCreateId(equipped);
            equipmentStorage.set(p.getUniqueId(), 33, equipped);
            equipmentStorage.save();
        }
        menuGui.open(p, equipped);
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onClick(InventoryClickEvent e) {
        if (!(e.getWhoClicked() instanceof Player p)) return;

        Inventory top = e.getView().getTopInventory();

        // Backpack menu
        if (top.getHolder() instanceof BackpackMenuHolder) {
            e.setCancelled(true);

            int slot = e.getRawSlot();
            if (slot < 0 || slot >= top.getSize()) return;

            // Back to /menu
            if (slot == 26) {
                p.performCommand("menu");
                return;
            }

            ItemStack equipped = equipmentStorage.get(p.getUniqueId(), 33);
            if (equipped == null || !service.isBackpack(equipped)) return;

            int pages = service.pages(equipped);
            UUID id = service.getOrCreateId(equipped);
            if (id == null) return;

            int page = slotToPage(slot);
            if (page <= 0 || page > pages) return;

            openPage(p, id, page, pages);
            return;
        }

        // Backpack page
        // Backpack page
        if (top.getHolder() instanceof BackpackPageHolder) {
            int raw = e.getRawSlot();
            int topSize = top.getSize();

            // Lock UI slots (top row)
            if (raw >= 0 && raw < topSize) {
                if (raw <= 8) {
                    e.setCancelled(true);

                    Session s = sessions.get(p.getUniqueId());
                    if (s == null) return;

                    if (raw == 0) { // prev
                        if (s.page > 1) openPage(p, s.backpackId, s.page - 1, s.maxPages);
                        return;
                    }
                    if (raw == 8) { // next
                        if (s.page < s.maxPages) openPage(p, s.backpackId, s.page + 1, s.maxPages);
                        return;
                    }
                    if (raw == 7) { // back to backpack menu (SAVE FIRST!)
                        saveCurrentPage(top, s.backpackId, s.page);
                        storage.save();
                        sessions.remove(p.getUniqueId());
                        menuGui.open(p, equipmentStorage.get(p.getUniqueId(), 33));
                        return;
                    }
                    return;
                }
            }
        }

    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onDrag(InventoryDragEvent e) {
        Inventory top = e.getView().getTopInventory();
        if (!(top.getHolder() instanceof BackpackPageHolder)) return;

        int topSize = top.getSize();
        for (int raw : e.getRawSlots()) {
            if (raw < topSize) {
                // disallow dragging into UI bar slots
                if (raw <= 8) {
                    e.setCancelled(true);
                    return;
                }
            }
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onClose(InventoryCloseEvent e) {
        if (!(e.getPlayer() instanceof Player p)) return;
        Inventory inv = e.getInventory();

        if (!(inv.getHolder() instanceof BackpackPageHolder holder)) return;

        // Save the page that was actually closed (holder has correct id+page)
        saveCurrentPage(inv, holder.backpackId(), holder.page());
        storage.save();
    }

    private void openPage(Player p, UUID id, int page, int maxPages) {
        // if already in a page, save it before switching
        Inventory current = p.getOpenInventory().getTopInventory();
        if (current.getHolder() instanceof BackpackPageHolder) {
            Session prev = sessions.get(p.getUniqueId());
            if (prev != null) {
                saveCurrentPage(current, prev.backpackId, prev.page);
            }
        }

        sessions.put(p.getUniqueId(), new Session(id, page, maxPages));
        pageGui.open(p, id, page, maxPages);

        // load stored contents
        ItemStack[] saved = storage.getPage(id, page);
        Inventory top = p.getOpenInventory().getTopInventory();
        for (int i = 0; i < 54; i++) {
            if (i <= 8) continue;

            top.setItem(i, saved[i]);
        }
    }

    private void saveCurrentPage(Inventory inv, UUID id, int page) {
        ItemStack[] contents = new ItemStack[54];
        for (int i = 0; i < 54; i++) {
            if (i <= 8) continue;
            contents[i] = inv.getItem(i);
        }
        storage.setPage(id, page, contents);
    }

    private int slotToPage(int slot) {
        return switch (slot) {
            case 10 -> 1;
            case 11 -> 2;
            case 12 -> 3;
            case 14 -> 4;
            case 15 -> 5;
            case 16 -> 6;
            default -> -1;
        };
    }

    private static final class Session {
        final UUID backpackId;
        final int page;
        final int maxPages;
        Session(UUID backpackId, int page, int maxPages) {
            this.backpackId = backpackId;
            this.page = page;
            this.maxPages = maxPages;
        }
    }
}
