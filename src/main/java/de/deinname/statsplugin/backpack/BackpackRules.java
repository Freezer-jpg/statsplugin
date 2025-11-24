package de.deinname.statsplugin.backpack;

import org.bukkit.inventory.ItemStack;

import java.util.UUID;

public final class BackpackRules {

    private final BackpackService service;
    private final BackpackStorage storage;

    public BackpackRules(BackpackService service, BackpackStorage storage) {
        this.service = service;
        this.storage = storage;
    }

    /** old -> new. If new smaller: pages that would disappear must be empty on OLD backpack. */
    public boolean canSwap(ItemStack oldBp, ItemStack newBp) {
        if (!service.isBackpack(oldBp) || !service.isBackpack(newBp)) return true;

        int oldPages = service.pages(oldBp);
        int newPages = service.pages(newBp);

        UUID oldId = service.getId(oldBp);
        if (oldId == null) return true; // treat as empty/unknown

        if (newPages >= oldPages) return true;

        // pages (newPages+1..oldPages) must be empty
        return storage.arePagesEmpty(oldId, newPages + 1, oldPages);
    }

    /** old -> none. Only allowed if ALL pages are empty. */
    public boolean canUnequip(ItemStack oldBp) {
        if (!service.isBackpack(oldBp)) return true;

        UUID id = service.getId(oldBp);
        if (id == null) return true;

        int pages = service.pages(oldBp);
        return storage.arePagesEmpty(id, 1, pages);
    }
}
