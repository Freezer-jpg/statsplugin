package de.deinname.statsplugin.menu;

import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.List;

public final class StatsMenuGui {
    private final MenuItemService items;
    private final boolean questsAvailable;
    private final boolean skillsAvailable;

    public StatsMenuGui(JavaPlugin plugin, de.deinname.statsplugin.StatsManager stats,
                        MenuItemService items, boolean questsAvailable, boolean skillsAvailable) {
        this.items = items;
        this.questsAvailable = questsAvailable;
        this.skillsAvailable = skillsAvailable;
    }

    public void open(Player player) {
        Inventory inv = Bukkit.createInventory(new MenuHolder(), 27, "§8MMO Menu");
        fill(inv);
        inv.setItem(10, button(Material.PLAYER_HEAD, "§aProfile",
                "§7View your character, stats, and skills.", true));
        inv.setItem(12, items.createEquipmentIcon());
        inv.setItem(14, items.createBackpackIcon());
        inv.setItem(16, available(items.createQuestsIcon(), questsAvailable));
        inv.setItem(20, items.createTeleportersIcon());
        inv.setItem(24, button(Material.EXPERIENCE_BOTTLE, "§bSkills",
                "§7View your gathering skills.", skillsAvailable));
        player.openInventory(inv);
    }

    public boolean isQuestsAvailable() { return questsAvailable; }
    public boolean isSkillsAvailable() { return skillsAvailable; }

    private ItemStack available(ItemStack item, boolean available) {
        if (available) return item;
        ItemMeta meta = item.getItemMeta();
        meta.setLore(List.of("§7Currently unavailable"));
        item.setItemMeta(meta);
        return item;
    }

    private ItemStack button(Material material, String name, String description, boolean available) {
        ItemStack item = new ItemStack(material);
        ItemMeta meta = item.getItemMeta();
        meta.setDisplayName(name);
        meta.setLore(available
                ? List.of(description, "", "§eClick to open")
                : List.of("§7Currently unavailable"));
        meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES, ItemFlag.HIDE_UNBREAKABLE,
                ItemFlag.HIDE_ENCHANTS, ItemFlag.HIDE_ADDITIONAL_TOOLTIP);
        item.setItemMeta(meta);
        return item;
    }

    static void fill(Inventory inv) {
        ItemStack pane = new ItemStack(Material.BLACK_STAINED_GLASS_PANE);
        ItemMeta meta = pane.getItemMeta();
        meta.setDisplayName(" ");
        meta.addItemFlags(ItemFlag.HIDE_ADDITIONAL_TOOLTIP);
        pane.setItemMeta(meta);
        for (int i = 0; i < inv.getSize(); i++) inv.setItem(i, pane);
    }
}
