package de.deinname.statsplugin.quests.area;

import de.deinname.statsplugin.commands.Permissions;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;

import java.util.List;
import java.util.Locale;

public final class QuestAreaCommand implements CommandExecutor, TabCompleter {
    private final QuestAreaManager areas;
    private final QuestAreaGui gui;

    public QuestAreaCommand(QuestAreaManager areas, QuestAreaGui gui) {
        this.areas = areas;
        this.gui = gui;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!sender.hasPermission(Permissions.ADMIN)) return true;
        if (args.length == 0) {
            if (sender instanceof Player player) gui.open(player);
            return true;
        }
        String sub = args[0].toLowerCase(Locale.ROOT);
        if (sub.equals("reload")) {
            areas.reload();
            sender.sendMessage("§aReloaded quest_areas.yml.");
            return true;
        }
        if (sub.equals("list")) {
            sender.sendMessage("§aQuest areas: §f" + String.join(", ", areas.ids()));
            return true;
        }
        if (!(sender instanceof Player player)) {
            sender.sendMessage("§cThis action requires a player.");
            return true;
        }
        if (args.length < 2) {
            player.sendMessage("§cUsage: /questarea <create|delete|pos1|pos2|tp|show|hide> <areaId>");
            return true;
        }
        String id = args[1].toLowerCase(Locale.ROOT);
        QuestArea area = areas.get(id);
        switch (sub) {
            case "create" -> {
                if (area != null) {
                    player.sendMessage("§cThat area already exists.");
                    return true;
                }
                Location location = player.getLocation();
                areas.put(new QuestArea(id, readable(id), location.getWorld().getName(), QuestArea.Shape.CUBOID,
                        location.getX(), location.getY(), location.getZ(),
                        location.getX(), location.getY() + 2, location.getZ(),
                        true, List.of(), List.of(), false, 0));
                player.sendMessage("§aCreated area §f" + id + "§a. Set pos1 and pos2.");
            }
            case "delete" -> player.sendMessage(areas.delete(id) ? "§aArea deleted." : "§cUnknown area.");
            case "pos1" -> {
                if (area == null) player.sendMessage("§cUnknown area.");
                else {
                    areas.put(area.withPos1(player.getLocation()));
                    player.sendMessage("§aSet pos1 for §f" + id);
                }
            }
            case "pos2" -> {
                if (area == null) player.sendMessage("§cUnknown area.");
                else {
                    areas.put(area.withPos2(player.getLocation()));
                    player.sendMessage("§aSet pos2 for §f" + id);
                }
            }
            case "tp" -> {
                if (area == null) player.sendMessage("§cUnknown area.");
                else {
                    World world = Bukkit.getWorld(area.worldName());
                    if (world == null) player.sendMessage("§cArea world is not loaded.");
                    else player.teleport(area.center(world));
                }
            }
            case "show" -> {
                if (area == null) player.sendMessage("§cUnknown area.");
                else areas.showOutline(player, area);
            }
            case "hide" -> player.sendMessage("§7Area outlines are temporary and already hidden.");
            default -> player.sendMessage("§cUnknown subcommand.");
        }
        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (!sender.hasPermission(Permissions.ADMIN)) return List.of();
        if (args.length == 1) return filter(List.of("list", "create", "delete", "pos1", "pos2", "tp", "show", "hide", "reload"), args[0]);
        if (args.length == 2 && !args[0].equalsIgnoreCase("create")) return filter(areas.ids().stream().toList(), args[1]);
        return List.of();
    }

    private List<String> filter(List<String> values, String prefix) {
        String lower = prefix.toLowerCase(Locale.ROOT);
        return values.stream().filter(value -> value.toLowerCase(Locale.ROOT).startsWith(lower)).sorted().toList();
    }

    private String readable(String id) {
        StringBuilder result = new StringBuilder();
        for (String part : id.split("_")) {
            if (part.isBlank()) continue;
            if (!result.isEmpty()) result.append(' ');
            result.append(Character.toUpperCase(part.charAt(0))).append(part.substring(1));
        }
        return result.toString();
    }
}
