package de.deinname.statsplugin.quests.object;

import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.player.AsyncPlayerChatEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitTask;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public final class QuestObjectGui implements Listener {
    private final JavaPlugin plugin;
    private final QuestObjectManager objects;
    private final Map<UUID, PendingInput> pendingInputs = new ConcurrentHashMap<>();

    public QuestObjectGui(JavaPlugin plugin, QuestObjectManager objects) {
        this.plugin = plugin;
        this.objects = objects;
    }

    public void open(Player player) {
        Inventory inventory = Bukkit.createInventory(new ListHolder(), 54, "§8Quest Objects");
        fill(inventory);
        int slot = 0;
        for (QuestObject object : objects.all()) {
            if (slot >= 45) break;
            inventory.setItem(slot++, objectListItem(object));
        }
        inventory.setItem(49, item(Material.BOOK, "§eQuest Object Editor",
                List.of("§7Left click an object to edit.",
                        "§7Shift-right click to teleport.",
                        "§7Middle click to move it here.")));
        player.openInventory(inventory);
    }

    public void openEdit(Player player, QuestObject object) {
        Inventory inventory = Bukkit.createInventory(new EditHolder(object.id()), 54, "§8Object: " + object.id());
        fill(inventory);
        inventory.setItem(4, objectInfo(object));
        inventory.setItem(8, item(Material.BARRIER, "§cDelete Object", List.of("§cShift-click to confirm.")));

        inventory.setItem(9, item(object.enabled() ? Material.LIME_DYE : Material.GRAY_DYE,
                object.enabled() ? "§aEnabled" : "§7Disabled", List.of("§eClick to toggle.")));
        inventory.setItem(10, item(Material.NAME_TAG, "§eRename", List.of("§7Current: §f" + object.name(), "§eClick for chat input.")));
        inventory.setItem(11, item(Material.ENDER_PEARL, "§aTeleport", List.of("§7Teleport to this object.")));
        inventory.setItem(12, item(Material.COMPASS, "§aMove Here", List.of("§7Set location and rotation to yours.")));
        inventory.setItem(13, item(Material.ARMOR_STAND, "§bRefresh Display", List.of("§7Remove and recreate immediately.")));

        inventory.setItem(14, item(Material.ITEM_FRAME, "§eMaterial From Held Item",
                List.of("§7Uses the held item's material.", "§7Clears template and exact item.")));
        inventory.setItem(15, item(Material.CHEST, "§eExact Held Item",
                List.of("§7Copies held item meta/model/PDC.", "§7Clears the template override.")));
        inventory.setItem(16, item(Material.WRITABLE_BOOK, "§eSet Item Template",
                List.of("§7Current: §f" + value(object.display().itemTemplateId()), "§eClick for chat input.")));
        inventory.setItem(17, item(Material.BARRIER, "§cClear Item Template",
                List.of("§7Falls back to exact item/material.")));

        inventory.setItem(18, item(Material.GLOW_INK_SAC,
                object.display().glowing() ? "§aGlowing" : "§7Not Glowing", List.of("§eClick to toggle.")));
        inventory.setItem(19, item(Material.SLIME_BALL, "§eScale: §f" + format(object.display().scale()),
                adjustLore("0.1", "0.5", "Middle: reset to 1.0")));
        inventory.setItem(20, item(Material.SPYGLASS, "§eInteraction Range: §f" + format(object.interaction().range()),
                adjustLore("0.5", "1.0", null)));
        inventory.setItem(21, item(Material.LEVER, "§eRight Click: " + yesNo(object.interaction().rightClick()),
                List.of("§eClick to toggle.")));
        inventory.setItem(22, item(Material.TRIPWIRE_HOOK, "§eLeft Click: " + yesNo(object.interaction().leftClick()),
                List.of("§eClick to toggle.")));

        inventory.setItem(23, item(Material.SHEARS, "§eGather: " + yesNo(object.gather().enabled()),
                List.of("§eClick to toggle.")));
        inventory.setItem(24, item(Material.CLOCK, "§eRespawn: §f" + object.gather().respawnSeconds() + "s",
                adjustLore("1 second", "10 seconds", null)));
        inventory.setItem(25, item(Material.COMPARATOR, "§eGather Mode: §f" + object.gather().mode(),
                List.of("§eClick to toggle GLOBAL/PER_PLAYER.")));
        inventory.setItem(26, item(Material.EXPERIENCE_BOTTLE, "§eQuest Only: " + yesNo(object.gather().questOnly()),
                List.of("§eClick to toggle.")));

        inventory.setItem(27, item(Material.ENDER_EYE, "§eVisibility: §f" + object.visibility().mode(),
                List.of("§eClick to cycle.")));
        inventory.setItem(28, item(Material.BOOK, "§eVisibility Quest",
                List.of("§7Current: §f" + value(object.visibility().questId()), "§eClick for chat input.")));
        inventory.setItem(29, item(Material.PAPER, "§eVisibility Stage",
                List.of("§7Current: §f" + value(object.visibility().stageId()), "§eClick for chat input.")));

        inventory.setItem(30, item(Material.RED_CONCRETE, "§eX: §f" + format(object.x()), adjustLore("1.0", "0.1", null)));
        inventory.setItem(31, item(Material.LIME_CONCRETE, "§eY: §f" + format(object.y()), adjustLore("1.0", "0.1", null)));
        inventory.setItem(32, item(Material.BLUE_CONCRETE, "§eZ: §f" + format(object.z()), adjustLore("1.0", "0.1", null)));
        inventory.setItem(33, item(Material.FEATHER, "§eFine Height: §f" + format(object.y()),
                List.of("§7Left: -0.1", "§7Right: +0.1")));
        inventory.setItem(34, item(Material.RECOVERY_COMPASS, "§eYaw: §f" + format(object.yaw()),
                List.of("§7Left: -15", "§7Right: +15", "§7Middle: use player yaw")));
        inventory.setItem(35, item(Material.COMPASS, "§ePitch: §f" + format(object.pitch()),
                List.of("§7Left: -15", "§7Right: +15", "§7Middle: use player pitch")));

        inventory.setItem(40, item(Material.COMMAND_BLOCK, "§eAdvanced Actions",
                List.of("§7onInteract actions: §f" + object.onInteract().size(),
                        "§7onGather actions: §f" + object.onGather().size(),
                        "", "§7Advanced actions are edited in",
                        "§fquest_objects.yml §7for now.")));
        inventory.setItem(45, item(Material.ARROW, "§aBack", List.of()));
        inventory.setItem(49, item(Material.LIME_CONCRETE, "§aSave & Refresh",
                List.of("§7Changes already save automatically.", "§eClick to force refresh.")));
        player.openInventory(inventory);
    }

    @EventHandler
    public void onClick(InventoryClickEvent event) {
        if (!(event.getWhoClicked() instanceof Player player)) return;
        if (event.getInventory().getHolder() instanceof ListHolder) {
            event.setCancelled(true);
            QuestObject object = clickedObject(event);
            if (object == null) return;
            if (event.getClick() == ClickType.SHIFT_RIGHT) {
                if (object.location() != null) player.teleport(object.location());
            } else if (event.getClick() == ClickType.MIDDLE) {
                objects.put(object.withLocation(player.getLocation()));
                open(player);
            } else {
                openEdit(player, object);
            }
            return;
        }
        if (!(event.getInventory().getHolder() instanceof EditHolder holder)) return;
        event.setCancelled(true);
        QuestObject object = objects.get(holder.objectId());
        if (object == null) {
            open(player);
            return;
        }
        handleEditClick(player, event, object);
    }

    @SuppressWarnings("deprecation")
    @EventHandler
    public void onChat(AsyncPlayerChatEvent event) {
        PendingInput pending = pendingInputs.remove(event.getPlayer().getUniqueId());
        if (pending == null) return;
        event.setCancelled(true);
        pending.timeout().cancel();
        String value = event.getMessage().trim();
        Bukkit.getScheduler().runTask(plugin, () -> applyChatInput(event.getPlayer(), pending, value));
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        PendingInput pending = pendingInputs.remove(event.getPlayer().getUniqueId());
        if (pending != null) pending.timeout().cancel();
    }

    private void handleEditClick(Player player, InventoryClickEvent event, QuestObject object) {
        int slot = event.getRawSlot();
        switch (slot) {
            case 8 -> {
                if (event.isShiftClick()) {
                    objects.delete(object.id());
                    open(player);
                } else player.sendMessage("§cShift-click to confirm deletion.");
            }
            case 9 -> update(player, object, current -> current.withEnabled(!current.enabled()));
            case 10 -> beginInput(player, object.id(), InputType.NAME);
            case 11 -> {
                if (object.location() != null) player.teleport(object.location());
            }
            case 12 -> update(player, object, current -> current.withLocation(player.getLocation()));
            case 13, 49 -> {
                objects.refresh(object.id());
                openEdit(player, objects.get(object.id()));
            }
            case 14 -> setHeldMaterial(player, object);
            case 15 -> setExactHeldItem(player, object);
            case 16 -> beginInput(player, object.id(), InputType.TEMPLATE);
            case 17 -> update(player, object, current -> current.withDisplay(new QuestObject.Display(
                    null, current.display().material(), current.display().exactItem(),
                    current.display().scale(), current.display().glowing())));
            case 18 -> update(player, object, current -> current.withDisplay(new QuestObject.Display(
                    current.display().itemTemplateId(), current.display().material(), current.display().exactItem(),
                    current.display().scale(), !current.display().glowing())));
            case 19 -> {
                float scale = object.display().scale();
                if (event.getClick() == ClickType.MIDDLE) scale = 1.0f;
                else scale += (float) adjustment(event.getClick(), 0.1, 0.5);
                float result = Math.max(0.1f, scale);
                update(player, object, current -> current.withDisplay(new QuestObject.Display(
                        current.display().itemTemplateId(), current.display().material(), current.display().exactItem(),
                        result, current.display().glowing())));
            }
            case 20 -> {
                double range = Math.max(0.5, object.interaction().range()
                        + adjustment(event.getClick(), 0.5, 1.0));
                update(player, object, current -> current.withInteraction(new QuestObject.Interaction(
                        range, current.interaction().rightClick(), current.interaction().leftClick())));
            }
            case 21 -> update(player, object, current -> current.withInteraction(new QuestObject.Interaction(
                    current.interaction().range(), !current.interaction().rightClick(), current.interaction().leftClick())));
            case 22 -> update(player, object, current -> current.withInteraction(new QuestObject.Interaction(
                    current.interaction().range(), current.interaction().rightClick(), !current.interaction().leftClick())));
            case 23 -> update(player, object, current -> current.withGather(new QuestObject.Gather(
                    !current.gather().enabled(), current.gather().respawnSeconds(),
                    current.gather().mode(), current.gather().questOnly())));
            case 24 -> {
                int seconds = Math.max(0, object.gather().respawnSeconds()
                        + (int) adjustment(event.getClick(), 1, 10));
                update(player, object, current -> current.withGather(new QuestObject.Gather(
                        current.gather().enabled(), seconds, current.gather().mode(), current.gather().questOnly())));
            }
            case 25 -> update(player, object, current -> current.withGather(new QuestObject.Gather(
                    current.gather().enabled(), current.gather().respawnSeconds(),
                    current.gather().mode() == QuestObject.GatherMode.GLOBAL
                            ? QuestObject.GatherMode.PER_PLAYER : QuestObject.GatherMode.GLOBAL,
                    current.gather().questOnly())));
            case 26 -> update(player, object, current -> current.withGather(new QuestObject.Gather(
                    current.gather().enabled(), current.gather().respawnSeconds(),
                    current.gather().mode(), !current.gather().questOnly())));
            case 27 -> update(player, object, current -> current.withVisibility(new QuestObject.Visibility(
                    current.visibility().mode() == QuestObject.VisibilityMode.ALWAYS
                            ? QuestObject.VisibilityMode.QUEST_STAGE : QuestObject.VisibilityMode.ALWAYS,
                    current.visibility().questId(), current.visibility().stageId())));
            case 28 -> beginInput(player, object.id(), InputType.VISIBILITY_QUEST);
            case 29 -> beginInput(player, object.id(), InputType.VISIBILITY_STAGE);
            case 30 -> coordinate(player, object, 'x', adjustment(event.getClick(), 1.0, 0.1));
            case 31 -> coordinate(player, object, 'y', adjustment(event.getClick(), 1.0, 0.1));
            case 32 -> coordinate(player, object, 'z', adjustment(event.getClick(), 1.0, 0.1));
            case 33 -> coordinate(player, object, 'y', event.isRightClick() ? 0.1 : -0.1);
            case 34 -> {
                float yaw = event.getClick() == ClickType.MIDDLE
                        ? player.getLocation().getYaw()
                        : object.yaw() + (event.isRightClick() ? 15f : -15f);
                update(player, object, current -> current.withRotation(yaw, current.pitch()));
            }
            case 35 -> {
                float pitch = event.getClick() == ClickType.MIDDLE
                        ? player.getLocation().getPitch()
                        : object.pitch() + (event.isRightClick() ? 15f : -15f);
                update(player, object, current -> current.withRotation(current.yaw(), pitch));
            }
            case 40 -> player.sendMessage("§7Advanced actions are edited in quest_objects.yml for now.");
            case 45 -> open(player);
            default -> {
            }
        }
    }

    private void beginInput(Player player, String objectId, InputType type) {
        player.closeInventory();
        PendingInput old = pendingInputs.remove(player.getUniqueId());
        if (old != null) old.timeout().cancel();
        BukkitTask timeout = Bukkit.getScheduler().runTaskLater(plugin, () -> {
            PendingInput pending = pendingInputs.get(player.getUniqueId());
            if (pending != null && pending.objectId().equals(objectId) && pending.type() == type) {
                pendingInputs.remove(player.getUniqueId());
                player.sendMessage("§cQuest object input timed out.");
            }
        }, 20L * 30L);
        pendingInputs.put(player.getUniqueId(), new PendingInput(objectId, type, timeout));
        player.sendMessage("§eType the new value in chat, or type §ccancel§e.");
    }

    private void applyChatInput(Player player, PendingInput pending, String value) {
        QuestObject object = objects.get(pending.objectId());
        if (object == null) return;
        if (value.equalsIgnoreCase("cancel")) {
            player.sendMessage("§7Input cancelled.");
            openEdit(player, object);
            return;
        }
        switch (pending.type()) {
            case NAME -> objects.put(object.withName(value));
            case TEMPLATE -> {
                if (!objects.hasTemplate(value)) {
                    player.sendMessage("§cUnknown item template: " + value);
                    openEdit(player, object);
                    return;
                }
                objects.put(object.withDisplay(new QuestObject.Display(
                        value, object.display().material(), object.display().exactItem(),
                        object.display().scale(), object.display().glowing())));
            }
            case VISIBILITY_QUEST -> objects.put(object.withVisibility(new QuestObject.Visibility(
                    object.visibility().mode(), nullable(value), object.visibility().stageId())));
            case VISIBILITY_STAGE -> objects.put(object.withVisibility(new QuestObject.Visibility(
                    object.visibility().mode(), object.visibility().questId(), nullable(value))));
        }
        player.sendMessage("§aQuest object updated.");
        openEdit(player, objects.get(object.id()));
    }

    private void setHeldMaterial(Player player, QuestObject object) {
        ItemStack held = player.getInventory().getItemInMainHand();
        if (held.getType().isAir()) {
            player.sendMessage("§cHold an item first.");
            return;
        }
        objects.put(object.withDisplay(new QuestObject.Display(
                null, held.getType().name(), null, object.display().scale(), object.display().glowing())));
        openEdit(player, objects.get(object.id()));
    }

    private void setExactHeldItem(Player player, QuestObject object) {
        ItemStack held = player.getInventory().getItemInMainHand();
        if (held.getType().isAir()) {
            player.sendMessage("§cHold an item first.");
            return;
        }
        ItemStack exact = held.clone();
        exact.setAmount(1);
        objects.put(object.withDisplay(new QuestObject.Display(
                null, held.getType().name(), exact, object.display().scale(), object.display().glowing())));
        openEdit(player, objects.get(object.id()));
    }

    private void coordinate(Player player, QuestObject object, char axis, double delta) {
        double x = object.x();
        double y = object.y();
        double z = object.z();
        if (axis == 'x') x += delta;
        if (axis == 'y') y += delta;
        if (axis == 'z') z += delta;
        double finalX = x;
        double finalY = y;
        double finalZ = z;
        update(player, object, current -> current.withCoordinates(finalX, finalY, finalZ));
    }

    private void update(Player player, QuestObject object,
                        java.util.function.UnaryOperator<QuestObject> updater) {
        QuestObject updated = objects.update(object.id(), updater);
        if (updated != null) openEdit(player, updated);
    }

    private QuestObject clickedObject(InventoryClickEvent event) {
        ItemStack clicked = event.getCurrentItem();
        if (clicked == null || !clicked.hasItemMeta()) return null;
        return objects.get(ChatColor.stripColor(clicked.getItemMeta().getDisplayName()));
    }

    private ItemStack objectListItem(QuestObject object) {
        String display = object.display().itemTemplateId() != null
                ? "Template: " + object.display().itemTemplateId()
                : object.display().exactItem() != null
                ? "Exact held item"
                : "Material: " + object.display().material();
        return item(object.enabled() ? Material.ITEM_FRAME : Material.GRAY_DYE,
                (object.enabled() ? "§a" : "§7") + object.id(),
                List.of("§7Name: §f" + object.name(),
                        "§7Type: §f" + object.type(),
                        "§7Location: §f" + object.worldName() + " "
                                + format(object.x()) + " " + format(object.y()) + " " + format(object.z()),
                        "§7Enabled: §f" + object.enabled(),
                        "§7Display: §f" + display,
                        "§7Gather: §f" + object.gather().enabled(),
                        "§7Visibility: §f" + object.visibility().mode(),
                        "", "§eLeft Click: edit",
                        "§eShift Right Click: teleport",
                        "§eMiddle Click: move here"));
    }

    private ItemStack objectInfo(QuestObject object) {
        ItemStack preview = object.display().exactItem();
        if (preview == null || preview.getType().isAir()) {
            Material material = Material.matchMaterial(object.display().material());
            preview = new ItemStack(material == null ? Material.STONE : material);
        }
        preview.setAmount(1);
        ItemMeta meta = preview.getItemMeta();
        meta.setDisplayName("§e" + object.name());
        meta.setLore(List.of("§7ID: §f" + object.id(), "§7Type: §f" + object.type(),
                "§7Template: §f" + value(object.display().itemTemplateId()),
                "§7Material: §f" + object.display().material()));
        preview.setItemMeta(meta);
        return preview;
    }

    private List<String> adjustLore(String normal, String shift, String extra) {
        List<String> lore = new ArrayList<>(List.of(
                "§7Left: -" + normal,
                "§7Right: +" + normal,
                "§7Shift Left: -" + shift,
                "§7Shift Right: +" + shift));
        if (extra != null) lore.add("§7" + extra);
        return lore;
    }

    private double adjustment(ClickType click, double normal, double shifted) {
        if (click == ClickType.SHIFT_LEFT) return -shifted;
        if (click == ClickType.SHIFT_RIGHT) return shifted;
        return click.isRightClick() ? normal : -normal;
    }

    private String yesNo(boolean value) {
        return value ? "§aYes" : "§cNo";
    }

    private String value(String value) {
        return value == null || value.isBlank() ? "None" : value;
    }

    private String nullable(String value) {
        return value.equalsIgnoreCase("none") || value.equalsIgnoreCase("clear") ? null : value;
    }

    private String format(double value) {
        return String.format(java.util.Locale.ROOT, "%.2f", value);
    }

    private void fill(Inventory inventory) {
        ItemStack filler = item(Material.BLACK_STAINED_GLASS_PANE, " ", List.of());
        for (int slot = 0; slot < inventory.getSize(); slot++) inventory.setItem(slot, filler);
    }

    private ItemStack item(Material material, String name, List<String> lore) {
        ItemStack item = new ItemStack(material);
        ItemMeta meta = item.getItemMeta();
        meta.setDisplayName(name);
        meta.setLore(lore);
        item.setItemMeta(meta);
        return item;
    }

    private enum InputType { NAME, TEMPLATE, VISIBILITY_QUEST, VISIBILITY_STAGE }
    private record PendingInput(String objectId, InputType type, BukkitTask timeout) {}
    private static final class ListHolder implements InventoryHolder {
        @Override public Inventory getInventory() { return null; }
    }
    private record EditHolder(String objectId) implements InventoryHolder {
        @Override public Inventory getInventory() { return null; }
    }
}
