package de.deinname.statsplugin.backpack.gui;

import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.jetbrains.annotations.Nullable;

import java.util.UUID;

public final class BackpackPageHolder implements InventoryHolder {

    private final UUID backpackId;
    private final int page;
    private final int maxPages;

    public BackpackPageHolder(UUID backpackId, int page, int maxPages) {
        this.backpackId = backpackId;
        this.page = page;
        this.maxPages = maxPages;
    }

    public UUID backpackId() { return backpackId; }
    public int page() { return page; }
    public int maxPages() { return maxPages; }

    @Override public @Nullable Inventory getInventory() { return null; }
}
