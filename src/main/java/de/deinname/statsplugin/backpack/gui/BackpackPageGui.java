package de.deinname.statsplugin.backpack.gui;

import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.*;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.List;
import java.util.UUID;

public final class BackpackPageGui {

    public Inventory create(UUID backpackId, int page, int maxPages) {
        Inventory inv = Bukkit.createInventory(new BackpackPageHolder(backpackId, page, maxPages), 54,
                "§8Backpack §7(Page " + page + "/" + maxPages + ")");

        // top row glass (unusable)
        ItemStack glass = pane(Material.BLACK_STAINED_GLASS_PANE, " ");
        for (int i = 0; i <= 8; i++) inv.setItem(i, glass);

        // UI buttons
        inv.setItem(0, button(Material.ARROW, "§aPrevious"));
        inv.setItem(4, info("§aBackpack", List.of("§7Page " + page + " of " + maxPages)));
        inv.setItem(7, button(Material.ARROW, "§aBack"));
        inv.setItem(8, button(Material.ARROW, "§aNext"));

        return inv;
    }

    public void open(Player p, UUID backpackId, int page, int maxPages) {
        p.openInventory(create(backpackId, page, maxPages));
    }

    private ItemStack pane(Material mat, String name) {
        ItemStack it = new ItemStack(mat);
        ItemMeta m = it.getItemMeta();
        m.setDisplayName(name);
        it.setItemMeta(m);
        return it;
    }

    private ItemStack button(Material mat, String name) {
        ItemStack it = new ItemStack(mat);
        ItemMeta m = it.getItemMeta();
        m.setDisplayName(name);
        it.setItemMeta(m);
        return it;
    }

    private ItemStack info(String name, List<String> lore) {
        ItemStack it = new ItemStack(Material.PAPER);
        ItemMeta m = it.getItemMeta();
        m.setDisplayName(name);
        m.setLore(lore);
        it.setItemMeta(m);
        return it;
    }
}
