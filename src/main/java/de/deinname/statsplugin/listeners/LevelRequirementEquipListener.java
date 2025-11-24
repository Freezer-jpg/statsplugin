package de.deinname.statsplugin.listeners;

import de.deinname.statsplugin.StatsManager;
import de.deinname.statsplugin.items.ItemStatKeys;
import de.deinname.statsplugin.items.ItemStatUtils;
import de.deinname.statsplugin.util.ChatStacker;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockDispenseArmorEvent;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerSwapHandItemsEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.java.JavaPlugin;

/**
 * Prevents equipping armor (and offhand) if the player doesn't meet the required level.
 * Weapons can't always be prevented from being held, so those are handled in combat listeners.
 */
public final class LevelRequirementEquipListener implements Listener {

    private final JavaPlugin plugin;
    private final StatsManager stats;
    private final ItemStatKeys keys;
    private final ChatStacker chat;

    public LevelRequirementEquipListener(JavaPlugin plugin, StatsManager stats, ItemStatKeys keys, ChatStacker chat) {
        this.plugin = plugin;
        this.stats = stats;
        this.keys = keys;
        this.chat = chat;
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onArmorEquipByClick(InventoryClickEvent e) {
        if (!(e.getWhoClicked() instanceof Player p)) return;

        // armor slots are 36-39 in player inventory view; offhand is 40
        int raw = e.getRawSlot();
        if (!(raw >= 5 && raw <= 8) && raw != 45) {
            // Depending on view type, raw slots differ. Also check by slot type when possible.
            // We'll still handle by target slot item type below.
        }

        ItemStack cursor = e.getCursor();
        ItemStack current = e.getCurrentItem();
        Inventory inv = e.getInventory();

        // If the player is placing an item into an armor slot.
        if (e.getSlotType() == org.bukkit.event.inventory.InventoryType.SlotType.ARMOR) {
            if (cursor != null && cursor.getType() != Material.AIR) {
                if (isUnderLevel(p, cursor)) {
                    e.setCancelled(true);
                    p.updateInventory();
                    return;
                }
            }
        }

        // Shift-click: tries to auto-equip armor
        if (e.isShiftClick() && current != null && current.getType() != Material.AIR) {
            if (looksLikeArmor(current) && isUnderLevel(p, current)) {
                e.setCancelled(true);
                p.updateInventory();
            }
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onArmorEquipByDrag(InventoryDragEvent e) {
        if (!(e.getWhoClicked() instanceof Player p)) return;
        ItemStack item = e.getOldCursor();
        if (item == null || item.getType() == Material.AIR) return;
        if (!looksLikeArmor(item)) return;
        if (isUnderLevel(p, item)) {
            e.setCancelled(true);
            p.updateInventory();
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onRightClickEquip(PlayerInteractEvent e) {
        if (e.getHand() != EquipmentSlot.HAND) return;
        Player p = e.getPlayer();
        ItemStack item = p.getInventory().getItemInMainHand();
        if (item == null || item.getType() == Material.AIR) return;
        if (!looksLikeArmor(item)) return;
        if (isUnderLevel(p, item)) {
            e.setCancelled(true);
            p.updateInventory();
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onSwapToOffhand(PlayerSwapHandItemsEvent e) {
        Player p = e.getPlayer();
        ItemStack off = e.getMainHandItem();
        if (off == null || off.getType() == Material.AIR) return;
        // If the item has a required level, we block equipping into offhand.
        Integer req = ItemStatUtils.readRequiredLevel(off, keys);
        if (req != null && req > 0) {
            int lvl = stats.getLevel(p).getLevel();
            if (lvl < req) {
                e.setCancelled(true);
                chat.send(p, "§cRequires Level §e" + req + "§c.");
                p.updateInventory();
            }
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onDispenseArmor(BlockDispenseArmorEvent e) {
        if (!(e.getTargetEntity() instanceof Player p)) return;
        ItemStack item = e.getItem();
        if (item == null || item.getType() == Material.AIR) return;
        if (!looksLikeArmor(item)) return;
        if (isUnderLevel(p, item)) {
            e.setCancelled(true);
        }
    }

    private boolean isUnderLevel(Player p, ItemStack item) {
        Integer req = ItemStatUtils.readRequiredLevel(item, keys);
        if (req == null || req <= 0) return false;
        int lvl = stats.getLevel(p).getLevel();
        if (lvl >= req) return false;
        chat.send(p, "§cRequires Level §e" + req + "§c.");
        return true;
    }

    private boolean looksLikeArmor(ItemStack item) {
        Material t = item.getType();
        String n = t.name();
        return n.endsWith("_HELMET") || n.endsWith("_CHESTPLATE") || n.endsWith("_LEGGINGS") || n.endsWith("_BOOTS")
                || n.equals("ELYTRA");
    }
}
