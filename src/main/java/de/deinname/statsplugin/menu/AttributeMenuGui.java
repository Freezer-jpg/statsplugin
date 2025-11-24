package de.deinname.statsplugin.menu;

import de.deinname.statsplugin.PlayerLevel;
import de.deinname.statsplugin.PlayerStats;
import de.deinname.statsplugin.StatsManager;
import de.deinname.statsplugin.currency.CurrencyManager;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.ArrayList;
import java.util.List;

public final class AttributeMenuGui {

    private final JavaPlugin plugin;
    private final StatsManager stats;
    private final CurrencyManager currency;
    private final StatsMenuGui backMenu;

    public AttributeMenuGui(JavaPlugin plugin, StatsManager stats, CurrencyManager currency, StatsMenuGui backMenu) {
        this.plugin = plugin;
        this.stats = stats;
        this.currency = currency;
        this.backMenu = backMenu;
    }

    public void open(Player p) {
        Inventory inv = Bukkit.createInventory(new AttributeMenuHolder(), 27, "§8Attributes");
        for (int i = 0; i < inv.getSize(); i++) inv.setItem(i, pane());

        inv.setItem(10, attrItem(Material.IRON_SWORD, "Strength", "§7+2 Health per point", p));
        inv.setItem(12, attrItem(Material.FEATHER, "Dexterity", "§7+2 Crit Damage per point", p));
        inv.setItem(14, attrItem(Material.BOOK, "Intelligence", "§7+2 Mana per point", p));
        inv.setItem(16, attrItem(Material.ENCHANTED_BOOK, "Wisdom", "§7+2 Mana per point", p));

        inv.setItem(22, respecItem(p));
        inv.setItem(18, backItem());

        p.openInventory(inv);
    }

    private ItemStack pane() {
        ItemStack it = new ItemStack(Material.BLACK_STAINED_GLASS_PANE);
        ItemMeta m = it.getItemMeta();
        m.setDisplayName(" ");
        it.setItemMeta(m);
        return it;
    }

    private ItemStack backItem() {
        ItemStack it = new ItemStack(Material.ARROW);
        ItemMeta m = it.getItemMeta();
        m.displayName(Component.text("Back", NamedTextColor.YELLOW).decoration(TextDecoration.ITALIC, false));
        it.setItemMeta(m);
        return it;
    }

    private ItemStack attrItem(Material mat, String name, String bonusLine, Player p) {
        PlayerStats s = stats.getStats(p);
        PlayerLevel lvl = stats.getLevel(p);

        int val = switch (name.toLowerCase()) {
            case "strength" -> (int) Math.round(s.getBaseStrength());
            case "dexterity" -> (int) Math.round(s.getBaseDexterity());
            case "intelligence" -> (int) Math.round(s.getBaseIntelligence());
            case "wisdom" -> (int) Math.round(s.getBaseWisdom());
            default -> 0;
        };

        ItemStack it = new ItemStack(mat);
        ItemMeta m = it.getItemMeta();
        m.displayName(Component.text(name, NamedTextColor.GREEN).decoration(TextDecoration.ITALIC, false));

        List<Component> lore = new ArrayList<>();
        lore.add(Component.text("Value: ", NamedTextColor.GRAY).decoration(TextDecoration.ITALIC, false)
                .append(Component.text(val, NamedTextColor.AQUA).decoration(TextDecoration.ITALIC, false)));
        lore.add(Component.text(bonusLine, NamedTextColor.GRAY).decoration(TextDecoration.ITALIC, false));
        lore.add(Component.empty());
        lore.add(Component.text("Unspent Points: ", NamedTextColor.GRAY).decoration(TextDecoration.ITALIC, false)
                .append(Component.text(lvl.getSkillPoints(), NamedTextColor.YELLOW).decoration(TextDecoration.ITALIC, false)));
        lore.add(Component.empty());
        lore.add(Component.text("Left-click: +1", NamedTextColor.YELLOW).decoration(TextDecoration.ITALIC, false));
        lore.add(Component.text("Shift-click: +5", NamedTextColor.YELLOW).decoration(TextDecoration.ITALIC, false));
        m.lore(lore);
        it.setItemMeta(m);
        return it;
    }

    private ItemStack respecItem(Player p) {
        int cost = plugin.getConfig().getInt("respec.cost.bronze", 1000);
        ItemStack it = new ItemStack(Material.NETHER_STAR);
        ItemMeta m = it.getItemMeta();
        m.displayName(Component.text("Reset Attributes", NamedTextColor.RED).decoration(TextDecoration.ITALIC, false));
        List<Component> lore = new ArrayList<>();
        lore.add(Component.text("Refunds all spent attribute points.", NamedTextColor.GRAY).decoration(TextDecoration.ITALIC, false));
        lore.add(Component.text("Cost: ", NamedTextColor.GRAY).decoration(TextDecoration.ITALIC, false)
                .append(Component.text(cost + " Bronze", NamedTextColor.GOLD).decoration(TextDecoration.ITALIC, false)));
        lore.add(Component.empty());
        lore.add(Component.text("Click to reset", NamedTextColor.YELLOW).decoration(TextDecoration.ITALIC, false));
        m.lore(lore);
        it.setItemMeta(m);
        return it;
    }

    public void back(Player p) {
        backMenu.open(p);
    }
}
