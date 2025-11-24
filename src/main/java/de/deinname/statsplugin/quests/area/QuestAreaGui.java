package de.deinname.statsplugin.quests.area;

import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.List;

public final class QuestAreaGui implements Listener {
    private final QuestAreaManager areas;

    public QuestAreaGui(QuestAreaManager areas) {
        this.areas = areas;
    }

    public void open(Player player) {
        Inventory inventory = Bukkit.createInventory(new ListHolder(), 54, "§8Quest Areas");
        fill(inventory);
        int slot = 0;
        for (QuestArea area : areas.all()) {
            if (slot >= 45) break;
            ItemStack icon = item(area.enabled() ? Material.LIME_DYE : Material.GRAY_DYE,
                    (area.enabled() ? "§a" : "§7") + area.id(),
                    List.of("§7" + area.name(), "§7World: §f" + area.worldName(), "", "§eClick to edit"));
            inventory.setItem(slot++, icon);
        }
        player.openInventory(inventory);
    }

    private void openEdit(Player player, QuestArea area) {
        Inventory inventory = Bukkit.createInventory(new EditHolder(area.id()), 27, "§8Area: " + area.id());
        fill(inventory);
        inventory.setItem(10, item(Material.ENDER_PEARL, "§aTeleport", List.of("§7Teleport to the area center.")));
        inventory.setItem(11, item(Material.LIME_CONCRETE, "§aSet Pos 1", List.of("§7Use your current location.")));
        inventory.setItem(12, item(Material.RED_CONCRETE, "§cSet Pos 2", List.of("§7Use your current location.")));
        inventory.setItem(14, item(area.enabled() ? Material.LIME_DYE : Material.GRAY_DYE,
                area.enabled() ? "§aEnabled" : "§7Disabled", List.of("§eClick to toggle.")));
        inventory.setItem(15, item(Material.END_ROD, "§bShow Outline", List.of("§7Show particles to you once.")));
        inventory.setItem(16, item(Material.BARRIER, "§cDelete Area", List.of("§cShift-click to permanently delete.")));
        inventory.setItem(22, item(Material.ARROW, "§aBack", List.of()));
        player.openInventory(inventory);
    }

    @EventHandler
    public void onClick(InventoryClickEvent event) {
        if (!(event.getWhoClicked() instanceof Player player)) return;
        if (event.getInventory().getHolder() instanceof ListHolder) {
            event.setCancelled(true);
            ItemStack clicked = event.getCurrentItem();
            if (clicked == null || !clicked.hasItemMeta() || clicked.getItemMeta().getDisplayName().equals(" ")) return;
            QuestArea area = areas.get(org.bukkit.ChatColor.stripColor(clicked.getItemMeta().getDisplayName()));
            if (area != null) openEdit(player, area);
            return;
        }
        if (!(event.getInventory().getHolder() instanceof EditHolder holder)) return;
        event.setCancelled(true);
        QuestArea area = areas.get(holder.areaId());
        if (area == null) {
            open(player);
            return;
        }
        switch (event.getRawSlot()) {
            case 10 -> {
                org.bukkit.World world = Bukkit.getWorld(area.worldName());
                if (world != null) player.teleport(area.center(world));
            }
            case 11 -> {
                areas.put(area.withPos1(player.getLocation()));
                openEdit(player, areas.get(area.id()));
            }
            case 12 -> {
                areas.put(area.withPos2(player.getLocation()));
                openEdit(player, areas.get(area.id()));
            }
            case 14 -> {
                areas.put(area.withEnabled(!area.enabled()));
                openEdit(player, areas.get(area.id()));
            }
            case 15 -> areas.showOutline(player, area);
            case 16 -> {
                if (event.isShiftClick()) {
                    areas.delete(area.id());
                    open(player);
                } else {
                    player.sendMessage("§cShift-click the delete button to confirm.");
                }
            }
            case 22 -> open(player);
            default -> {
            }
        }
    }

    private void fill(Inventory inventory) {
        ItemStack filler = item(Material.BLACK_STAINED_GLASS_PANE, " ", List.of());
        for (int slot = 0; slot < inventory.getSize(); slot++) inventory.setItem(slot, filler);
    }

    private ItemStack item(Material material, String name, List<String> lore) {
        ItemStack item = new ItemStack(material);
        ItemMeta meta = item.getItemMeta();
        meta.setDisplayName(name);
        meta.setLore(lore);
        item.setItemMeta(meta);
        return item;
    }

    private static final class ListHolder implements InventoryHolder {
        @Override public Inventory getInventory() { return null; }
    }

    private record EditHolder(String areaId) implements InventoryHolder {
        @Override public Inventory getInventory() { return null; }
    }
}
