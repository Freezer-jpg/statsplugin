package de.deinname.statsplugin.lootbag;

import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;

public final class LootBagHolder implements InventoryHolder {

    private final String bagId;

    public LootBagHolder(String bagId) {
        this.bagId = bagId;
    }

    public String bagId() {
        return bagId;
    }

    @Override
    public Inventory getInventory() {
        return null;
    }
}
