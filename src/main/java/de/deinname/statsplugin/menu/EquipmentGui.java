package de.deinname.statsplugin.menu;

import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.List;

public final class EquipmentGui {

    private final EquipmentStorage storage;

    public EquipmentGui(EquipmentStorage storage) {
        this.storage = storage;
    }

    public void open(Player p) {
        Inventory inv = Bukkit.createInventory(new EquipmentHolder(), 54, "§8Equipment");

        ItemStack dark = darkPane();
        for (int i = 0; i < inv.getSize(); i++) inv.setItem(i, dark);

        // Armor from real inventory
        inv.setItem(10, p.getInventory().getHelmet() != null ? p.getInventory().getHelmet() : empty("Empty Helmet Slot"));
        inv.setItem(19, p.getInventory().getChestplate() != null ? p.getInventory().getChestplate() : empty("Empty Chestplate Slot"));
        inv.setItem(28, p.getInventory().getLeggings() != null ? p.getInventory().getLeggings() : empty("Empty Leggings Slot"));
        inv.setItem(37, p.getInventory().getBoots() != null ? p.getInventory().getBoots() : empty("Empty Boots Slot"));

        // Extra equipment from storage
        for (int slot : EquipmentLayout.SLOTS.keySet()) {
            if (slot == 10 || slot == 19 || slot == 28 || slot == 37) continue;
            ItemStack it = storage.get(p.getUniqueId(), slot);
            inv.setItem(slot, it != null ? it : empty(emptyName(slot)));
        }

        // back button
        inv.setItem(49, back());

        p.openInventory(inv);
    }

    private ItemStack darkPane() {
        ItemStack it = new ItemStack(Material.BLACK_STAINED_GLASS_PANE);
        ItemMeta m = it.getItemMeta();
        m.setDisplayName(" ");
        it.setItemMeta(m);
        return it;
    }

    private ItemStack empty(String name) {
        ItemStack it = new ItemStack(Material.GRAY_STAINED_GLASS_PANE);
        ItemMeta m = it.getItemMeta();
        m.setDisplayName("§7" + name);
        m.setLore(List.of("§8Place a matching item here"));
        it.setItemMeta(m);
        return it;
    }

    private ItemStack back() {
        ItemStack it = new ItemStack(Material.ARROW);
        ItemMeta m = it.getItemMeta();
        m.setDisplayName("§aBack");
        it.setItemMeta(m);
        return it;
    }

    private String emptyName(int slot) {
        return switch (slot) {
            case 13, 14 -> "Empty Ring Slot";
            case 22 -> "Empty Amulet Slot";
            case 24 -> "Empty Glider Slot";
            case 31 -> "Empty Gloves Slot";
            case 32 -> "Empty Belt Slot";
            case 33 -> "Empty Backpack Slot";
            case 40, 41, 42, 43 -> "Empty Talisman Slot";
            default -> "Empty Slot";
        };
    }
}
