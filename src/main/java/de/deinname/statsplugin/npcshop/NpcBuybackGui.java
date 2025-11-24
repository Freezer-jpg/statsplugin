package de.deinname.statsplugin.npcshop;

import de.deinname.statsplugin.currency.CurrencyManager;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.ArrayList;
import java.util.List;

public final class NpcBuybackGui {

    public static final String TITLE = "§8Buyback";

    private final JavaPlugin plugin;
    private final CurrencyManager currency;
    private final NpcBuybackRepository repo;

    private final org.bukkit.NamespacedKey KEY_ENTRY;

    public NpcBuybackGui(JavaPlugin plugin, CurrencyManager currency, NpcBuybackRepository repo) {
        this.plugin = plugin;
        this.currency = currency;
        this.repo = repo;
        this.KEY_ENTRY = new org.bukkit.NamespacedKey(plugin, "npc_buyback_entry");
    }

    public boolean isTitle(String title) {
        return title != null && title.startsWith(TITLE);
    }

    public void open(Player p) {
        Inventory inv = Bukkit.createInventory(p, 54, TITLE);

        var entries = repo.list(p.getUniqueId());
        int slot = 0;
        long now = System.currentTimeMillis();

        for (var e : entries) {
            if (slot >= 45) break;

            ItemStack icon = e.item().clone();
            ItemMeta meta = icon.getItemMeta();
            if (meta != null) {
                List<String> lore = meta.hasLore() ? new ArrayList<>(meta.getLore()) : new ArrayList<>();
                lore.add(" ");
                lore.add("§7Price: " + formatBronze(e.priceBronze()));
                long leftMs = Math.max(0L, e.expiresAt() - now);
                lore.add("§7Expires in: §f" + formatTime(leftMs));
                lore.add(" ");
                lore.add("§eClick to buy back");
                meta.setLore(lore);
                meta.getPersistentDataContainer().set(KEY_ENTRY, PersistentDataType.LONG, e.id());
                icon.setItemMeta(meta);
            }

            inv.setItem(slot++, icon);
        }

        inv.setItem(49, button(Material.BARRIER, "§cClose", List.of("§7Close buyback")));
        for (int i = 45; i < 54; i++) if (inv.getItem(i) == null) inv.setItem(i, filler());

        p.openInventory(inv);
    }

    public void handleClick(Player p, ItemStack clicked) {
        if (clicked == null || clicked.getType() == Material.AIR) return;

        if (clicked.getType() == Material.BARRIER) {
            p.closeInventory();
            return;
        }

        var meta = clicked.getItemMeta();
        if (meta == null) return;

        Long id = meta.getPersistentDataContainer().get(KEY_ENTRY, PersistentDataType.LONG);
        if (id == null) return;

        var entry = repo.take(p.getUniqueId(), id);
        if (entry == null) {
            p.sendMessage("§cThat buyback entry is no longer available.");
            open(p);
            return;
        }

        long price = entry.priceBronze();
        if (!currency.removeBronze(p, price)) {
            // put back if not enough coins
            repo.add(p.getUniqueId(), entry.item(), entry.priceBronze());
            p.sendMessage("§cYou do not have enough coins.");
            p.playSound(p.getLocation(), Sound.ENTITY_VILLAGER_NO, 1f, 1f);
            open(p);
            return;
        }

        var left = p.getInventory().addItem(entry.item());
        if (!left.isEmpty()) {
            left.values().forEach(x -> p.getWorld().dropItemNaturally(p.getLocation(), x));
        }

        p.sendMessage("§aBought back for " + formatBronze(price) + "§a.");
        p.playSound(p.getLocation(), Sound.ENTITY_ITEM_PICKUP, 1f, 1.2f);
        open(p);
    }

    private static ItemStack button(Material mat, String name, List<String> lore) {
        ItemStack it = new ItemStack(mat);
        ItemMeta meta = it.getItemMeta();
        meta.setDisplayName(name);
        meta.setLore(lore);
        it.setItemMeta(meta);
        return it;
    }

    private static ItemStack filler() {
        ItemStack it = new ItemStack(Material.BLACK_STAINED_GLASS_PANE);
        ItemMeta meta = it.getItemMeta();
        meta.setDisplayName(" ");
        it.setItemMeta(meta);
        return it;
    }

    private String formatBronze(long bronze) {
        return currency.formatter().legacy(bronze);
    }

    private static String formatTime(long ms) {
        long s = ms / 1000L;
        long m = s / 60L;
        long h = m / 60L;
        long d = h / 24L;
        m %= 60L;
        h %= 24L;

        if (d > 0) return d + "d " + h + "h";
        if (h > 0) return h + "h " + m + "m";
        return Math.max(1, m) + "m";
    }
}
