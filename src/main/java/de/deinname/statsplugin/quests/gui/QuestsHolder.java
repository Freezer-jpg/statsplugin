package de.deinname.statsplugin.quests.gui;

import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.jetbrains.annotations.Nullable;

public final class QuestsHolder implements InventoryHolder {
    @Override public @Nullable Inventory getInventory() { return null; }
}
