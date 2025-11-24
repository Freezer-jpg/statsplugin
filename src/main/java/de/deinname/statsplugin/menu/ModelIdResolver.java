package de.deinname.statsplugin.menu;

import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

public final class ModelIdResolver {

    public int getModelId(ItemStack stack) {
        if (stack == null || !stack.hasItemMeta()) return -1;
        ItemMeta meta = stack.getItemMeta();
        if (!meta.hasCustomModelData()) return -1;
        return meta.getCustomModelData();
    }
}
