package de.deinname.statsplugin.backpack.gui;

import de.deinname.statsplugin.backpack.BackpackService;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.*;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.List;

public final class BackpackMenuGui {

    private final BackpackService service;

    // pages 1..6 mapped nicely
    private static final int[] PAGE_SLOTS = {10,11,12,14,15,16};

    public BackpackMenuGui(BackpackService service) {
        this.service = service;
    }

    public void open(Player p, ItemStack equippedBackpack) {
        Inventory inv = Bukkit.createInventory(new BackpackMenuHolder(), 27, "§8Backpack");

        ItemStack dark = pane(Material.BLACK_STAINED_GLASS_PANE, " ");
        for (int i = 0; i < inv.getSize(); i++) inv.setItem(i, dark);

        inv.setItem(26, button(Material.ARROW, "§aBack"));

        if (equippedBackpack == null || equippedBackpack.getType().isAir() || !service.isBackpack(equippedBackpack)) {
            inv.setItem(13, info("§cNo backpack equipped", List.of("§7Equip a backpack in §aEquipment§7 first.")));
            p.openInventory(inv);
            return;
        }

        int pages = service.pages(equippedBackpack);

        inv.setItem(4, info("§aBackpack Pages", List.of("§7Select a page to open.")));

        for (int i = 0; i < PAGE_SLOTS.length; i++) {
            int page = i + 1;
            if (page > pages) continue;
            inv.setItem(PAGE_SLOTS[i], button(Material.CHEST, "§aPage " + page));
        }

        p.openInventory(inv);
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
