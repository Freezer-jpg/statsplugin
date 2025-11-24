package de.deinname.statsplugin.foraging;

import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Material;
import org.bukkit.block.Block;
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
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

public final class ForagingAdminGui implements Listener {
    private final JavaPlugin plugin;
    private final ForagingManager foraging;
    private final Map<UUID, PendingInput> pending = new HashMap<>();

    public ForagingAdminGui(JavaPlugin plugin, ForagingManager foraging) {
        this.plugin = plugin;
        this.foraging = foraging;
    }

    public void open(Player player) {
        Inventory inventory = Bukkit.createInventory(new ListHolder(), 54, "§8Foraging Admin");
        fill(inventory);
        int slot = 0;
        for (ForagingZone zone : foraging.store().zones().stream()
                .sorted(Comparator.comparing(ForagingZone::id)).toList()) {
            inventory.setItem(slot++, zoneItem(zone));
            if (slot >= 27) break;
        }
        slot = 27;
        for (ForagingResource resource : foraging.store().resources().stream()
                .sorted(Comparator.comparing(ForagingResource::id)).toList()) {
            inventory.setItem(slot++, resourceItem(resource));
            if (slot >= 53) break;
        }
        inventory.setItem(53, item(Material.BARRIER, "§cClose", List.of()));
        player.openInventory(inventory);
    }

    private void openZone(Player player, String id) {
        ForagingZone zone = foraging.store().zone(id).orElse(null);
        if (zone == null) return;
        Inventory inv = Bukkit.createInventory(new ZoneHolder(id), 54, "§8Foraging Zone: " + id);
        fill(inv);
        inv.setItem(4, zoneItem(zone));
        inv.setItem(10, item(zone.enabled() ? Material.LIME_DYE : Material.GRAY_DYE, "§eToggle Enabled", List.of("§7" + zone.enabled())));
        inv.setItem(11, item(Material.NAME_TAG, "§eRename", List.of("§7Current: §f" + zone.name())));
        inv.setItem(12, item(Material.LIGHT_WEIGHTED_PRESSURE_PLATE, "§eSet Pos1", List.of("§7Use your current location.")));
        inv.setItem(13, item(Material.HEAVY_WEIGHTED_PRESSURE_PLATE, "§eSet Pos2", List.of("§7Use your current location.")));
        inv.setItem(14, item(Material.ENDER_PEARL, "§eTeleport To Zone", List.of()));
        inv.setItem(19, item(Material.HOPPER, "§eAllow Only Listed Resources", List.of("§7" + zone.allowOnlyListedResources())));
        inv.setItem(20, item(Material.LIME_CONCRETE, "§eAdd Allowed Resource", List.of("§7Type a resource id in chat.")));
        inv.setItem(21, item(Material.RED_CONCRETE, "§eRemove Allowed Resource", List.of("§7Type a resource id in chat.")));
        inv.setItem(22, item(Material.EXPERIENCE_BOTTLE, "§eRequired Level", List.of("§7" + zone.requiredLevel())));
        inv.setItem(23, item(Material.BOOK, "§eRequired Quest", List.of("§7" + value(zone.requiredQuest()), "§7Type clear to remove.")));
        inv.setItem(24, item(Material.CLOCK, "§eRespawn Multiplier", List.of("§7" + zone.respawnMultiplier())));
        inv.setItem(25, item(Material.LAPIS_LAZULI, "§eXP Multiplier", List.of("§7" + zone.xpMultiplier())));
        inv.setItem(26, item(Material.CHEST, "§eDrop Multiplier", List.of("§7" + zone.dropMultiplier())));
        inv.setItem(45, item(Material.ARROW, "§eBack", List.of()));
        inv.setItem(53, item(Material.RED_CONCRETE, "§cDelete Zone", List.of("§7Shift-click to confirm.")));
        player.openInventory(inv);
    }

    private void openResource(Player player, String id) {
        ForagingResource resource = foraging.store().resource(id).orElse(null);
        if (resource == null) return;
        Inventory inv = Bukkit.createInventory(new ResourceHolder(id), 54, "§8Foraging Resource: " + id);
        fill(inv);
        inv.setItem(4, resourceItem(resource));
        inv.setItem(9, item(resource.enabled() ? Material.LIME_DYE : Material.GRAY_DYE, "§eToggle Enabled", List.of("§7" + resource.enabled())));
        inv.setItem(10, item(Material.NAME_TAG, "§eRename", List.of("§7Current: §f" + resource.name())));
        inv.setItem(11, item(Material.IRON_AXE, "§eRequired Foraging Power", List.of("§7" + resource.requiredForagingPower())));
        inv.setItem(12, item(Material.EXPERIENCE_BOTTLE, "§eRequired Foraging Level", List.of("§7" + resource.requiredForagingLevel())));
        inv.setItem(13, item(Material.CLOCK, "§eChopping Seconds", List.of("§7" + resource.seconds())));
        inv.setItem(14, item(Material.LAPIS_LAZULI, "§eForaging XP", List.of("§7" + resource.foragingXp())));
        inv.setItem(15, item(Material.EXPERIENCE_BOTTLE, "§ePlayer XP", List.of("§7" + resource.playerXp())));
        inv.setItem(16, item(Material.REPEATER, "§eRespawn Seconds", List.of("§7" + resource.respawnSeconds())));
        inv.setItem(18, item(Material.OAK_LOG, "§eAdd Looked-at Log", List.of()));
        inv.setItem(19, item(Material.STRIPPED_OAK_LOG, "§eRemove Looked-at Log", List.of()));
        inv.setItem(20, item(Material.OAK_LEAVES, "§eAdd Looked-at Leaf", List.of()));
        inv.setItem(21, item(Material.AZALEA_LEAVES, "§eRemove Looked-at Leaf", List.of()));
        inv.setItem(22, item(Material.IRON_AXE, "§eToggle AXE Requirement", List.of("§7" + resource.requiredToolTypes().contains("AXE"))));
        inv.setItem(23, item(Material.CHEST, "§eAdd Vanilla Drop From Hand", List.of("§7Uses held item type.")));
        inv.setItem(24, item(Material.ENDER_CHEST, "§eAdd Template Drop From Hand", List.of("§7Template id support from commands.")));
        inv.setItem(27, item(Material.COMPASS, "§eMax Logs", List.of("§7" + resource.maxLogs())));
        inv.setItem(28, item(Material.COMPASS, "§eMax Leaves", List.of("§7" + resource.maxLeaves())));
        inv.setItem(29, item(Material.SPYGLASS, "§eLog Search Radius", List.of("§7" + resource.logSearchRadius())));
        inv.setItem(30, item(Material.SPYGLASS, "§eLeaf Search Radius", List.of("§7" + resource.leafSearchRadius())));
        inv.setItem(31, item(resource.requireLeavesNearby() ? Material.LIME_DYE : Material.GRAY_DYE, "§eRequire Leaves Nearby", List.of("§7" + resource.requireLeavesNearby())));
        inv.setItem(32, item(resource.includeLeavesInRespawn() ? Material.LIME_DYE : Material.GRAY_DYE, "§eInclude Leaves In Respawn", List.of("§7" + resource.includeLeavesInRespawn())));
        inv.setItem(33, item(resource.removeLeavesOnHarvest() ? Material.LIME_DYE : Material.GRAY_DYE, "§eRemove Leaves On Harvest", List.of("§7" + resource.removeLeavesOnHarvest())));
        for (int i = 0; i < Math.min(9, resource.drops().size()); i++) {
            inv.setItem(36 + i, dropItem(resource.drops().get(i), i));
        }
        inv.setItem(45, item(Material.ARROW, "§eBack", List.of()));
        inv.setItem(53, item(Material.RED_CONCRETE, "§cDelete Resource", List.of("§7Shift-click to confirm.")));
        player.openInventory(inv);
    }

    @EventHandler
    public void onClick(InventoryClickEvent event) {
        if (!(event.getWhoClicked() instanceof Player player)) return;
        InventoryHolder holder = event.getView().getTopInventory().getHolder();
        if (!(holder instanceof ListHolder || holder instanceof ZoneHolder || holder instanceof ResourceHolder)) return;
        event.setCancelled(true);
        if (holder instanceof ListHolder) {
            ItemStack clicked = event.getCurrentItem();
            if (clicked == null || !clicked.hasItemMeta() || clicked.getItemMeta().getLore() == null) return;
            String first = ChatColor.stripColor(clicked.getItemMeta().getLore().getFirst());
            if (first.startsWith("Zone: ")) openZone(player, first.substring(6));
            else if (first.startsWith("Resource: ")) openResource(player, first.substring(10));
            return;
        }
        if (holder instanceof ZoneHolder zone) handleZoneClick(player, zone.id(), event);
        if (holder instanceof ResourceHolder resource) handleResourceClick(player, resource.id(), event);
    }

    private void handleZoneClick(Player player, String id, InventoryClickEvent event) {
        ForagingZone zone = foraging.store().zone(id).orElse(null);
        if (zone == null) return;
        String base = "foragingZones." + id;
        switch (event.getRawSlot()) {
            case 10 -> foraging.store().set(base + ".enabled", !zone.enabled());
            case 11 -> request(player, Target.ZONE, id, Field.NAME);
            case 12 -> setPosition(base + ".pos1", player);
            case 13 -> setPosition(base + ".pos2", player);
            case 14 -> teleport(player, zone);
            case 19 -> foraging.store().set(base + ".settings.allowOnlyListedResources", !zone.allowOnlyListedResources());
            case 20 -> request(player, Target.ZONE, id, Field.ADD_RESOURCE);
            case 21 -> request(player, Target.ZONE, id, Field.REMOVE_RESOURCE);
            case 22 -> request(player, Target.ZONE, id, Field.LEVEL);
            case 23 -> request(player, Target.ZONE, id, Field.QUEST);
            case 24 -> request(player, Target.ZONE, id, Field.RESPAWN_MULTIPLIER);
            case 25 -> request(player, Target.ZONE, id, Field.XP_MULTIPLIER);
            case 26 -> request(player, Target.ZONE, id, Field.DROP_MULTIPLIER);
            case 45 -> { open(player); return; }
            case 53 -> { if (event.isShiftClick()) { foraging.store().deleteZone(id); open(player); } return; }
            default -> { return; }
        }
        if (!pending.containsKey(player.getUniqueId())) openZone(player, id);
    }

    private void handleResourceClick(Player player, String id, InventoryClickEvent event) {
        ForagingResource resource = foraging.store().resource(id).orElse(null);
        if (resource == null) return;
        String base = "foraging.resources." + id;
        switch (event.getRawSlot()) {
            case 9 -> foraging.store().set(base + ".enabled", !resource.enabled());
            case 10 -> request(player, Target.RESOURCE, id, Field.NAME);
            case 11 -> request(player, Target.RESOURCE, id, Field.POWER);
            case 12 -> request(player, Target.RESOURCE, id, Field.LEVEL);
            case 13 -> request(player, Target.RESOURCE, id, Field.SECONDS);
            case 14 -> request(player, Target.RESOURCE, id, Field.FORAGING_XP);
            case 15 -> request(player, Target.RESOURCE, id, Field.PLAYER_XP);
            case 16 -> request(player, Target.RESOURCE, id, Field.RESPAWN);
            case 18 -> changeLookBlock(player, id, true, true);
            case 19 -> changeLookBlock(player, id, true, false);
            case 20 -> changeLookBlock(player, id, false, true);
            case 21 -> changeLookBlock(player, id, false, false);
            case 22 -> toggleAxe(id, resource);
            case 23 -> addVanillaDropFromHand(player, id);
            case 27 -> request(player, Target.RESOURCE, id, Field.MAX_LOGS);
            case 28 -> request(player, Target.RESOURCE, id, Field.MAX_LEAVES);
            case 29 -> request(player, Target.RESOURCE, id, Field.LOG_RADIUS);
            case 30 -> request(player, Target.RESOURCE, id, Field.LEAF_RADIUS);
            case 31 -> foraging.store().set(base + ".treeDetection.requireLeavesNearby", !resource.requireLeavesNearby());
            case 32 -> foraging.store().set(base + ".treeDetection.includeLeavesInRespawn", !resource.includeLeavesInRespawn());
            case 33 -> foraging.store().set(base + ".treeDetection.removeLeavesOnHarvest", !resource.removeLeavesOnHarvest());
            case 45 -> { open(player); return; }
            case 53 -> { if (event.isShiftClick()) { foraging.store().deleteResource(id); open(player); } return; }
            default -> { return; }
        }
        if (!pending.containsKey(player.getUniqueId())) openResource(player, id);
    }

    @EventHandler
    public void onChat(AsyncPlayerChatEvent event) {
        PendingInput input = pending.remove(event.getPlayer().getUniqueId());
        if (input == null) return;
        event.setCancelled(true);
        plugin.getServer().getScheduler().runTask(plugin, () -> applyInput(event.getPlayer(), input, event.getMessage()));
    }

    private void applyInput(Player player, PendingInput input, String text) {
        String base = input.target() == Target.ZONE ? "foragingZones." + input.id() : "foraging.resources." + input.id();
        try {
            switch (input.field()) {
                case NAME -> foraging.store().set(base + ".name", text);
                case QUEST -> foraging.store().set(base + ".requirements.requiredQuest", text.equalsIgnoreCase("clear") ? null : text);
                case ADD_RESOURCE -> changeAllowedResource(input.id(), text, true);
                case REMOVE_RESOURCE -> changeAllowedResource(input.id(), text, false);
                case LEVEL -> foraging.store().set(input.target() == Target.ZONE ? base + ".requirements.requiredLevel" : base + ".requirements.requiredForagingLevel", Integer.parseInt(text));
                case POWER -> foraging.store().set(base + ".requirements.requiredForagingPower", Double.parseDouble(text));
                case SECONDS -> foraging.store().set(base + ".chopping.seconds", Double.parseDouble(text));
                case FORAGING_XP -> foraging.store().set(base + ".chopping.foragingXp", Double.parseDouble(text));
                case PLAYER_XP -> foraging.store().set(base + ".chopping.playerXp", Double.parseDouble(text));
                case RESPAWN -> foraging.store().set(base + ".respawnSeconds", Integer.parseInt(text));
                case RESPAWN_MULTIPLIER -> foraging.store().set(base + ".settings.respawnMultiplier", Double.parseDouble(text));
                case XP_MULTIPLIER -> foraging.store().set(base + ".settings.xpMultiplier", Double.parseDouble(text));
                case DROP_MULTIPLIER -> foraging.store().set(base + ".settings.dropMultiplier", Double.parseDouble(text));
                case MAX_LOGS -> foraging.store().set(base + ".treeDetection.maxLogs", Integer.parseInt(text));
                case MAX_LEAVES -> foraging.store().set(base + ".treeDetection.maxLeaves", Integer.parseInt(text));
                case LOG_RADIUS -> foraging.store().set(base + ".treeDetection.logSearchRadius", Integer.parseInt(text));
                case LEAF_RADIUS -> foraging.store().set(base + ".treeDetection.leafSearchRadius", Integer.parseInt(text));
            }
            player.sendMessage("§aUpdated foraging setting.");
        } catch (NumberFormatException ex) {
            player.sendMessage("§cThat value must be a number.");
        }
        if (input.target() == Target.ZONE) openZone(player, input.id());
        else openResource(player, input.id());
    }

    private void request(Player player, Target target, String id, Field field) {
        pending.put(player.getUniqueId(), new PendingInput(target, id, field));
        player.closeInventory();
        player.sendMessage("§eType the new value in chat. Type clear where supported.");
    }

    private void changeAllowedResource(String zoneId, String resourceId, boolean add) {
        String path = "foragingZones." + zoneId + ".allowedResources";
        List<String> values = new ArrayList<>(foraging.store().yaml().getStringList(path));
        if (add && !values.contains(resourceId)) values.add(resourceId);
        if (!add) values.remove(resourceId);
        foraging.store().set(path, values);
    }

    private void changeLookBlock(Player player, String id, boolean logs, boolean add) {
        Block block = player.getTargetBlockExact(8);
        if (block == null) { player.sendMessage("§cLook at a block."); return; }
        String path = "foraging.resources." + id + "." + (logs ? "logBlocks" : "leafBlocks");
        List<String> values = new ArrayList<>(foraging.store().yaml().getStringList(path));
        String material = block.getType().name();
        if (add && !values.contains(material)) values.add(material);
        if (!add) values.remove(material);
        foraging.store().set(path, values);
    }

    private void toggleAxe(String id, ForagingResource resource) {
        String path = "foraging.resources." + id + ".requiredToolTypes";
        List<String> values = new ArrayList<>(resource.requiredToolTypes());
        if (values.contains("AXE")) values.remove("AXE");
        else values.add("AXE");
        foraging.store().set(path, values);
    }

    private void addVanillaDropFromHand(Player player, String id) {
        ItemStack hand = player.getInventory().getItemInMainHand();
        if (hand.getType().isAir()) { player.sendMessage("§cHold an item first."); return; }
        String path = "foraging.resources." + id + ".drops";
        List<java.util.Map<?, ?>> raw = new ArrayList<>(foraging.store().yaml().getMapList(path));
        java.util.Map<String, Object> drop = new java.util.LinkedHashMap<>();
        drop.put("type", "VANILLA");
        drop.put("material", hand.getType().name());
        drop.put("minAmount", 1);
        drop.put("maxAmount", Math.max(1, hand.getAmount()));
        drop.put("chance", 100.0);
        raw.add(drop);
        foraging.store().set(path, raw);
    }

    private void setPosition(String path, Player player) {
        foraging.store().yaml().set(path + ".x", player.getLocation().getBlockX());
        foraging.store().yaml().set(path + ".y", player.getLocation().getBlockY());
        foraging.store().yaml().set(path + ".z", player.getLocation().getBlockZ());
        foraging.store().save();
        foraging.reload();
    }

    private void teleport(Player player, ForagingZone zone) {
        var world = plugin.getServer().getWorld(zone.world());
        if (world == null) return;
        player.teleport(new org.bukkit.Location(world, (zone.x1() + zone.x2()) / 2.0,
                (zone.y1() + zone.y2()) / 2.0, (zone.z1() + zone.z2()) / 2.0));
    }

    private ItemStack zoneItem(ForagingZone zone) {
        return item(Material.OAK_SAPLING, "§a" + zone.name(), List.of(
                "§7Zone: " + zone.id(),
                "§7Enabled: §f" + zone.enabled(),
                "§7Resources: §f" + String.join(", ", zone.allowedResources()),
                "§7World: §f" + zone.world()));
    }

    private ItemStack resourceItem(ForagingResource resource) {
        Material display = resource.logBlocks().stream().findFirst().orElse(Material.OAK_LOG);
        return item(display, "§a" + resource.name(), List.of(
                "§7Resource: " + resource.id(),
                "§7Enabled: §f" + resource.enabled(),
                "§7Seconds: §f" + resource.seconds(),
                "§7Respawn: §f" + resource.respawnSeconds(),
                "§7Logs: §f" + resource.logBlocks().size(),
                "§7Leaves: §f" + resource.leafBlocks().size()));
    }

    private ItemStack dropItem(ForagingResource.Drop drop, int index) {
        Material display = drop.material() == null ? Material.CHEST : drop.material();
        return item(display, "§eDrop " + index, List.of(
                "§7Type: §f" + drop.type(),
                "§7Amount: §f" + drop.minAmount() + "-" + drop.maxAmount(),
                "§7Chance: §f" + drop.chance()));
    }

    private ItemStack item(Material material, String name, List<String> lore) {
        ItemStack stack = new ItemStack(material == null || material.isAir() ? Material.STONE : material);
        ItemMeta meta = stack.getItemMeta();
        meta.setDisplayName(name);
        meta.setLore(lore);
        stack.setItemMeta(meta);
        return stack;
    }

    private void fill(Inventory inventory) {
        ItemStack filler = item(Material.GRAY_STAINED_GLASS_PANE, " ", List.of());
        for (int i = 0; i < inventory.getSize(); i++) inventory.setItem(i, filler);
    }

    private String value(String text) { return text == null || text.isBlank() ? "none" : text; }

    private enum Target { ZONE, RESOURCE }
    private enum Field {
        NAME, QUEST, ADD_RESOURCE, REMOVE_RESOURCE, LEVEL, POWER, SECONDS, FORAGING_XP, PLAYER_XP,
        RESPAWN, RESPAWN_MULTIPLIER, XP_MULTIPLIER, DROP_MULTIPLIER, MAX_LOGS, MAX_LEAVES,
        LOG_RADIUS, LEAF_RADIUS
    }
    private record PendingInput(Target target, String id, Field field) {}
    private static final class ListHolder implements InventoryHolder { @Override public Inventory getInventory() { return null; } }
    private record ZoneHolder(String id) implements InventoryHolder { @Override public Inventory getInventory() { return null; } }
    private record ResourceHolder(String id) implements InventoryHolder { @Override public Inventory getInventory() { return null; } }
}
