package de.deinname.statsplugin.menu;

import de.deinname.statsplugin.PlayerLevel;
import de.deinname.statsplugin.StatsManager;
import de.deinname.statsplugin.currency.CurrencyManager;
import de.deinname.statsplugin.util.ChatStacker;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.java.JavaPlugin;

public final class AttributeMenuListener implements Listener {

    private final JavaPlugin plugin;
    private final StatsManager stats;
    private final CurrencyManager currency;
    private final AttributeMenuGui gui;
    private final ChatStacker chat;

    public AttributeMenuListener(JavaPlugin plugin, StatsManager stats, CurrencyManager currency, AttributeMenuGui gui, ChatStacker chat) {
        this.plugin = plugin;
        this.stats = stats;
        this.currency = currency;
        this.gui = gui;
        this.chat = chat;
    }

    @EventHandler
    public void onClick(InventoryClickEvent e) {
        InventoryHolder holder = e.getInventory().getHolder();
        if (!(holder instanceof AttributeMenuHolder)) return;

        e.setCancelled(true);
        if (!(e.getWhoClicked() instanceof Player p)) return;

        ItemStack clicked = e.getCurrentItem();
        if (clicked == null || clicked.getType().isAir()) return;

        Material t = clicked.getType();
        if (t == Material.ARROW) {
            gui.back(p);
            return;
        }

        PlayerLevel lvl = stats.getLevel(p);

        int add = e.isShiftClick() ? 5 : 1;

        if (t == Material.IRON_SWORD) {
            spend(p, lvl, "strength", add);
            return;
        }
        if (t == Material.FEATHER) {
            spend(p, lvl, "dexterity", add);
            return;
        }
        if (t == Material.BOOK) {
            spend(p, lvl, "intelligence", add);
            return;
        }
        if (t == Material.ENCHANTED_BOOK) {
            spend(p, lvl, "wisdom", add);
            return;
        }

        if (t == Material.NETHER_STAR) {
            int cost = plugin.getConfig().getInt("respec.cost.bronze", 1000);
            long have = currency.getBronze(p.getUniqueId());
            if (have < cost) {
                chat.send(p, "§cNot enough Bronze. Need §e" + cost + "§c.");
                return;
            }
            int refunded = lvl.resetAttributePoints();
            if (refunded <= 0) {
                chat.send(p, "§eYou have no spent attribute points.");
                return;
            }

            currency.removeBronze(p, cost);
            stats.applyHealth(p);
            stats.applySpeed(p);
            chat.send(p, "§aAttributes reset. Refunded §e" + refunded + "§a point(s). §7(-" + cost + " Bronze)");
            gui.open(p);
        }
    }

    private void spend(Player p, PlayerLevel lvl, String attr, int amount) {
        int have = lvl.getSkillPoints();
        int use = Math.min(have, amount);
        if (use <= 0) {
            chat.send(p, "§cNo unspent points.");
            return;
        }

        boolean ok = lvl.allocateSkillPoint(attr, use);
        if (!ok) return;
        stats.applyHealth(p);
        stats.applySpeed(p);
        gui.open(p);
    }
}
