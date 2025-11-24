package de.deinname.statsplugin.quests.gui;

import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.jetbrains.annotations.Nullable;

public final class RewardHolder implements InventoryHolder {
    private final String questId;
    private int selectedChoice;

    public RewardHolder(String questId) {
        this(questId, -1);
    }

    public RewardHolder(String questId, int selectedChoice) {
        this.questId = questId;
        this.selectedChoice = selectedChoice;
    }

    public String questId() {
        return questId;
    }

    public int selectedChoice() {
        return selectedChoice;
    }

    public void setSelectedChoice(int selectedChoice) {
        this.selectedChoice = selectedChoice;
    }

    @Override
    public @Nullable Inventory getInventory() {
        return null;
    }
}
