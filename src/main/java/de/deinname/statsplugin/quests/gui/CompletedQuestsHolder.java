package de.deinname.statsplugin.quests.gui;

import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.jetbrains.annotations.Nullable;

public final class CompletedQuestsHolder implements InventoryHolder {
    @Override public @Nullable Inventory getInventory() { return null; }
}
