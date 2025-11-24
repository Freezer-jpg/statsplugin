package de.deinname.statsplugin.mining;

import de.deinname.statsplugin.StatsManager;
import de.deinname.statsplugin.commands.Permissions;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

public final class MiningAdminCommand implements CommandExecutor, TabCompleter {
    private final MiningManager mining;
    private final MiningAdminGui gui;
    private final StatsManager stats;

    public MiningAdminCommand(MiningManager mining, MiningAdminGui gui, StatsManager stats) {
        this.mining = mining;
        this.gui = gui;
        this.stats = stats;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!sender.hasPermission(Permissions.ADMIN)) {
            sender.sendMessage("§cNo permission.");
            return true;
        }
        if (args.length == 0) {
            if (sender instanceof Player player) gui.open(player);
            else help(sender);
            return true;
        }
        String sub = args[0].toLowerCase(Locale.ROOT);
        if (sub.equals("reload")) {
            mining.reload();
            sender.sendMessage("§aReloaded mining.yml.");
            return true;
        }
        if (sub.equals("save")) {
            mining.store().save();
            sender.sendMessage("§aSaved mining.yml.");
            return true;
        }
        if (sub.equals("validate") || sub.equals("cleanup")) {
            List<String> issues = mining.store().validate();
            if (issues.isEmpty()) sender.sendMessage("§aNo invalid mining zones found.");
            else issues.forEach(issue -> sender.sendMessage("§c- " + issue));
            if (sub.equals("cleanup")) {
                if (sender instanceof Player player) gui.openCleanupConfirm(player);
                else sender.sendMessage("§eRun cleanup in-game to use the confirmation GUI.");
            }
            return true;
        }
        if (sub.equals("list") || sub.equals("listzones") || sub.equals("listresources")) {
            if (!sub.equals("listresources")) {
                sender.sendMessage("§eZones: §f" + String.join(", ", mining.store().zoneIds()));
            }
            if (!sub.equals("listzones")) {
                sender.sendMessage("§eResources: §f" + String.join(", ", mining.store().resourceIds()));
            }
            return true;
        }
        if (List.of("getstats", "setbreakingpower", "setminingspeed", "setminingluck").contains(sub)) {
            handlePlayerStats(sender, args, sub);
            return true;
        }
        if (sub.equals("setformula")) {
            if (args.length < 3) {
                sender.sendMessage("§cUsage: /miningadmin setformula <name> <formula>");
                return true;
            }
            String formula = String.join(" ", java.util.Arrays.copyOfRange(args, 2, args.length));
            mining.store().set("mining.formulas." + args[1], formula);
            sender.sendMessage("§aUpdated mining formula §e" + args[1]);
            return true;
        }
        if (!(sender instanceof Player player)) {
            sender.sendMessage("Only players can edit mining locations.");
            return true;
        }
        if (sub.equals("testlook")) {
            testLook(player);
            return true;
        }
        switch (sub) {
            case "create", "createzone" -> create(player, args);
            case "delete", "deletezone" -> zoneId(player, args, id -> mining.store().deleteZone(id));
            case "createresource" -> createResource(player, args);
            case "deleteresource" -> resourceId(player, args, mining.store()::deleteResource);
            case "pos1", "pos2" -> setPosition(player, args, sub);
            case "tp" -> zoneId(player, args, id -> mining.store().zone(id).ifPresent(zone ->
                    player.teleport(new Location(player.getServer().getWorld(zone.world()),
                            (zone.x1() + zone.x2()) / 2.0, (zone.y1() + zone.y2()) / 2.0,
                            (zone.z1() + zone.z2()) / 2.0))));
            case "show" -> zoneId(player, args, id -> gui.showOutline(player, id));
            case "hide" -> gui.hideOutline(player);
            case "addresource", "removeresource" -> changeResource(player, args, sub.equals("addresource"));
            case "setlevel", "setpower", "setrespawn", "setseconds", "setbasetime", "setminingxp" ->
                    setResourceNumber(player, args, sub);
            case "adddrop" -> addDrop(player, args);
            case "editdrop" -> editDrop(player, args);
            case "removedrop" -> removeDrop(player, args);
            case "addlookblock", "removelookblock" -> changeLookBlock(player, args, sub.equals("addlookblock"));
            default -> help(sender);
        }
        return true;
    }

    private void create(Player player, String[] args) {
        if (args.length < 2) {
            player.sendMessage("§cUsage: /miningadmin create <zoneId>");
            return;
        }
        String id = args[1].toLowerCase(Locale.ROOT);
        Location location = player.getLocation();
        String base = "miningZones." + id;
        mining.store().set(base + ".name", readable(id));
        mining.store().set(base + ".enabled", true);
        mining.store().set(base + ".world", location.getWorld().getName());
        setLocation(base + ".pos1", location);
        setLocation(base + ".pos2", location);
        mining.store().set(base + ".allowedResources", List.of());
        mining.store().set(base + ".settings.allowOnlyListedResources", true);
        mining.store().set(base + ".settings.requireZone", true);
        player.sendMessage("§aCreated mining zone §e" + id);
    }

    private void setPosition(Player player, String[] args, String position) {
        zoneId(player, args, id -> {
            setLocation("miningZones." + id + "." + position, player.getLocation());
            player.sendMessage("§aSet " + position + " for §e" + id);
        });
    }

    private void setLocation(String path, Location location) {
        mining.store().yaml().set(path + ".x", location.getBlockX());
        mining.store().yaml().set(path + ".y", location.getBlockY());
        mining.store().yaml().set(path + ".z", location.getBlockZ());
        mining.store().save();
        mining.store().load();
    }

    private void changeResource(Player player, String[] args, boolean add) {
        if (args.length < 3 || mining.store().zone(args[1]).isEmpty()
                || mining.store().resource(args[2]).isEmpty()) {
            player.sendMessage("§cUsage: /miningadmin " + args[0] + " <zoneId> <resourceId>");
            return;
        }
        String path = "miningZones." + args[1] + ".allowedResources";
        List<String> values = new ArrayList<>(mining.store().yaml().getStringList(path));
        if (add && !values.contains(args[2])) values.add(args[2]);
        if (!add) values.remove(args[2]);
        mining.store().set(path, values);
        player.sendMessage("§aUpdated allowed resources.");
    }

    private void setResourceNumber(Player player, String[] args, String sub) {
        if (args.length < 3 || mining.store().resource(args[1]).isEmpty()) {
            player.sendMessage("§cUsage: /miningadmin " + sub + " <resourceId> <value>");
            return;
        }
        try {
            double value = Math.max(0, Double.parseDouble(args[2]));
            String field = switch (sub) {
                case "setlevel" -> "requirements.requiredMiningLevel";
                case "setpower" -> "requirements.requiredBreakingPower";
                case "setseconds", "setbasetime" -> "mining.miningSeconds";
                case "setminingxp" -> "mining.miningXp";
                default -> "respawnSeconds";
            };
            Object stored = List.of("setlevel", "setrespawn").contains(sub) ? (int) value : value;
            mining.store().set("mining.resources." + args[1] + "." + field, stored);
            player.sendMessage("§aUpdated " + field + ".");
        } catch (NumberFormatException ex) {
            player.sendMessage("§cValue must be a number.");
        }
    }

    private void createResource(Player player, String[] args) {
        if (args.length < 2) {
            player.sendMessage("§cUsage: /miningadmin createresource <resourceId>");
            return;
        }
        String id = args[1].toLowerCase(Locale.ROOT);
        if (mining.store().resource(id).isPresent()) {
            player.sendMessage("§cThat resource already exists.");
            return;
        }
        Block looked = player.getTargetBlockExact(8);
        Material material = looked == null ? Material.STONE : looked.getType();
        String base = "mining.resources." + id;
        mining.store().yaml().set(base + ".name", readable(id));
        mining.store().yaml().set(base + ".enabled", true);
        mining.store().yaml().set(base + ".blocks", List.of(material.name()));
        mining.store().yaml().set(base + ".displayBlock", material.name());
        mining.store().yaml().set(base + ".replacementBlock", "BEDROCK");
        mining.store().yaml().set(base + ".respawnSeconds", 30);
        mining.store().yaml().set(base + ".requirements.requiredMiningLevel", 1);
        mining.store().yaml().set(base + ".requirements.requiredBreakingPower", 1.0);
        mining.store().yaml().set(base + ".requirements.requiredToolTypes", List.of("PICKAXE"));
        mining.store().yaml().set(base + ".mining.miningSeconds", 3.0);
        mining.store().yaml().set(base + ".drops", List.of());
        mining.store().save();
        mining.reload();
        player.sendMessage("§aCreated mining resource §e" + id);
    }

    private void addDrop(Player player, String[] args) {
        if (args.length < 7 || mining.store().resource(args[1]).isEmpty()) {
            player.sendMessage("§cUsage: /miningadmin adddrop <resource> <vanilla|template> <id> <min> <max> <chance>");
            return;
        }
        try {
            int min = Math.max(1, Integer.parseInt(args[4]));
            int max = Math.max(min, Integer.parseInt(args[5]));
            double chance = Math.max(0, Math.min(100, Double.parseDouble(args[6])));
            Map<String, Object> drop = new java.util.LinkedHashMap<>();
            drop.put("type", args[2].equalsIgnoreCase("template") ? "ITEM_TEMPLATE" : "VANILLA");
            drop.put(args[2].equalsIgnoreCase("template") ? "templateId" : "material", args[3]);
            drop.put("minAmount", min);
            drop.put("maxAmount", max);
            drop.put("chance", chance);
            String path = "mining.resources." + args[1] + ".drops";
            List<Map<?, ?>> drops = new ArrayList<>(mining.store().yaml().getMapList(path));
            drops.add(drop);
            mining.store().set(path, drops);
            player.sendMessage("§aAdded mining drop.");
        } catch (NumberFormatException ex) {
            player.sendMessage("§cAmount/chance must be numbers.");
        }
    }

    private void editDrop(Player player, String[] args) {
        if (args.length < 5 || mining.store().resource(args[1]).isEmpty()) {
            player.sendMessage("§cUsage: /miningadmin editdrop <resource> <index> <min|max|chance> <value>");
            return;
        }
        try {
            int index = Integer.parseInt(args[2]);
            String field = switch (args[3].toLowerCase(Locale.ROOT)) {
                case "min" -> "minAmount";
                case "max" -> "maxAmount";
                case "chance" -> "chance";
                default -> throw new NumberFormatException();
            };
            String path = "mining.resources." + args[1] + ".drops";
            List<Map<?, ?>> existing = new ArrayList<>(mining.store().yaml().getMapList(path));
            if (index < 0 || index >= existing.size()) throw new NumberFormatException();
            List<Map<String, Object>> drops = new ArrayList<>();
            for (Map<?, ?> raw : existing) {
                Map<String, Object> copy = new java.util.LinkedHashMap<>();
                raw.forEach((key, value) -> copy.put(String.valueOf(key), value));
                drops.add(copy);
            }
            double value = Double.parseDouble(args[4]);
            if (field.equals("chance")) {
                drops.get(index).put(field, Math.max(0, Math.min(100, value)));
            } else {
                int amount = Math.max(1, (int) value);
                drops.get(index).put(field, amount);
                normalizeDropRange(drops.get(index), field, amount);
            }
            mining.store().set(path, drops);
            player.sendMessage("§aUpdated drop " + index + " " + field + ".");
        } catch (NumberFormatException ex) {
            player.sendMessage("§cInvalid drop index, field, or value.");
        }
    }

    private void normalizeDropRange(Map<String, Object> drop, String editedField, int amount) {
        int currentMin = number(drop.get("minAmount"), number(drop.get("amount"), 1));
        int currentMax = number(drop.get("maxAmount"), number(drop.get("amount"), currentMin));
        if (editedField.equals("minAmount") && currentMax < amount) drop.put("maxAmount", amount);
        if (editedField.equals("maxAmount") && currentMin > amount) drop.put("minAmount", amount);
        drop.remove("amount");
        drop.remove("min");
        drop.remove("max");
    }

    private int number(Object value, int fallback) {
        if (value instanceof Number number) return number.intValue();
        try { return value == null ? fallback : (int) Math.round(Double.parseDouble(String.valueOf(value))); }
        catch (NumberFormatException ex) { return fallback; }
    }

    private void removeDrop(Player player, String[] args) {
        if (args.length < 3 || mining.store().resource(args[1]).isEmpty()) {
            player.sendMessage("§cUsage: /miningadmin removedrop <resource> <index>");
            return;
        }
        try {
            int index = Integer.parseInt(args[2]);
            String path = "mining.resources." + args[1] + ".drops";
            List<Map<?, ?>> drops = new ArrayList<>(mining.store().yaml().getMapList(path));
            if (index < 0 || index >= drops.size()) throw new NumberFormatException();
            drops.remove(index);
            mining.store().set(path, drops);
            player.sendMessage("§aRemoved mining drop.");
        } catch (NumberFormatException ex) {
            player.sendMessage("§cInvalid drop index.");
        }
    }

    private void handlePlayerStats(CommandSender sender, String[] args, String sub) {
        if (args.length < 2) {
            sender.sendMessage("§cUsage: /miningadmin " + sub + " <player> [amount]");
            return;
        }
        Player target = Bukkit.getPlayerExact(args[1]);
        if (target == null) {
            sender.sendMessage("§cPlayer must be online.");
            return;
        }
        PlayerMining miningStats = stats.getMining(target);
        if (sub.equals("getstats")) {
            sender.sendMessage("§e" + target.getName() + " §7Mining Level: §f" + miningStats.getLevel());
            sender.sendMessage("§7Breaking Power: §f" + mining.breakingPower(target)
                    + " §7Mining Speed: §f" + mining.miningSpeed(target)
                    + " §7Mining Luck: §f" + mining.miningLuck(target));
            return;
        }
        if (args.length < 3) {
            sender.sendMessage("§cMissing amount.");
            return;
        }
        try {
            double value = Double.parseDouble(args[2]);
            switch (sub) {
                case "setbreakingpower" -> miningStats.setBreakingPowerBonus(value);
                case "setminingspeed" -> miningStats.setMiningSpeedBonus(value);
                case "setminingluck" -> miningStats.setMiningLuckBonus(value);
                default -> { return; }
            }
            stats.saveStats(target.getUniqueId());
            sender.sendMessage("§aUpdated " + sub + " for " + target.getName() + ".");
        } catch (NumberFormatException ex) {
            sender.sendMessage("§cAmount must be a number.");
        }
    }

    private void changeLookBlock(Player player, String[] args, boolean add) {
        if (args.length < 2 || mining.store().resource(args[1]).isEmpty()) {
            player.sendMessage("§cUsage: /miningadmin " + args[0] + " <resourceId>");
            return;
        }
        Block block = player.getTargetBlockExact(8);
        if (block == null) {
            player.sendMessage("§cLook at a block.");
            return;
        }
        String path = "mining.resources." + args[1] + ".blocks";
        List<String> values = new ArrayList<>(mining.store().yaml().getStringList(path));
        if (add && !values.contains(block.getType().name())) values.add(block.getType().name());
        if (!add) values.remove(block.getType().name());
        mining.store().set(path, values);
        player.sendMessage("§a" + (add ? "Added " : "Removed ") + block.getType()
                + (add ? " to " : " from ") + "resource " + args[1] + ".");
    }

    private void testLook(Player player) {
        Block block = player.getTargetBlockExact(8);
        if (block == null) {
            player.sendMessage("Â§cLook at a block.");
            return;
        }
        MiningManager.LookTest test = mining.inspect(player, block);
        Location location = test.location();
        player.sendMessage("§7session progress: §f" + String.format("%.2f", test.currentSessionProgress()));
        player.sendMessage("§7blockData: §f" + test.blockData());
        player.sendMessage("§7active session for location: §f" + test.activeSessionForLocation());
        player.sendMessage("Â§eMining testlook");
        player.sendMessage("Â§7gamemode: Â§f" + test.gameMode());
        player.sendMessage("Â§7is OP: Â§f" + test.op());
        player.sendMessage("Â§7bypass active: Â§f" + test.bypassActive());
        player.sendMessage("Â§7has bypass permission: Â§f" + test.hasBypassPermission());
        player.sendMessage("Â§7allowOpBypass: Â§f" + test.allowOpBypass());
        player.sendMessage("Â§7material: Â§f" + test.material());
        player.sendMessage("Â§7location: Â§f" + location.getWorld().getName()
                + " " + location.getBlockX() + " " + location.getBlockY() + " " + location.getBlockZ());
        player.sendMessage("Â§7configured resource: Â§f" + none(test.configuredResourceId()));
        player.sendMessage("Â§7matched resource: Â§f" + none(test.matchedResourceId()));
        player.sendMessage("Â§7containing zone: Â§f" + none(test.containingZoneId()));
        player.sendMessage("Â§7matched zone: Â§f" + none(test.matchedZoneId()));
        player.sendMessage("Â§7allowed in zone: Â§f" + test.allowedInZone());
        player.sendMessage("Â§7required BreakingPower: Â§f" + test.requiredBreakingPower());
        player.sendMessage("Â§7tool: Â§f" + test.toolMaterial() + " Â§7valid: Â§f" + test.toolValid());
        player.sendMessage("Â§7player BreakingPower: Â§f" + mining.breakingPower(player));
        player.sendMessage("Â§7reason: Â§f" + test.reason());
    }

    private String none(String value) {
        return value == null || value.isBlank() ? "NONE" : value;
    }

    private void zoneId(Player player, String[] args, java.util.function.Consumer<String> action) {
        if (args.length < 2 || mining.store().zone(args[1]).isEmpty()) {
            player.sendMessage("§cUnknown or missing zone id.");
            return;
        }
        action.accept(args[1]);
    }

    private void resourceId(Player player, String[] args, java.util.function.Consumer<String> action) {
        if (args.length < 2 || mining.store().resource(args[1]).isEmpty()) {
            player.sendMessage("§cUnknown or missing resource id.");
            return;
        }
        action.accept(args[1]);
    }

    private void help(CommandSender sender) {
        sender.sendMessage("§e/miningadmin §7- open mining editor");
        sender.sendMessage("§e/miningadmin createzone|deletezone|pos1|pos2|tp|show|hide|reload");
        sender.sendMessage("§e/miningadmin addresource|removeresource <zone> <resource>");
        sender.sendMessage("§e/miningadmin addlookblock|removelookblock <resource>");
        sender.sendMessage("§e/miningadmin setlevel|setpower|setseconds|setminingxp|setrespawn");
        sender.sendMessage("§e/miningadmin adddrop|editdrop|removedrop <resource> ...");
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (!sender.hasPermission(Permissions.ADMIN)) return List.of();
        List<String> subs = List.of("list", "listzones", "listresources", "createzone", "deletezone",
                "pos1", "pos2", "tp", "show", "hide", "reload", "save", "validate", "cleanup",
                "addresource", "removeresource", "createresource", "deleteresource",
                "setlevel", "setpower", "setseconds", "setbasetime", "setminingxp", "setrespawn",
                "addlookblock", "removelookblock", "adddrop", "editdrop", "removedrop", "setformula",
                "testlook", "getstats", "setbreakingpower", "setminingspeed", "setminingluck");
        if (args.length == 1) return filter(subs, args[0]);
        String sub = args[0].toLowerCase(Locale.ROOT);
        if (args.length == 2) {
            if (List.of("setlevel", "setpower", "setseconds", "setbasetime", "setminingxp",
                    "setrespawn", "addlookblock", "removelookblock", "deleteresource",
                    "adddrop", "editdrop", "removedrop").contains(sub)) {
                return filter(mining.store().resourceIds(), args[1]);
            }
            if (List.of("getstats", "setbreakingpower", "setminingspeed", "setminingluck").contains(sub)) {
                return filter(Bukkit.getOnlinePlayers().stream().map(Player::getName).toList(), args[1]);
            }
            if (sub.equals("setformula")) {
                return filter(List.of("actualMiningSeconds"), args[1]);
            }
            return filter(mining.store().zoneIds(), args[1]);
        }
        if (args.length == 3 && List.of("addresource", "removeresource").contains(sub)) {
            return filter(mining.store().resourceIds(), args[2]);
        }
        if (args.length == 3 && sub.equals("adddrop")) return filter(List.of("vanilla", "template"), args[2]);
        if (args.length == 4 && sub.equals("adddrop") && args[2].equalsIgnoreCase("vanilla")) {
            return filter(java.util.Arrays.stream(Material.values()).map(Enum::name).toList(), args[3]);
        }
        if (args.length == 4 && sub.equals("adddrop") && args[2].equalsIgnoreCase("template")) {
            return filter(mining.store().itemTemplateIds(), args[3]);
        }
        if (args.length == 4 && sub.equals("editdrop")) {
            return filter(List.of("min", "max", "chance"), args[3]);
        }
        return List.of();
    }

    private List<String> filter(Iterable<String> values, String prefix) {
        List<String> output = new ArrayList<>();
        for (String value : values) if (value.toLowerCase(Locale.ROOT)
                .startsWith(prefix.toLowerCase(Locale.ROOT))) output.add(value);
        return output;
    }

    private String readable(String id) {
        String value = id.replace('_', ' ');
        return Character.toUpperCase(value.charAt(0)) + value.substring(1);
    }
}
