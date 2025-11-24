package de.deinname.statsplugin.dungeons;

import de.deinname.statsplugin.loot.LootTableManager;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.block.Block;
import org.bukkit.block.Chest;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.block.Action;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;

import java.util.*;

public class DungeonChestListener implements Listener {

    private final LootTableManager lootManager;
    private final NamespacedKey KEY_DUNGEON_CHEST;

    // chestKey -> (playerUuid -> gespeicherte Items)
    private final Map<String, Map<UUID, ItemStack[]>> chestLoot = new HashMap<>();

    public DungeonChestListener(LootTableManager lootManager,
                                NamespacedKey keyDungeonChest,
                                NamespacedKey keyAlreadyRolled /* wird nicht mehr genutzt */) {
        this.lootManager = lootManager;
        this.KEY_DUNGEON_CHEST = keyDungeonChest;
    }

    // Kleiner Holder, damit wir beim Close wissen, zu welcher Chest + welchem Spieler das Inventar gehört
    private static class DungeonChestHolder implements InventoryHolder {
        final String chestKey;
        final UUID playerId;

        private Inventory inv; // wird nachträglich gesetzt

        DungeonChestHolder(String chestKey, UUID playerId) {
            this.chestKey = chestKey;
            this.playerId = playerId;
        }

        @Override
        public Inventory getInventory() {
            return inv;
        }

        public void setInventory(Inventory inv) {
            this.inv = inv;
        }
    }

    private String chestKey(Block b) {
        return b.getWorld().getName() + ":" + b.getX() + ":" + b.getY() + ":" + b.getZ();
    }

    @EventHandler(priority = EventPriority.NORMAL, ignoreCancelled = true)
    public void onChestOpen(PlayerInteractEvent e) {
        if (e.getAction() != Action.RIGHT_CLICK_BLOCK) return;
        if (e.getHand() != org.bukkit.inventory.EquipmentSlot.HAND) return;
        if (e.getClickedBlock() == null) return;

        Block b = e.getClickedBlock();
        if (b.getType() != Material.CHEST && b.getType() != Material.TRAPPED_CHEST) return;
        if (!(b.getState() instanceof Chest chest)) return;

        PersistentDataContainer pdc = chest.getPersistentDataContainer();
        String tableName = pdc.get(KEY_DUNGEON_CHEST, PersistentDataType.STRING);
        if (tableName == null || tableName.isEmpty()) {
            // keine Dungeon-Chest
            return;
        }

        Player p = e.getPlayer();
        e.setCancelled(true); // eigenes Inventar statt echter Chest

        String key = chestKey(b);
        UUID pid = p.getUniqueId();

        Map<UUID, ItemStack[]> perPlayer = chestLoot.computeIfAbsent(key, k -> new HashMap<>());
        ItemStack[] stored = perPlayer.get(pid);

        // Holder anlegen
        DungeonChestHolder holder = new DungeonChestHolder(key, pid);
        // Größe 27 = eine kleine Kiste (kannst du später anpassen, wenn du Double-Chests willst)
        Inventory inv = Bukkit.createInventory(holder, 27, "Dungeon Chest");
        holder.setInventory(inv);

        if (stored == null) {
            // Erster Besuch dieses Spielers -> Loot generieren
            List<ItemStack> items = lootManager.generate(tableName);

            // Alle Slot-Indices sammeln und mischen
            java.util.List<Integer> slots = new java.util.ArrayList<>();
            for (int i = 0; i < inv.getSize(); i++) {
                slots.add(i);
            }
            java.util.Collections.shuffle(slots);

            int idx = 0;
            for (ItemStack it : items) {
                if (it == null) continue;
                if (idx >= slots.size()) break; // Inventar voll
                int slotIndex = slots.get(idx++);
                inv.setItem(slotIndex, it);
            }

            perPlayer.put(pid, inv.getContents());
        } else {
            // Loot dieses Spielers wiederherstellen
            inv.setContents(stored);
        }

        p.openInventory(inv);
    }

    @EventHandler
    public void onInventoryClose(InventoryCloseEvent e) {
        Inventory inv = e.getInventory();
        if (!(inv.getHolder() instanceof DungeonChestHolder holder)) return;

        // Inhalt zurückspeichern
        String key = holder.chestKey;
        UUID pid = holder.playerId;

        Map<UUID, ItemStack[]> perPlayer = chestLoot.computeIfAbsent(key, k -> new HashMap<>());
        perPlayer.put(pid, inv.getContents());
    }
}
