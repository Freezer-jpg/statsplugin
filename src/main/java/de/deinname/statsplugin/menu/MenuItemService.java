package de.deinname.statsplugin.menu;

import de.deinname.statsplugin.npcshop.ConfigTemplateItemProvider;
import de.deinname.statsplugin.npcshop.TemplateItemProvider;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.List;

public final class MenuItemService {

    public static final int MENU_SLOT = 8;

    public static final String TPL_MENU      = "mmo_menu";
    public static final String TPL_BACKPACK  = "mmo_backpack";
    public static final String TPL_QUESTS    = "mmo_quests";
    public static final String TPL_EQUIPMENT = "mmo_equipment";
    public static final String TPL_TELEPORTERS = "mmo_teleporters";

    private final JavaPlugin plugin;
    private final TemplateItemProvider templates;
    private final NamespacedKey keyMenuItem;

    public MenuItemService(JavaPlugin plugin) {
        this.plugin = plugin;
        this.templates = new ConfigTemplateItemProvider(plugin);
        this.keyMenuItem = new NamespacedKey(plugin, "mmo_menu_item");
    }

    public ItemStack createMenuItem() {
        ItemStack tpl = templates.create(TPL_MENU, 1);
        ItemStack item = (tpl != null && tpl.getType() != Material.BARRIER) ? tpl : fallbackMenuBook();
        mark(item);
        return item;
    }

    public ItemStack createBackpackIcon() {
        ItemStack tpl = templates.create(TPL_BACKPACK, 1);
        if (tpl != null && tpl.getType() != Material.BARRIER) return describe(tpl, "§6Backpack", "§7Open your backpack.");

        ItemStack chest = new ItemStack(Material.CHEST);
        ItemMeta m = chest.getItemMeta();
        m.setDisplayName("§6Backpack");
        m.setLore(List.of("§7Open your backpack.", "", "§eClick to open"));
        chest.setItemMeta(m);
        return chest;
    }

    public ItemStack createQuestsIcon() {
        ItemStack tpl = templates.create(TPL_QUESTS, 1);
        if (tpl != null && tpl.getType() != Material.BARRIER) return describe(tpl, "§dQuests", "§7View active, completed, and available quests.");

        ItemStack book = new ItemStack(Material.WRITABLE_BOOK);
        ItemMeta m = book.getItemMeta();
        m.setDisplayName("§dQuests");
        m.setLore(List.of("§7View active, completed, and available quests.", "", "§eClick to open"));
        book.setItemMeta(m);
        return book;
    }

    public ItemStack createEquipmentIcon() {
        ItemStack tpl = templates.create(TPL_EQUIPMENT, 1);
        if (tpl != null && tpl.getType() != Material.BARRIER) return describe(tpl, "§aEquipment", "§7Manage your equipment.");

        ItemStack armor = new ItemStack(Material.IRON_CHESTPLATE);
        ItemMeta m = armor.getItemMeta();
        m.setDisplayName("§aEquipment");
        m.setLore(List.of("§7Manage your equipment", "", "§eClick to open"));
        hideVanillaTooltip(m);
        armor.setItemMeta(m);
        return armor;
    }

    public ItemStack createTeleportersIcon() {
        ItemStack tpl = templates.create(TPL_TELEPORTERS, 1);
        if (tpl != null && tpl.getType() != Material.BARRIER) return describe(tpl, "§bTeleporters", "§7Travel to unlocked locations.");

        ItemStack pearl = new ItemStack(Material.ENDER_PEARL);
        ItemMeta m = pearl.getItemMeta();
        m.setDisplayName("§bTeleporters");
        m.setLore(List.of("§7Teleport to unlocked locations", "", "§eClick to open"));
        pearl.setItemMeta(m);
        return pearl;
    }

    public boolean isMenuItem(ItemStack stack) {
        if (stack == null || stack.getType().isAir() || !stack.hasItemMeta()) return false;
        ItemMeta meta = stack.getItemMeta();
        return meta.getPersistentDataContainer().has(keyMenuItem, PersistentDataType.BYTE);
    }

    public void ensure(Player p) {
        ItemStack slot = p.getInventory().getItem(MENU_SLOT);
        if (isMenuItem(slot)) return;

        // If exists elsewhere -> move to slot 8
        for (int i = 0; i < p.getInventory().getSize(); i++) {
            if (isMenuItem(p.getInventory().getItem(i))) {
                ItemStack found = p.getInventory().getItem(i);
                p.getInventory().setItem(i, slot);
                p.getInventory().setItem(MENU_SLOT, found);
                return;
            }
        }

        p.getInventory().setItem(MENU_SLOT, createMenuItem());
    }

    private void mark(ItemStack stack) {
        ItemMeta meta = stack.getItemMeta();
        meta.getPersistentDataContainer().set(keyMenuItem, PersistentDataType.BYTE, (byte) 1);
        stack.setItemMeta(meta);
    }

    private ItemStack describe(ItemStack item, String name, String description) {
        ItemMeta meta = item.getItemMeta();
        meta.setDisplayName(name);
        meta.setLore(List.of(description, "", "§eClick to open"));
        hideVanillaTooltip(meta);
        item.setItemMeta(meta);
        return item;
    }

    private void hideVanillaTooltip(ItemMeta meta) {
        meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES, ItemFlag.HIDE_UNBREAKABLE,
                ItemFlag.HIDE_ENCHANTS, ItemFlag.HIDE_ADDITIONAL_TOOLTIP);
    }

    private ItemStack fallbackMenuBook() {
        ItemStack book = new ItemStack(Material.BOOK);
        ItemMeta m = book.getItemMeta();
        m.setDisplayName("§aMMO Menu");
        m.setLore(List.of("§7Open your profile & menus", "", "§eLeft/Right Click"));
        book.setItemMeta(m);
        return book;
    }
}
