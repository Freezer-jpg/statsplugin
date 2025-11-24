package de.deinname.statsplugin.teleporters;

import de.deinname.statsplugin.currency.CurrencyManager;
import de.deinname.statsplugin.menu.StatsMenuGui;
import de.deinname.statsplugin.npcshop.ConfigTemplateItemProvider;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

public final class TeleporterGui {
    public static final int PAGE_SIZE = 36;
    private final JavaPlugin plugin;
    private final TeleporterManager teleporters;
    private final TeleporterProgressStorage progress;
    private final CurrencyManager currency;
    private final StatsMenuGui back;
    private final NamespacedKey keyId;
    private final NamespacedKey keyPage;
    private final ConfigTemplateItemProvider templates;

    public TeleporterGui(JavaPlugin plugin, TeleporterManager teleporters,
                         TeleporterProgressStorage progress, CurrencyManager currency,
                         StatsMenuGui back) {
        this.plugin = plugin;
        this.teleporters = teleporters;
        this.progress = progress;
        this.currency = currency;
        this.back = back;
        this.keyId = new NamespacedKey(plugin, "tp_id");
        this.keyPage = new NamespacedKey(plugin, "tp_page");
        this.templates = new ConfigTemplateItemProvider(plugin);
    }

    public void open(Player player) { open(player, 0); }

    public void open(Player player, int requestedPage) {
        Inventory inventory = Bukkit.createInventory(new TeleporterHolder(), 54, "§8Teleporters");
        for (int slot = 0; slot < inventory.getSize(); slot++) inventory.setItem(slot, pane());
        inventory.setItem(4, infoItem(player));
        inventory.setItem(49, backItem());

        List<TeleporterPoint> points = teleporters.all().stream()
                .sorted(Comparator.comparing(point -> point.name().toLowerCase(Locale.ROOT))).toList();
        int pages = Math.max(1, (int) Math.ceil(points.size() / (double) PAGE_SIZE));
        int page = Math.max(0, Math.min(requestedPage, pages - 1));
        int start = page * PAGE_SIZE;
        int end = Math.min(points.size(), start + PAGE_SIZE);
        int slot = 9;
        for (int index = start; index < end; index++) {
            TeleporterPoint point = points.get(index);
            inventory.setItem(slot++, teleporterItem(point, progress.isUnlocked(player, point.id()), page));
        }
        if (pages > 1) {
            inventory.setItem(45, navItem("§ePrevious", page - 1, page > 0));
            inventory.setItem(53, navItem("§eNext", page + 1, page < pages - 1));
        }
        player.openInventory(inventory);
    }

    public void back(Player player) { back.open(player); }
    public NamespacedKey keyId() { return keyId; }
    public NamespacedKey keyPage() { return keyPage; }
    public JavaPlugin plugin() { return plugin; }

    private ItemStack teleporterItem(TeleporterPoint point, boolean unlocked, int page) {
        long cost = point.costBronze();
        if (plugin.getConfig().getBoolean("debug.teleporters", false)) {
            plugin.getLogger().info("[Teleporters] displayed id=" + point.id() + " costBronze=" + cost);
        }
        ItemStack item = point.iconTemplateId() == null ? null : templates.create(point.iconTemplateId(), 1);
        if (item == null || item.getType().isAir() || item.getType() == Material.BARRIER) {
            item = new ItemStack(point.icon());
        }
        ItemMeta meta = item.getItemMeta();
        List<Component> lore = new ArrayList<>();
        if (!point.enabled() || point.unlockMode() == TeleporterPoint.UnlockMode.DISABLED) {
            meta.displayName(Component.text(point.name(), NamedTextColor.DARK_GRAY)
                    .decoration(TextDecoration.ITALIC, false));
            lore.add(Component.text("Disabled", NamedTextColor.RED).decoration(TextDecoration.ITALIC, false));
        } else if (unlocked) {
            meta.displayName(Component.text(point.name(), NamedTextColor.GREEN)
                    .decoration(TextDecoration.ITALIC, false));
            lore.add(Component.text("Unlocked", NamedTextColor.DARK_GREEN).decoration(TextDecoration.ITALIC, false));
            lore.add(Component.text("Cost: ", NamedTextColor.GRAY).decoration(TextDecoration.ITALIC, false)
                    .append(currency.formatter().component(cost)));
            lore.add(Component.text("Click to teleport", NamedTextColor.YELLOW)
                    .decoration(TextDecoration.ITALIC, false));
        } else {
            meta.displayName(Component.text(point.name(), NamedTextColor.RED)
                    .decoration(TextDecoration.ITALIC, false));
            lore.add(Component.text("Locked", NamedTextColor.DARK_RED).decoration(TextDecoration.ITALIC, false));
            lore.add(Component.text(unlockHint(point), NamedTextColor.GRAY).decoration(TextDecoration.ITALIC, false));
            lore.add(Component.text("Cost: ", NamedTextColor.GRAY).decoration(TextDecoration.ITALIC, false)
                    .append(currency.formatter().component(cost)));
        }
        meta.lore(lore);
        meta.getPersistentDataContainer().set(keyId, PersistentDataType.STRING, point.id());
        meta.getPersistentDataContainer().set(keyPage, PersistentDataType.INTEGER, page);
        item.setItemMeta(meta);
        return item;
    }

    private ItemStack infoItem(Player player) {
        ItemStack item = new ItemStack(Material.ENDER_EYE);
        ItemMeta meta = item.getItemMeta();
        meta.displayName(Component.text("Teleporters", NamedTextColor.AQUA)
                .decoration(TextDecoration.ITALIC, false));
        meta.lore(List.of(
                Component.text("Each destination has its own configured cost.", NamedTextColor.GRAY)
                        .decoration(TextDecoration.ITALIC, false),
                Component.text("Balance: ", NamedTextColor.GRAY).decoration(TextDecoration.ITALIC, false)
                        .append(currency.formatter().component(currency.getBronze(player)))
        ));
        item.setItemMeta(meta);
        return item;
    }

    private String unlockHint(TeleporterPoint point) {
        return switch (point.unlockMode()) {
            case QUEST_ONLY -> "Unlocked through a quest.";
            case ADMIN_ONLY -> "Unlocked by an administrator.";
            case AUTO_DISCOVER -> "Visit this teleporter to discover it.";
            case DISABLED -> "This teleporter is disabled.";
            case RIGHT_CLICK -> "Right-click its block to unlock.";
        };
    }

    private ItemStack pane() {
        ItemStack item = new ItemStack(Material.BLACK_STAINED_GLASS_PANE);
        ItemMeta meta = item.getItemMeta();
        meta.setDisplayName(" ");
        item.setItemMeta(meta);
        return item;
    }

    private ItemStack backItem() {
        ItemStack item = new ItemStack(Material.ARROW);
        ItemMeta meta = item.getItemMeta();
        meta.setDisplayName("§eBack");
        item.setItemMeta(meta);
        return item;
    }

    private ItemStack navItem(String name, int targetPage, boolean enabled) {
        ItemStack item = new ItemStack(enabled ? Material.ARROW : Material.GRAY_DYE);
        ItemMeta meta = item.getItemMeta();
        meta.setDisplayName(name);
        if (enabled) meta.getPersistentDataContainer().set(keyPage, PersistentDataType.INTEGER, targetPage);
        item.setItemMeta(meta);
        return item;
    }
}
