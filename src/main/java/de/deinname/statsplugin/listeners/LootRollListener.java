package de.deinname.statsplugin.listeners;

import de.deinname.statsplugin.items.ItemStatKeys;
import de.deinname.statsplugin.items.ItemStatRoller;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.world.LootGenerateEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.List;

public class LootRollListener implements Listener {

    private final JavaPlugin plugin;
    private final ItemStatKeys keys;

    public LootRollListener(JavaPlugin plugin, ItemStatKeys keys) {
        this.plugin = plugin;
        this.keys = keys;
    }

    @EventHandler
    public void onLootGenerate(LootGenerateEvent e) {
        List<ItemStack> loot = e.getLoot();
        for (int i = 0; i < loot.size(); i++) {
            ItemStack it = loot.get(i);
            if (it == null) continue;

            // rollt nur, wenn STAT_RANGES im Item steckt (Template)
            ItemStack rolled = ItemStatRoller.rollIfNeeded(plugin, it, keys);
            loot.set(i, rolled);
        }
    }
}
