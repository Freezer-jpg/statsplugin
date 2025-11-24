package de.deinname.statsplugin.menu;

import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.jetbrains.annotations.NotNull;

public record ProfileMenuHolder(View view) implements InventoryHolder {
    public enum View { PROFILE, SKILLS, MINING, FORAGING }
    @Override public @NotNull Inventory getInventory() { return null; }
}
