package de.deinname.statsplugin.foraging;

import de.deinname.statsplugin.StatsManager;
import de.deinname.statsplugin.commands.Permissions;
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

public final class ForagingAdminCommand implements CommandExecutor, TabCompleter {
    private final ForagingManager foraging;
    private final StatsManager stats;
    private final ForagingAdminGui gui;

    public ForagingAdminCommand(ForagingManager foraging, StatsManager stats, ForagingAdminGui gui) {
        this.foraging = foraging;
        this.stats = stats;
        this.gui = gui;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!sender.hasPermission(Permissions.ADMIN)) {
            sender.sendMessage("§cNo permission.");
            return true;
        }
        if (args.length == 0 && sender instanceof Player player) {
            gui.open(player);
            return true;
        }
        String sub = args.length == 0 ? "help" : args[0].toLowerCase(Locale.ROOT);
        if (sub.equals("reload")) {
            foraging.reload();
            sender.sendMessage("§aReloaded foraging.yml.");
            return true;
        }
        if (sub.equals("save")) {
            foraging.store().save();
            sender.sendMessage("§aSaved foraging.yml.");
            return true;
        }
        if (sub.equals("validate")) {
            List<String> issues = foraging.store().validate();
            if (issues.isEmpty()) sender.sendMessage("§aNo foraging config issues found.");
            else issues.forEach(issue -> sender.sendMessage("§c- " + issue));
            return true;
        }
        if (sub.equals("zones") || (sub.equals("zone") && args.length > 1 && args[1].equalsIgnoreCase("list"))) {
            sender.sendMessage("§eForaging zones: §f" + String.join(", ", foraging.store().zoneIds()));
            return true;
        }
        if (sub.equals("resources") || (sub.equals("resource") && args.length > 1 && args[1].equalsIgnoreCase("list"))) {
            sender.sendMessage("§eForaging resources: §f" + String.join(", ", foraging.store().resourceIds()));
            return true;
        }
        if (!(sender instanceof Player player)) {
            help(sender);
            return true;
        }
        if (sub.equals("testlook")) {
            testLook(player);
            return true;
        }
        if (sub.equals("debugstatus")) {
            player.sendMessage("§eForaging resources: §f" + foraging.store().resources().size());
            player.sendMessage("§eForaging zones: §f" + foraging.store().zones().size());
            player.sendMessage("§eForaging Power: §f" + foraging.foragingPower(player));
            player.sendMessage("§eForaging Speed: §f" + foraging.foragingSpeed(player));
            player.sendMessage("§eForaging Fortune: §f" + foraging.foragingFortune(player));
            return true;
        }
        if (sub.equals("zone") && args.length >= 3) {
            handleZone(player, args);
            return true;
        }
        if (sub.equals("resource") && args.length >= 3) {
            handleResource(player, args);
            return true;
        }
        help(sender);
        return true;
    }

    private void testLook(Player player) {
        Block block = player.getTargetBlockExact(8);
        if (block == null) {
            player.sendMessage("§cLook at a block.");
            return;
        }
        ForagingManager.LookTest test = foraging.inspect(player, block);
        player.sendMessage("§eForaging testlook");
        player.sendMessage("§7Material: §f" + test.material());
        player.sendMessage("§7Resource: §f" + none(test.resourceId()));
        player.sendMessage("§7Zone: §f" + none(test.zoneId()));
        player.sendMessage("§7Allowed in zone: §f" + (test.resourceId() != null && test.zoneId() != null));
        player.sendMessage("§7Require Leaves: §f" + test.requireLeavesNearby());
        player.sendMessage("§7Logs: §f" + test.logs());
        player.sendMessage("§7Seed Leaves: §f" + test.seedLeaves());
        player.sendMessage("§7Leaves: §f" + test.leaves());
        player.sendMessage("§7Valid: §f" + test.allowed());
        player.sendMessage("§7Reason: §f" + test.reason());
        player.sendMessage("§7Required Power: §f" + test.requiredPower());
        player.sendMessage("§7Player Power: §f" + test.playerPower());
        player.sendMessage("§7Tool Valid: §f" + test.toolValid());
    }

    private void handleZone(Player player, String[] args) {
        String action = args[1].toLowerCase(Locale.ROOT);
        if (action.equals("create") && args.length >= 3) {
            String id = args[2].toLowerCase(Locale.ROOT);
            Location loc = player.getLocation();
            String base = "foragingZones." + id;
            foraging.store().yaml().set(base + ".name", readable(id));
            foraging.store().yaml().set(base + ".enabled", true);
            foraging.store().yaml().set(base + ".world", loc.getWorld().getName());
            setLocation(base + ".pos1", loc);
            setLocation(base + ".pos2", loc);
            foraging.store().yaml().set(base + ".allowedResources", List.of());
            foraging.store().yaml().set(base + ".settings.allowOnlyListedResources", true);
            foraging.store().save();
            foraging.reload();
            player.sendMessage("§aCreated foraging zone §e" + id);
            return;
        }
        if ((action.equals("pos1") || action.equals("pos2")) && args.length >= 3) {
            String id = args[2];
            setLocation("foragingZones." + id + "." + action, player.getLocation());
            foraging.store().save();
            foraging.reload();
            player.sendMessage("§aSet " + action + " for §e" + id);
            return;
        }
        if (action.equals("addresource") && args.length >= 4) {
            String path = "foragingZones." + args[2] + ".allowedResources";
            List<String> values = new ArrayList<>(foraging.store().yaml().getStringList(path));
            if (!values.contains(args[3])) values.add(args[3]);
            foraging.store().set(path, values);
            player.sendMessage("§aUpdated allowed resources.");
        }
    }

    private void handleResource(Player player, String[] args) {
        String action = args[1].toLowerCase(Locale.ROOT);
        if (args.length < 4) {
            player.sendMessage("§cUsage: /foragingadmin resource <setseconds|setrespawn|addlog|addleaf> <id> <value>");
            return;
        }
        String id = args[2];
        switch (action) {
            case "setseconds" -> foraging.store().set("foraging.resources." + id + ".chopping.seconds", Double.parseDouble(args[3]));
            case "setrespawn" -> foraging.store().set("foraging.resources." + id + ".respawnSeconds", Integer.parseInt(args[3]));
            case "addlog" -> addMaterial("foraging.resources." + id + ".logBlocks", args[3]);
            case "addleaf" -> addMaterial("foraging.resources." + id + ".leafBlocks", args[3]);
            default -> player.sendMessage("§cUnknown resource action.");
        }
    }

    private void addMaterial(String path, String material) {
        Material parsed = Material.matchMaterial(material);
        if (parsed == null) return;
        List<String> values = new ArrayList<>(foraging.store().yaml().getStringList(path));
        if (!values.contains(parsed.name())) values.add(parsed.name());
        foraging.store().set(path, values);
    }

    private void setLocation(String path, Location location) {
        foraging.store().yaml().set(path + ".x", location.getBlockX());
        foraging.store().yaml().set(path + ".y", location.getBlockY());
        foraging.store().yaml().set(path + ".z", location.getBlockZ());
    }

    private void help(CommandSender sender) {
        sender.sendMessage("§e/foragingadmin reload|save|validate|testlook|debugstatus");
        sender.sendMessage("§e/foragingadmin zone create|pos1|pos2|list|addresource ...");
        sender.sendMessage("§e/foragingadmin resource list|setseconds|setrespawn|addlog|addleaf ...");
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (!sender.hasPermission(Permissions.ADMIN)) return List.of();
        if (args.length == 1) return filter(List.of("reload", "save", "validate", "testlook", "debugstatus", "zones", "resources", "zone", "resource"), args[0]);
        if (args.length == 2 && args[0].equalsIgnoreCase("zone")) return filter(List.of("create", "pos1", "pos2", "list", "addresource"), args[1]);
        if (args.length == 2 && args[0].equalsIgnoreCase("resource")) return filter(List.of("list", "setseconds", "setrespawn", "addlog", "addleaf"), args[1]);
        return List.of();
    }

    private List<String> filter(Iterable<String> values, String prefix) {
        List<String> output = new ArrayList<>();
        for (String value : values) if (value.toLowerCase(Locale.ROOT).startsWith(prefix.toLowerCase(Locale.ROOT))) output.add(value);
        return output;
    }

    private String none(String value) {
        return value == null || value.isBlank() ? "NONE" : value;
    }

    private String readable(String id) {
        String value = id.replace('_', ' ');
        return value.isEmpty() ? id : Character.toUpperCase(value.charAt(0)) + value.substring(1);
    }
}
