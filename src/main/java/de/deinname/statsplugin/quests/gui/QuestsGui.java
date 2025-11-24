package de.deinname.statsplugin.quests.gui;

import de.deinname.statsplugin.quests.QuestDefinition;
import de.deinname.statsplugin.quests.QuestManager;
import de.deinname.statsplugin.quests.QuestObjectiveDefinition;
import de.deinname.statsplugin.quests.QuestProgress;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;

import java.util.ArrayList;
import java.util.List;

public final class QuestsGui {
    private final QuestManager quests;
    private final QuestGuiKeys keys;

    public static final int COMPLETED_BUTTON_SLOT = 26;
    public static final int BACK_BUTTON_SLOT = 18;

    public QuestsGui(QuestManager quests, QuestGuiKeys keys) {
        this.quests = quests;
        this.keys = keys;
    }

    public void open(Player player) {
        quests.refreshPersistentObjectives(player);
        Inventory inventory = Bukkit.createInventory(new QuestsHolder(), 27, "§8Quests");
        ItemStack dark = darkPane();
        for (int i = 0; i < inventory.getSize(); i++) inventory.setItem(i, dark);
        inventory.setItem(BACK_BUTTON_SLOT, backButton());
        inventory.setItem(COMPLETED_BUTTON_SLOT, completedButton());

        int slot = 10;
        boolean any = false;
        for (var entry : quests.getProgressMapUnsafe(player.getUniqueId()).entrySet()) {
            QuestProgress progress = entry.getValue();
            if (progress.completed()) continue;
            QuestDefinition definition = quests.def(entry.getKey());
            if (definition == null) continue;

            any = true;
            inventory.setItem(slot, questItem(player, definition));
            slot++;
            if (slot >= inventory.getSize()) break;
            if (slot == COMPLETED_BUTTON_SLOT || slot == BACK_BUTTON_SLOT) slot++;
        }
        if (!any) inventory.setItem(13, emptyInfo());
        player.openInventory(inventory);
    }

    private ItemStack questItem(Player player, QuestDefinition definition) {
        ItemStack item = new ItemStack(Material.PAPER);
        ItemMeta meta = item.getItemMeta();
        if (meta == null) return item;

        boolean tracked = quests.isTracked(player.getUniqueId(), definition.id());
        boolean claimable = quests.isReadyToClaim(player.getUniqueId(), definition.id());
        meta.setDisplayName(claimable
                ? "§6" + definition.title()
                : (tracked ? "§b★ " : "§a") + definition.title());

        List<String> lore = new ArrayList<>();
        lore.add("§7" + definition.description());
        lore.add("");
        if (claimable) {
            lore.add("§aStatus: §fReady to Claim");
            lore.add("");
            lore.add("§eClick to open rewards");
        } else if (quests.currentObjectives(player.getUniqueId(), definition.id()).isEmpty()) {
            lore.add("§7Progress: §f" + quests.getAmount(player.getUniqueId(), definition.id())
                    + "/" + definition.goalAmount());
        } else {
            for (QuestObjectiveDefinition objective : quests.currentObjectives(player.getUniqueId(), definition.id())) {
                int current = quests.getDisplayObjectiveAmount(player, definition.id(), objective);
                lore.add("§7" + objective.displayName() + ": §f" + current + "/" + objective.requiredAmount());
            }
        }
        if (!claimable) {
            lore.add("");
            lore.add(tracked ? "§eClick to untrack" : "§eClick to track");
            lore.add("§8(You can track up to 3 quests)");
        }
        meta.setLore(lore);
        meta.getPersistentDataContainer().set(keys.questIdKey, PersistentDataType.STRING, definition.id());
        item.setItemMeta(meta);
        return item;
    }

    private ItemStack backButton() {
        return item(Material.ARROW, "§aBack", List.of("§7Return to menu", "", "§eClick"));
    }

    private ItemStack completedButton() {
        return item(Material.WRITTEN_BOOK, "§aCompleted Quests",
                List.of("§7View quests you have finished", "", "§eClick to open"));
    }

    private ItemStack emptyInfo() {
        return item(Material.GRAY_DYE, "§7No active quests", List.of("§8Talk to quest NPCs to accept quests."));
    }

    private ItemStack darkPane() {
        return item(Material.BLACK_STAINED_GLASS_PANE, " ", List.of());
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
}
