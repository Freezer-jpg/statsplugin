package de.deinname.statsplugin.menu;

import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.jetbrains.annotations.Nullable;

public final class EquipmentHolder implements InventoryHolder {
    @Override public @Nullable Inventory getInventory() { return null; }
}
