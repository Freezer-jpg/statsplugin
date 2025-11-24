package de.deinname.statsplugin.mining;

import org.bukkit.Bukkit;
import org.bukkit.Color;
import org.bukkit.Material;
import org.bukkit.Particle;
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
import org.bukkit.NamespacedKey;
import org.bukkit.persistence.PersistentDataType;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public final class MiningAdminGui implements Listener {
    private final JavaPlugin plugin;
    private final MiningManager mining;
    private final Map<UUID, PendingInput> pending = new HashMap<>();

    public MiningAdminGui(JavaPlugin plugin, MiningManager mining) {
        this.plugin = plugin;
        this.mining = mining;
    }

    public void open(Player player) {
        Inventory inventory = Bukkit.createInventory(new ListHolder(), 54, "§8Mining Admin");
        fill(inventory);
        int slot = 0;
        for (MiningZone zone : mining.store().zones().stream()
                .sorted(Comparator.comparing(MiningZone::id)).toList()) {
            inventory.setItem(slot++, zoneItem(zone));
            if (slot >= 27) break;
        }
        slot = 27;
        for (MiningResource resource : mining.store().resources().stream()
                .sorted(Comparator.comparing(MiningResource::id)).toList()) {
            inventory.setItem(slot++, resourceItem(resource));
            if (slot >= 53) break;
        }
        inventory.setItem(53, item(Material.BARRIER, "§cClose", List.of()));
        player.openInventory(inventory);
    }

    public void openCleanupConfirm(Player player) {
        Inventory inventory = Bukkit.createInventory(new CleanupHolder(), 27, "§8Confirm Mining Cleanup");
        fill(inventory);
        inventory.setItem(11, item(Material.LIME_CONCRETE, "§aConfirm Cleanup", List.of(
                "§7Deletes only resources with no valid blocks",
                "§7and zones with invalid world/positions.")));
        inventory.setItem(15, item(Material.RED_CONCRETE, "§cCancel", List.of()));
        player.openInventory(inventory);
    }

    private void openZone(Player player, String id) {
        MiningZone zone = mining.store().zone(id).orElse(null);
        if (zone == null) return;
        Inventory inventory = Bukkit.createInventory(new ZoneHolder(id), 54, "§8Mining Zone: " + id);
        fill(inventory);
        inventory.setItem(4, zoneItem(zone));
        inventory.setItem(10, item(zone.enabled() ? Material.LIME_DYE : Material.GRAY_DYE,
                "§eToggle Enabled", List.of("§7" + zone.enabled())));
        inventory.setItem(11, item(Material.NAME_TAG, "§eRename", List.of()));
        inventory.setItem(12, item(Material.LIGHT_WEIGHTED_PRESSURE_PLATE, "§eSet Pos1", List.of()));
        inventory.setItem(13, item(Material.HEAVY_WEIGHTED_PRESSURE_PLATE, "§eSet Pos2", List.of()));
        inventory.setItem(14, item(Material.ENDER_PEARL, "§eTeleport", List.of()));
        inventory.setItem(15, item(Material.GLOWSTONE_DUST, "§eShow Outline", List.of()));
        inventory.setItem(19, item(Material.HOPPER, "§eAllow Only Listed Resources",
                List.of("§7" + zone.allowOnlyListedResources())));
        inventory.setItem(20, item(Material.IRON_BARS, "§eRequire Zone",
                List.of("§7" + zone.requireZone())));
        inventory.setItem(21, item(Material.EXPERIENCE_BOTTLE, "§eRequired Level",
                List.of("§7" + zone.requiredLevel())));
        inventory.setItem(22, item(Material.BOOK, "§eRequired Quest",
                List.of("§7" + value(zone.requiredQuest()), "§7Type clear to remove.")));
        inventory.setItem(23, item(Material.PAPER, "§eRequired Quest State",
                List.of("§7" + value(zone.requiredQuestState()))));
        inventory.setItem(24, item(Material.LIME_CONCRETE, "§eAdd Allowed Resource",
                List.of("§7Enter a resource id in chat.")));
        inventory.setItem(25, item(Material.RED_CONCRETE, "§eRemove Allowed Resource",
                List.of("§7Enter a resource id in chat.")));
        inventory.setItem(45, item(Material.ARROW, "§eBack", List.of()));
        inventory.setItem(53, item(Material.RED_CONCRETE, "§cDelete", List.of("§7Shift-click to confirm")));
        player.openInventory(inventory);
    }

    private void openResource(Player player, String id) {
        MiningResource resource = mining.store().resource(id).orElse(null);
        if (resource == null) return;
        Inventory inventory = Bukkit.createInventory(new ResourceHolder(id), 54, "§8Mining Resource: " + id);
        fill(inventory);
        inventory.setItem(4, resourceItem(resource));
        inventory.setItem(9, item(resource.enabled() ? Material.LIME_DYE : Material.GRAY_DYE,
                "§eToggle Enabled", List.of("§7" + resource.enabled())));
        inventory.setItem(10, item(Material.NAME_TAG, "§eRename", List.of()));
        inventory.setItem(11, item(Material.REDSTONE_TORCH, "§eRequired Breaking Power",
                List.of("§7" + resource.requiredMiningPower())));
        inventory.setItem(12, item(Material.EXPERIENCE_BOTTLE, "§eMining Level",
                List.of("§7" + resource.requiredMiningLevel())));
        inventory.setItem(13, item(Material.CLOCK, "§eRespawn Seconds",
                List.of("§7" + resource.respawnSeconds())));
        inventory.setItem(14, item(Material.LAPIS_LAZULI, "§eMining XP",
                List.of("§7" + resource.miningXp())));
        inventory.setItem(15, item(Material.EXPERIENCE_BOTTLE, "§eMain XP",
                List.of("§7" + resource.mainXp())));
        inventory.setItem(16, item(Material.CLOCK, "§eMining Seconds",
                List.of("§7" + resource.miningSeconds() + "s")));
        inventory.setItem(17, item(resource.replacementBlock(), "§eSet Replacement From Looked Block",
                List.of("§7Current: §f" + resource.replacementBlock())));
        inventory.setItem(19, item(Material.LIME_CONCRETE, "§eAdd Looked-at Block", List.of()));
        inventory.setItem(20, item(Material.RED_CONCRETE, "§eRemove Looked-at Block", List.of()));
        inventory.setItem(21, item(Material.IRON_PICKAXE, "§eToggle PICKAXE Requirement",
                List.of("§7" + resource.requiredToolTypes().contains("PICKAXE"))));
        inventory.setItem(22, item(Material.CHEST, "§eAdd Vanilla Drop From Hand", List.of()));
        inventory.setItem(23, item(Material.ENDER_CHEST, "§eAdd Template Drop From Hand",
                List.of("§7Held item must have item_template_id.")));
        for (int index = 0; index < Math.min(18, resource.drops().size()); index++) {
            inventory.setItem(27 + index, dropItem(resource.drops().get(index), index));
        }
        inventory.setItem(45, item(Material.ARROW, "§eBack", List.of()));
        inventory.setItem(53, item(Material.RED_CONCRETE, "§cDelete Resource",
                List.of("§7Shift-click to confirm")));
        player.openInventory(inventory);
    }

    @EventHandler
    public void onClick(InventoryClickEvent event) {
        if (!(event.getWhoClicked() instanceof Player player)) return;
        InventoryHolder holder = event.getView().getTopInventory().getHolder();
        if (!(holder instanceof ListHolder || holder instanceof ZoneHolder
                || holder instanceof ResourceHolder || holder instanceof CleanupHolder)) return;
        event.setCancelled(true);
        if (holder instanceof CleanupHolder) {
            if (event.getRawSlot() == 11) {
                int removed = mining.store().cleanupInvalid();
                player.sendMessage("§aMining cleanup removed §e" + removed + "§a invalid entries.");
                open(player);
            } else if (event.getRawSlot() == 15) {
                open(player);
            }
            return;
        }
        if (holder instanceof ListHolder) {
            ItemStack clicked = event.getCurrentItem();
            if (clicked == null || !clicked.hasItemMeta() || clicked.getItemMeta().getLore() == null) return;
            String first = org.bukkit.ChatColor.stripColor(clicked.getItemMeta().getLore().getFirst());
            if (first.startsWith("Zone: ")) {
                String id = first.substring(6);
                MiningZone zone = mining.store().zone(id).orElse(null);
                if (zone == null) return;
                if (event.getClick() == ClickType.SHIFT_RIGHT) teleport(player, zone);
                else if (event.getClick() == ClickType.MIDDLE) setZoneLocation(id, player);
                else openZone(player, id);
            } else if (first.startsWith("Resource: ")) {
                openResource(player, first.substring(10));
            }
            return;
        }
        if (holder instanceof ZoneHolder zoneHolder) {
            handleZoneClick(player, zoneHolder.id(), event);
        } else if (holder instanceof ResourceHolder resourceHolder) {
            handleResourceClick(player, resourceHolder.id(), event);
        }
    }

    private void handleZoneClick(Player player, String id, InventoryClickEvent event) {
        MiningZone zone = mining.store().zone(id).orElse(null);
        if (zone == null) return;
        String base = "miningZones." + id;
        switch (event.getRawSlot()) {
            case 10 -> mining.store().set(base + ".enabled", !zone.enabled());
            case 11 -> request(player, Target.ZONE, id, Field.NAME);
            case 12 -> setPosition(base + ".pos1", player);
            case 13 -> setPosition(base + ".pos2", player);
            case 14 -> teleport(player, zone);
            case 15 -> showOutline(player, id);
            case 19 -> mining.store().set(base + ".settings.allowOnlyListedResources",
                    !zone.allowOnlyListedResources());
            case 20 -> mining.store().set(base + ".settings.requireZone", !zone.requireZone());
            case 21 -> request(player, Target.ZONE, id, Field.LEVEL);
            case 22 -> request(player, Target.ZONE, id, Field.QUEST);
            case 23 -> mining.store().set(base + ".requirements.requiredQuestState",
                    nextState(zone.requiredQuestState()));
            case 24 -> request(player, Target.ZONE, id, Field.ADD_RESOURCE);
            case 25 -> request(player, Target.ZONE, id, Field.REMOVE_RESOURCE);
            case 45 -> { open(player); return; }
            case 53 -> {
                if (event.isShiftClick()) {
                    mining.store().deleteZone(id);
                    open(player);
                    return;
                }
            }
            default -> { return; }
        }
        if (!(event.getRawSlot() == 11 || event.getRawSlot() == 21 || event.getRawSlot() == 22
                || event.getRawSlot() == 24 || event.getRawSlot() == 25)) {
            openZone(player, id);
        }
    }

    private void handleResourceClick(Player player, String id, InventoryClickEvent event) {
        MiningResource resource = mining.store().resource(id).orElse(null);
        if (resource == null) return;
        if (event.getRawSlot() >= 27 && event.getRawSlot() < 45) {
            int index = event.getRawSlot() - 27;
            if (index >= resource.drops().size()) return;
            if (event.getClick() == ClickType.SHIFT_RIGHT) {
                removeDrop(id, index);
                openResource(player, id);
            } else if (event.getClick() == ClickType.RIGHT) {
                request(player, Target.RESOURCE, id, Field.DROP_MAX, index);
            } else if (event.getClick() == ClickType.MIDDLE) {
                request(player, Target.RESOURCE, id, Field.DROP_CHANCE, index);
            } else {
                request(player, Target.RESOURCE, id, Field.DROP_MIN, index);
            }
            return;
        }
        switch (event.getRawSlot()) {
            case 9 -> mining.store().set("mining.resources." + id + ".enabled", !resource.enabled());
            case 10 -> request(player, Target.RESOURCE, id, Field.NAME);
            case 11 -> request(player, Target.RESOURCE, id, Field.POWER);
            case 12 -> request(player, Target.RESOURCE, id, Field.LEVEL);
            case 13 -> request(player, Target.RESOURCE, id, Field.RESPAWN);
            case 14 -> request(player, Target.RESOURCE, id, Field.MINING_XP);
            case 15 -> request(player, Target.RESOURCE, id, Field.MAIN_XP);
            case 16 -> request(player, Target.RESOURCE, id, Field.MINING_SECONDS);
            case 17 -> setReplacementFromLook(player, id);
            case 19 -> changeLookBlock(player, id, true);
            case 20 -> changeLookBlock(player, id, false);
            case 21 -> {
                List<String> tools = new ArrayList<>(resource.requiredToolTypes());
                if (tools.contains("PICKAXE")) tools.remove("PICKAXE"); else tools.add("PICKAXE");
                mining.store().set("mining.resources." + id + ".requirements.requiredToolTypes", tools);
            }
            case 22 -> addHeldDrop(player, id, false);
            case 23 -> addHeldDrop(player, id, true);
            case 45 -> { open(player); return; }
            case 53 -> {
                if (event.isShiftClick()) {
                    mining.store().deleteResource(id);
                    open(player);
                    return;
                }
            }
            default -> { return; }
        }
        if (event.getRawSlot() == 9 || event.getRawSlot() == 17 || event.getRawSlot() >= 19) {
            openResource(player, id);
        }
    }

    @EventHandler
    public void onChat(AsyncPlayerChatEvent event) {
        PendingInput input = pending.remove(event.getPlayer().getUniqueId());
        if (input == null) return;
        event.setCancelled(true);
        if (input.expiresAt() < System.currentTimeMillis()) return;
        String message = event.getMessage().trim();
        Bukkit.getScheduler().runTask(plugin, () -> {
            if (!message.equalsIgnoreCase("cancel")) applyInput(input, message);
            if (input.target() == Target.ZONE) openZone(event.getPlayer(), input.id());
            else openResource(event.getPlayer(), input.id());
        });
    }

    private void request(Player player, Target target, String id, Field field) {
        request(player, target, id, field, -1);
    }

    private void request(Player player, Target target, String id, Field field, int index) {
        pending.put(player.getUniqueId(), new PendingInput(target, id, field, index,
                System.currentTimeMillis() + 30_000L));
        player.closeInventory();
        player.sendMessage("§eType the new value in chat, or type cancel.");
    }

    private void applyInput(PendingInput input, String message) {
        String base = input.target() == Target.ZONE
                ? "miningZones." + input.id()
                : "mining.resources." + input.id();
        try {
            switch (input.field()) {
                case NAME -> mining.store().set(base + ".name", message);
                case LEVEL -> mining.store().set(base + (input.target() == Target.ZONE
                        ? ".requirements.requiredPlayerLevel" : ".requirements.requiredMiningLevel"),
                        Math.max(0, Integer.parseInt(message)));
                case QUEST -> mining.store().set(base + ".requirements.requiredQuest",
                        message.equalsIgnoreCase("clear") ? "" : message);
                case POWER -> mining.store().set(base + ".requirements.requiredBreakingPower",
                        Math.max(0, Double.parseDouble(message)));
                case RESPAWN -> mining.store().set(base + ".respawnSeconds",
                        Math.max(1, Integer.parseInt(message)));
                case MINING_XP -> mining.store().set(base + ".mining.miningXp",
                        Math.max(0, Double.parseDouble(message)));
                case MAIN_XP -> mining.store().set(base + ".mining.playerXp",
                        Math.max(0, Double.parseDouble(message)));
                case MINING_SECONDS -> mining.store().set(base + ".mining.miningSeconds",
                        Math.max(0.05, Double.parseDouble(message)));
                case DROP_MIN, DROP_MAX, DROP_CHANCE -> editDrop(input, message);
                case ADD_RESOURCE, REMOVE_RESOURCE -> {
                    String path = base + ".allowedResources";
                    List<String> resources = new ArrayList<>(mining.store().yaml().getStringList(path));
                    if (input.field() == Field.ADD_RESOURCE
                            && mining.store().resource(message).isPresent()
                            && !resources.contains(message)) resources.add(message);
                    if (input.field() == Field.REMOVE_RESOURCE) resources.remove(message);
                    mining.store().set(path, resources);
                }
            }
        } catch (NumberFormatException ignored) {
        }
    }

    private void setZoneLocation(String id, Player player) {
        setPosition("miningZones." + id + ".pos1", player);
        setPosition("miningZones." + id + ".pos2", player);
    }

    private void setPosition(String path, Player player) {
        mining.store().yaml().set(path + ".x", player.getLocation().getBlockX());
        mining.store().yaml().set(path + ".y", player.getLocation().getBlockY());
        mining.store().yaml().set(path + ".z", player.getLocation().getBlockZ());
        mining.store().save();
        mining.reload();
    }

    private void changeLookBlock(Player player, String resourceId, boolean add) {
        Block block = player.getTargetBlockExact(8);
        if (block == null) return;
        String path = "mining.resources." + resourceId + ".blocks";
        List<String> blocks = new ArrayList<>(mining.store().yaml().getStringList(path));
        if (add && !blocks.contains(block.getType().name())) blocks.add(block.getType().name());
        if (!add) blocks.remove(block.getType().name());
        mining.store().set(path, blocks);
    }

    private void setReplacementFromLook(Player player, String resourceId) {
        Block block = player.getTargetBlockExact(8);
        if (block == null) {
            player.sendMessage("§cLook at a block.");
            return;
        }
        mining.store().set("mining.resources." + resourceId + ".replacementBlock",
                block.getType().name());
    }

    private void addHeldDrop(Player player, String resourceId, boolean template) {
        ItemStack held = player.getInventory().getItemInMainHand();
        if (held.getType().isAir()) return;
        List<Map<?, ?>> drops = new ArrayList<>(mining.store().yaml()
                .getMapList("mining.resources." + resourceId + ".drops"));
        Map<String, Object> drop = new java.util.LinkedHashMap<>();
        drop.put("minAmount", held.getAmount());
        drop.put("maxAmount", held.getAmount());
        drop.put("chance", 100);
        if (template) {
            String templateId = held.hasItemMeta() ? held.getItemMeta().getPersistentDataContainer().get(
                    new NamespacedKey(plugin, "item_template_id"), PersistentDataType.STRING) : null;
            if (templateId == null) {
                player.sendMessage("§cThe held item has no item_template_id.");
                return;
            }
            drop.put("type", "ITEM_TEMPLATE");
            drop.put("templateId", templateId);
        } else {
            drop.put("type", "VANILLA");
            drop.put("material", held.getType().name());
        }
        drops.add(drop);
        mining.store().set("mining.resources." + resourceId + ".drops", drops);
    }

    private void editDrop(PendingInput input, String message) {
        String path = "mining.resources." + input.id() + ".drops";
        List<Map<?, ?>> current = mining.store().yaml().getMapList(path);
        if (input.index() < 0 || input.index() >= current.size()) return;
        List<Map<String, Object>> drops = mutableDrops(current);
        String field = switch (input.field()) {
            case DROP_MIN -> "minAmount";
            case DROP_MAX -> "maxAmount";
            case DROP_CHANCE -> "chance";
            default -> throw new IllegalStateException();
        };
        double value = Double.parseDouble(message);
        if (field.equals("chance")) {
            drops.get(input.index()).put(field, Math.max(0, Math.min(100, value)));
        } else {
            int amount = Math.max(1, (int) value);
            Map<String, Object> drop = drops.get(input.index());
            drop.put(field, amount);
            int currentMin = number(drop.get("minAmount"), number(drop.get("amount"), 1));
            int currentMax = number(drop.get("maxAmount"), number(drop.get("amount"), currentMin));
            if (field.equals("minAmount") && currentMax < amount) drop.put("maxAmount", amount);
            if (field.equals("maxAmount") && currentMin > amount) drop.put("minAmount", amount);
            drop.remove("amount");
            drop.remove("min");
            drop.remove("max");
        }
        mining.store().set(path, drops);
    }

    private int number(Object value, int fallback) {
        if (value instanceof Number number) return number.intValue();
        try { return value == null ? fallback : (int) Math.round(Double.parseDouble(String.valueOf(value))); }
        catch (NumberFormatException ex) { return fallback; }
    }

    private void removeDrop(String resourceId, int index) {
        String path = "mining.resources." + resourceId + ".drops";
        List<Map<String, Object>> drops = mutableDrops(mining.store().yaml().getMapList(path));
        if (index < 0 || index >= drops.size()) return;
        drops.remove(index);
        mining.store().set(path, drops);
    }

    private List<Map<String, Object>> mutableDrops(List<Map<?, ?>> source) {
        List<Map<String, Object>> output = new ArrayList<>();
        for (Map<?, ?> raw : source) {
            Map<String, Object> copy = new java.util.LinkedHashMap<>();
            raw.forEach((key, value) -> copy.put(String.valueOf(key), value));
            output.add(copy);
        }
        return output;
    }

    private void teleport(Player player, MiningZone zone) {
        if (Bukkit.getWorld(zone.world()) != null) {
            player.teleport(new org.bukkit.Location(Bukkit.getWorld(zone.world()),
                    (zone.x1() + zone.x2()) / 2.0, (zone.y1() + zone.y2()) / 2.0,
                    (zone.z1() + zone.z2()) / 2.0));
        }
    }

    public void showOutline(Player player, String zoneId) {
        MiningZone zone = mining.store().zone(zoneId).orElse(null);
        if (zone == null || Bukkit.getWorld(zone.world()) == null) return;
        var dust = new Particle.DustOptions(Color.AQUA, 1);
        for (int x = Math.min(zone.x1(), zone.x2()); x <= Math.max(zone.x1(), zone.x2()); x++) {
            for (int z : List.of(Math.min(zone.z1(), zone.z2()), Math.max(zone.z1(), zone.z2()))) {
                player.spawnParticle(Particle.DUST, x + .5, zone.y1() + .5, z + .5, 1, dust);
            }
        }
        for (int z = Math.min(zone.z1(), zone.z2()); z <= Math.max(zone.z1(), zone.z2()); z++) {
            for (int x : List.of(Math.min(zone.x1(), zone.x2()), Math.max(zone.x1(), zone.x2()))) {
                player.spawnParticle(Particle.DUST, x + .5, zone.y1() + .5, z + .5, 1, dust);
            }
        }
    }

    public void hideOutline(Player player) {
        player.sendMessage("§7Mining outlines are temporary and have already faded.");
    }

    private String nextState(String current) {
        if (current == null || current.isBlank()) return "ACTIVE";
        return switch (current.toUpperCase()) {
            case "ACTIVE" -> "READY_TO_CLAIM";
            case "READY_TO_CLAIM" -> "COMPLETED";
            default -> "";
        };
    }

    private ItemStack zoneItem(MiningZone zone) {
        return item(Material.COMPASS, "§e" + zone.name(), List.of(
                "§7Zone: §f" + zone.id(), "§7World: §f" + zone.world(),
                "§7Pos1: §f" + zone.x1() + "," + zone.y1() + "," + zone.z1(),
                "§7Pos2: §f" + zone.x2() + "," + zone.y2() + "," + zone.z2(),
                "§7Enabled: §f" + zone.enabled(), "§7Resources: §f" + String.join(", ", zone.allowedResources()),
                "§7Require zone/list only: §f" + zone.requireZone() + "/" + zone.allowOnlyListedResources(),
                "§7Required player/mining level: §f" + zone.requiredPlayerLevel() + "/"
                        + zone.requiredMiningLevel(), "", "§eClick to edit",
                "§eShift Right: teleport", "§eMiddle: move here"));
    }

    private ItemStack resourceItem(MiningResource resource) {
        List<String> lore = new ArrayList<>(List.of(
                "§7Resource: §f" + resource.id(), "§7Blocks: §f" + resource.blocks(),
                "§7Replacement: §f" + resource.replacementBlock(),
                "§7Enabled: §f" + resource.enabled(),
                "§7Breaking Power: §f" + resource.requiredBreakingPower(),
                "§7Mining Level: §f" + resource.requiredMiningLevel(),
                "§7Mining Seconds: §f" + resource.miningSeconds(),
                "§7Respawn: §f" + resource.respawnSeconds() + "s",
                "§7Mining/Main XP: §f" + resource.miningXp() + " / " + resource.mainXp(),
                "§7Tools: §f" + resource.requiredToolTypes(),
                "§7Drops:"));
        for (int index = 0; index < resource.drops().size(); index++) {
            MiningResource.Drop drop = resource.drops().get(index);
            lore.add("§8#" + index + " §f" + (drop.type() == MiningResource.Drop.Type.VANILLA
                    ? drop.material() : drop.templateId()) + " §7x" + drop.minAmount()
                    + "-" + drop.maxAmount() + " @ " + drop.chance() + "%");
        }
        lore.add("");
        lore.add("§eClick to edit");
        return item(resource.displayBlock(), "§a" + resource.name(), lore);
    }

    private ItemStack dropItem(MiningResource.Drop drop, int index) {
        Material icon = drop.type() == MiningResource.Drop.Type.VANILLA
                ? drop.material() : Material.ENDER_CHEST;
        String id = drop.type() == MiningResource.Drop.Type.VANILLA
                ? drop.material().name() : drop.templateId();
        return item(icon, "§eDrop #" + index + ": §f" + id, List.of(
                "§7Type: §f" + drop.type(),
                "§7Amount: §f" + drop.minAmount() + "-" + drop.maxAmount(),
                "§7Chance: §f" + drop.chance() + "%",
                "",
                "§eLeft: edit minimum",
                "§eRight: edit maximum",
                "§eMiddle: edit chance",
                "§cShift Right: remove"));
    }

    private void fill(Inventory inventory) {
        ItemStack filler = item(Material.BLACK_STAINED_GLASS_PANE, " ", List.of());
        for (int slot = 0; slot < inventory.getSize(); slot++) inventory.setItem(slot, filler);
    }

    private ItemStack item(Material material, String name, List<String> lore) {
        ItemStack item = new ItemStack(material);
        ItemMeta meta = item.getItemMeta();
        meta.setDisplayName(name);
        meta.setLore(new ArrayList<>(lore));
        item.setItemMeta(meta);
        return item;
    }

    private String value(String value) { return value == null || value.isBlank() ? "None" : value; }
    private record ListHolder() implements InventoryHolder { public Inventory getInventory() { return null; } }
    private record ZoneHolder(String id) implements InventoryHolder { public Inventory getInventory() { return null; } }
    private record ResourceHolder(String id) implements InventoryHolder { public Inventory getInventory() { return null; } }
    private record CleanupHolder() implements InventoryHolder { public Inventory getInventory() { return null; } }
    private enum Target { ZONE, RESOURCE }
    private enum Field {
        NAME, LEVEL, QUEST, POWER, RESPAWN, MINING_XP, MAIN_XP, MINING_SECONDS,
        DROP_MIN, DROP_MAX, DROP_CHANCE, ADD_RESOURCE, REMOVE_RESOURCE
    }
    private record PendingInput(Target target, String id, Field field, int index, long expiresAt) {}
}
