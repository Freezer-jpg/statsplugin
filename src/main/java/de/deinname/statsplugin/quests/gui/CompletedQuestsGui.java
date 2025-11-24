package de.deinname.statsplugin.quests.gui;

import de.deinname.statsplugin.quests.QuestDefinition;
import de.deinname.statsplugin.quests.QuestManager;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.*;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.ArrayList;
import java.util.List;

public final class CompletedQuestsGui {

    private final QuestManager quests;

    public CompletedQuestsGui(QuestManager quests) {
        this.quests = quests;
    }

    public void open(Player p) {
        Inventory inv = Bukkit.createInventory(new CompletedQuestsHolder(), 54, "§8Completed Quests");

        ItemStack dark = darkPane();
        for (int i = 0; i < inv.getSize(); i++) inv.setItem(i, dark);

        // back button
        inv.setItem(49, back());

        List<QuestDefinition> completed = new ArrayList<>();
        for (QuestDefinition def : quests.allDefs()) {
            if (quests.isCompleted(p.getUniqueId(), def.id())) completed.add(def);
        }

        if (completed.isEmpty()) {
            inv.setItem(22, empty());
            p.openInventory(inv);
            return;
        }

        int slot = 10;
        for (QuestDefinition def : completed) {
            if (slot >= inv.getSize()) break;

            ItemStack it = new ItemStack(Material.MAP);
            ItemMeta m = it.getItemMeta();
            m.setDisplayName("§a" + def.title());
            m.setLore(List.of(
                    "§7" + def.description(),
                    "",
                    "§bStatus: §aCompleted"
            ));
            it.setItemMeta(m);

            inv.setItem(slot, it);

            slot++;
            if (slot % 9 == 8) slot += 2; // skip borders a bit
        }

        p.openInventory(inv);
    }

    private ItemStack darkPane() {
        ItemStack it = new ItemStack(Material.BLACK_STAINED_GLASS_PANE);
        ItemMeta m = it.getItemMeta();
        m.setDisplayName(" ");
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

    private ItemStack empty() {
        ItemStack it = new ItemStack(Material.GRAY_DYE);
        ItemMeta m = it.getItemMeta();
        m.setDisplayName("§7No completed quests");
        m.setLore(List.of("§8Complete quests to see them here."));
        it.setItemMeta(m);
        return it;
    }
}
