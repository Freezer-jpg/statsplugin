package de.deinname.statsplugin.quests.npc;

import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;

import java.util.ArrayList;
import java.util.List;

public final class QuestNpcAdminGui implements Listener {

    private final QuestNpcManager npcs;

    public QuestNpcAdminGui(QuestNpcManager npcs) {
        this.npcs = npcs;
    }

    public void open(Player player) {
        Inventory inventory = Bukkit.createInventory(new QuestNpcAdminHolder(), 54, "§0Quest NPC Admin");
        ItemStack filler = item(Material.BLACK_STAINED_GLASS_PANE, " ", List.of());
        for (int slot = 0; slot < inventory.getSize(); slot++) inventory.setItem(slot, filler);

        int slot = 0;
        for (QuestNpcDefinition definition : npcs.all()) {
            if (slot >= 45) break;
            inventory.setItem(slot++, npcItem(definition));
        }
        inventory.setItem(45, item(Material.EMERALD, "§aCreate NPC",
                List.of("§7Use:", "§f/questnpc create <id> [type] [name]")));
        inventory.setItem(49, item(Material.REPEATER, "§eReload / Respawn All",
                List.of("§7Reload physical NPCs from quest_npcs.yml.", "", "§eClick")));
        inventory.setItem(53, item(Material.BARRIER, "§cClose", List.of("§7Close this menu.")));
        player.openInventory(inventory);
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onClick(InventoryClickEvent event) {
        if (!(event.getWhoClicked() instanceof Player player)) return;
        if (!(event.getView().getTopInventory().getHolder() instanceof QuestNpcAdminHolder)) return;
        event.setCancelled(true);

        int slot = event.getRawSlot();
        if (slot == 49) {
            npcs.reload();
            open(player);
            return;
        }
        if (slot == 53) {
            player.closeInventory();
            return;
        }
        ItemStack clicked = event.getCurrentItem();
        if (clicked == null || !clicked.hasItemMeta()) return;
        String npcId = clicked.getItemMeta().getPersistentDataContainer()
                .get(npcs.KEY_ADMIN_NPC_ID, PersistentDataType.STRING);
        if (npcId == null) return;

        if (event.getClick() == ClickType.RIGHT) {
            npcs.delete(npcId);
            player.sendMessage("§cDeleted quest NPC: §f" + npcId);
            open(player);
        } else if (event.getClick().isShiftClick()) {
            npcs.respawn(npcId);
            player.sendMessage("§eRespawned quest NPC: §f" + npcId);
            open(player);
        } else {
            Entity entity = npcs.entity(npcId);
            QuestNpcDefinition definition = npcs.definition(npcId);
            if (entity != null) player.teleport(entity);
            else if (definition != null && definition.location() != null) player.teleport(definition.location());
        }
    }

    private ItemStack npcItem(QuestNpcDefinition definition) {
        List<String> lore = new ArrayList<>();
        lore.add("§7Logical NPC: §f" + definition.logicalNpc());
        lore.add("§7Type: §f" + definition.entityType().name());
        lore.add("§7Visibility default: §f" + npcs.visibilityDefault(definition.npcId()));
        lore.add("§7World: §f" + definition.worldName());
        lore.add("§7Location: §f" + format(definition.x()) + ", " + format(definition.y()) + ", " + format(definition.z()));
        lore.add("");
        lore.add("§eLeft-click: Teleport");
        lore.add("§eShift-click: Respawn");
        lore.add("§cRight-click: Delete");
        ItemStack item = item(Material.VILLAGER_SPAWN_EGG, "§a" + definition.npcId(), lore);
        ItemMeta meta = item.getItemMeta();
        meta.getPersistentDataContainer().set(npcs.KEY_ADMIN_NPC_ID, PersistentDataType.STRING, definition.npcId());
        item.setItemMeta(meta);
        return item;
    }

    private ItemStack item(Material material, String name, List<String> lore) {
        ItemStack item = new ItemStack(material);
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            meta.setDisplayName(name);
            meta.setLore(lore);
            item.setItemMeta(meta);
        }
        return item;
    }

    private String format(double value) {
        return String.format("%.1f", value);
    }
}
