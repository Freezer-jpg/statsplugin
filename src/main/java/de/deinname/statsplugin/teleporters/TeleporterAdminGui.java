package de.deinname.statsplugin.teleporters;

import de.deinname.statsplugin.currency.CurrencyManager;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.player.AsyncPlayerChatEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public final class TeleporterAdminGui implements Listener {
    private final JavaPlugin plugin;
    private final TeleporterManager teleporters;
    private final CurrencyManager currency;
    private final Map<UUID, PendingInput> pending = new HashMap<>();

    public TeleporterAdminGui(JavaPlugin plugin, TeleporterManager teleporters, CurrencyManager currency) {
        this.plugin = plugin;
        this.teleporters = teleporters;
        this.currency = currency;
    }

    public JavaPlugin plugin() {
        return plugin;
    }

    public void openList(Player player) {
        Inventory inventory = Bukkit.createInventory(new ListHolder(), 54, "§8Teleporter Admin");
        fill(inventory);
        int slot = 0;
        for (TeleporterPoint point : teleporters.all().stream()
                .sorted(Comparator.comparing(TeleporterPoint::id)).toList()) {
            inventory.setItem(slot++, teleporterItem(point));
            if (slot >= 45) break;
        }
        inventory.setItem(49, item(Material.BARRIER, "§cClose", List.of()));
        player.openInventory(inventory);
    }

    private void openEdit(Player player, String id) {
        TeleporterPoint point = teleporters.getById(id).orElse(null);
        if (point == null) return;
        Inventory inventory = Bukkit.createInventory(new EditHolder(id), 54, "§8Edit Teleporter: " + id);
        fill(inventory);
        inventory.setItem(4, teleporterItem(point));
        inventory.setItem(10, item(point.enabled() ? Material.LIME_DYE : Material.GRAY_DYE,
                "§eToggle Enabled", List.of("§7Current: §f" + point.enabled())));
        inventory.setItem(11, item(Material.NAME_TAG, "§eRename", List.of("§7Current: §f" + point.name())));
        inventory.setItem(12, item(Material.ENDER_PEARL, "§eTeleport Here", List.of()));
        inventory.setItem(13, item(Material.COMPASS, "§eMove To You", List.of()));
        inventory.setItem(14, item(point.icon(), "§eSet Icon From Hand",
                List.of("§7Current: §f" + point.icon())));
        inventory.setItem(15, item(Material.ITEM_FRAME, "§eIcon Template",
                List.of("§7Current: §f" + value(point.iconTemplateId()),
                        "§7Type clear to remove it.")));
        inventory.setItem(19, item(Material.REPEATER, "§eCycle Unlock Mode",
                List.of("§7Current: §f" + point.unlockMode())));
        inventory.setItem(20, item(Material.LEVER, "§eRight-click Unlock",
                List.of("§7Current: §f" + point.allowRightClickUnlock())));
        inventory.setItem(21, item(Material.WRITABLE_BOOK, "§eQuest Unlock",
                List.of("§7Current: §f" + point.allowQuestUnlock())));
        inventory.setItem(22, item(Material.COMMAND_BLOCK, "§eAdmin Unlock",
                List.of("§7Current: §f" + point.allowAdminUnlock())));
        inventory.setItem(28, item(Material.EXPERIENCE_BOTTLE, "§eRequired Level",
                List.of("§7Current: §f" + point.requiredLevel())));
        inventory.setItem(29, item(Material.BOOK, "§eRequired Quest",
                List.of("§7Current: §f" + value(point.requiredQuest()),
                        "§7Type clear to remove it.")));
        inventory.setItem(30, item(Material.PAPER, "§eQuest State",
                List.of("§7Current: §f" + value(point.requiredQuestState()))));
        inventory.setItem(31, item(Material.SUNFLOWER, "§eTeleport Cost",
                List.of("§7Current: §f" + currency.formatter().legacy(point.costBronze()),
                        "§7Use 0 for a free teleport.")));
        inventory.setItem(45, item(Material.ARROW, "§eBack", List.of()));
        inventory.setItem(53, item(Material.RED_CONCRETE, "§cDelete", List.of("§7Shift-click to confirm")));
        player.openInventory(inventory);
    }

    @EventHandler
    public void onClick(InventoryClickEvent event) {
        if (!(event.getWhoClicked() instanceof Player player)) return;
        InventoryHolder holder = event.getView().getTopInventory().getHolder();
        if (!(holder instanceof ListHolder) && !(holder instanceof EditHolder)) return;
        event.setCancelled(true);

        if (holder instanceof ListHolder) {
            ItemStack clicked = event.getCurrentItem();
            if (clicked == null || clicked.getType().isAir()) return;
            String id = clicked.hasItemMeta() && clicked.getItemMeta().hasLore()
                    ? strip(clicked.getItemMeta().getLore().getFirst()).replace("ID: ", "")
                    : null;
            if (id == null || teleporters.getById(id).isEmpty()) return;
            if (event.getClick() == ClickType.SHIFT_RIGHT) {
                TeleporterPoint point = teleporters.getById(id).orElseThrow();
                if (point.destination() != null) player.teleport(point.destination());
            } else if (event.getClick() == ClickType.MIDDLE) {
                update(id, point -> point.withLocation(player.getLocation()));
                openList(player);
            } else {
                openEdit(player, id);
            }
            return;
        }

        String id = ((EditHolder) holder).id();
        TeleporterPoint point = teleporters.getById(id).orElse(null);
        if (point == null) return;
        switch (event.getRawSlot()) {
            case 10 -> update(id, value -> value.withEnabled(!value.enabled()));
            case 11 -> request(player, id, InputType.NAME);
            case 12 -> {
                if (point.destination() != null) player.teleport(point.destination());
            }
            case 13 -> update(id, value -> value.withLocation(player.getLocation()));
            case 14 -> {
                Material material = player.getInventory().getItemInMainHand().getType();
                if (!material.isAir()) update(id, value -> value.withIcon(material));
            }
            case 15 -> request(player, id, InputType.ICON_TEMPLATE);
            case 19 -> update(id, value -> value.withUnlockMode(next(value.unlockMode())));
            case 20 -> update(id, value -> value.withUnlockFlags(
                    !value.allowRightClickUnlock(), value.allowQuestUnlock(), value.allowAdminUnlock()));
            case 21 -> update(id, value -> value.withUnlockFlags(
                    value.allowRightClickUnlock(), !value.allowQuestUnlock(), value.allowAdminUnlock()));
            case 22 -> update(id, value -> value.withUnlockFlags(
                    value.allowRightClickUnlock(), value.allowQuestUnlock(), !value.allowAdminUnlock()));
            case 28 -> request(player, id, InputType.LEVEL);
            case 29 -> request(player, id, InputType.QUEST);
            case 30 -> update(id, value -> value.withRequirements(value.requiredLevel(),
                    value.requiredQuest(), next(value.requiredQuestState())));
            case 31 -> request(player, id, InputType.COST);
            case 45 -> {
                openList(player);
                return;
            }
            case 53 -> {
                if (event.isShiftClick()) {
                    teleporters.delete(id);
                    openList(player);
                    return;
                }
            }
            default -> {
                return;
            }
        }
        openEdit(player, id);
    }

    @EventHandler
    public void onChat(AsyncPlayerChatEvent event) {
        PendingInput input = pending.remove(event.getPlayer().getUniqueId());
        if (input == null) return;
        event.setCancelled(true);
        if (input.expiresAt() < System.currentTimeMillis()) {
            event.getPlayer().sendMessage("§cTeleporter edit input expired.");
            return;
        }
        String message = event.getMessage().trim();
        Bukkit.getScheduler().runTask(plugin, () -> {
            if (!message.equalsIgnoreCase("cancel")) applyInput(input, message);
            openEdit(event.getPlayer(), input.id());
        });
    }

    private void request(Player player, String id, InputType type) {
        pending.put(player.getUniqueId(), new PendingInput(id, type, System.currentTimeMillis() + 30_000L));
        player.closeInventory();
        player.sendMessage("§eType the new value in chat, or type cancel.");
    }

    private void applyInput(PendingInput input, String message) {
        TeleporterPoint point = teleporters.getById(input.id()).orElse(null);
        if (point == null) return;
        switch (input.type()) {
            case NAME -> update(input.id(), value -> value.withName(message));
            case LEVEL -> {
                try {
                    int level = Math.max(0, Integer.parseInt(message));
                    update(input.id(), value -> value.withRequirements(level,
                            value.requiredQuest(), value.requiredQuestState()));
                } catch (NumberFormatException ignored) {
                }
            }
            case QUEST -> update(input.id(), value -> value.withRequirements(value.requiredLevel(),
                    message.equalsIgnoreCase("clear") ? null : message, value.requiredQuestState()));
            case ICON_TEMPLATE -> update(input.id(), value ->
                    value.withIconTemplateId(message.equalsIgnoreCase("clear") ? null : message));
            case COST -> {
                try {
                    update(input.id(), value -> value.withCostBronze(Math.max(0L, Long.parseLong(message))));
                } catch (NumberFormatException ignored) {
                }
            }
        }
    }

    private void update(String id, java.util.function.UnaryOperator<TeleporterPoint> change) {
        teleporters.getById(id).map(change).ifPresent(teleporters::upsert);
    }

    private TeleporterPoint.UnlockMode next(TeleporterPoint.UnlockMode mode) {
        TeleporterPoint.UnlockMode[] values = TeleporterPoint.UnlockMode.values();
        return values[(mode.ordinal() + 1) % values.length];
    }

    private TeleporterPoint.RequiredQuestState next(TeleporterPoint.RequiredQuestState state) {
        if (state == null) return TeleporterPoint.RequiredQuestState.ACTIVE;
        TeleporterPoint.RequiredQuestState[] values = TeleporterPoint.RequiredQuestState.values();
        return values[(state.ordinal() + 1) % values.length];
    }

    private ItemStack teleporterItem(TeleporterPoint point) {
        return item(point.icon(), "§e" + point.name(), List.of(
                "§7ID: §f" + point.id(),
                "§7Location: §f" + point.world() + " " + point.x() + " " + point.y() + " " + point.z(),
                "§7Enabled: §f" + point.enabled(),
                "§7Icon: §f" + point.icon(),
                "§7Icon template: §f" + value(point.iconTemplateId()),
                "§7Unlock: §f" + point.unlockMode(),
                "§7Required level: §f" + point.requiredLevel(),
                "§7Required quest: §f" + value(point.requiredQuest()),
                "§7Cost: §f" + currency.formatter().legacy(point.costBronze()),
                "",
                "§eLeft Click: edit",
                "§eShift Right Click: teleport",
                "§eMiddle Click: move here"
        ));
    }

    private void fill(Inventory inventory) {
        ItemStack filler = item(Material.BLACK_STAINED_GLASS_PANE, " ", List.of());
        for (int slot = 0; slot < inventory.getSize(); slot++) inventory.setItem(slot, filler);
    }

    private ItemStack item(Material material, String name, List<String> lore) {
        ItemStack item = new ItemStack(material == null ? Material.ENDER_PEARL : material);
        ItemMeta meta = item.getItemMeta();
        meta.setDisplayName(name);
        meta.setLore(new ArrayList<>(lore));
        item.setItemMeta(meta);
        return item;
    }

    private String strip(String value) {
        return org.bukkit.ChatColor.stripColor(value);
    }

    private String value(Object value) {
        return value == null || String.valueOf(value).isBlank() ? "None" : String.valueOf(value);
    }

    private record ListHolder() implements InventoryHolder {
        @Override public Inventory getInventory() { return null; }
    }

    private record EditHolder(String id) implements InventoryHolder {
        @Override public Inventory getInventory() { return null; }
    }

    private enum InputType { NAME, LEVEL, QUEST, ICON_TEMPLATE, COST }
    private record PendingInput(String id, InputType type, long expiresAt) {}
}
