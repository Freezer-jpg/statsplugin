package de.deinname.statsplugin.quests.object;

import de.deinname.statsplugin.commands.Permissions;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;

import java.util.List;
import java.util.Locale;

public final class QuestObjectCommand implements CommandExecutor, TabCompleter {
    private final QuestObjectManager objects;
    private final QuestObjectGui gui;

    public QuestObjectCommand(QuestObjectManager objects, QuestObjectGui gui) {
        this.objects = objects;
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
            objects.reload();
            sender.sendMessage("§aReloaded quest_objects.yml.");
            return true;
        }
        if (sub.equals("list")) {
            sender.sendMessage("§aQuest objects: §f" + String.join(", ", objects.ids()));
            return true;
        }
        if (!(sender instanceof Player player)) {
            sender.sendMessage("§cThis action requires a player.");
            return true;
        }
        if (args.length < 2) {
            player.sendMessage("§cUsage: /questobject <create|delete|move|tp|show|hide|respawn> <objectId>");
            return true;
        }
        String id = args[1].toLowerCase(Locale.ROOT);
        QuestObject object = objects.get(id);
        switch (sub) {
            case "create" -> {
                if (object != null) {
                    player.sendMessage("§cThat quest object already exists.");
                    return true;
                }
                if (args.length >= 3 && !args[2].equalsIgnoreCase("ITEM_DISPLAY")) {
                    player.sendMessage("§cOnly ITEM_DISPLAY is supported.");
                    return true;
                }
                Location location = player.getLocation();
                objects.put(new QuestObject(
                        id, readable(id), QuestObject.Type.ITEM_DISPLAY,
                        location.getWorld().getName(), location.getX(), location.getY(), location.getZ(),
                        location.getYaw(), location.getPitch(), true,
                        new QuestObject.Display(null, Material.STONE.name(), null, 1.0f, true),
                        new QuestObject.Interaction(3.0, true, false),
                        new QuestObject.Gather(false, 30, QuestObject.GatherMode.PER_PLAYER, false),
                        new QuestObject.Visibility(QuestObject.VisibilityMode.ALWAYS, null, null),
                        List.of(), List.of()));
                player.sendMessage("§aCreated quest object §f" + id + "§a.");
            }
            case "delete" -> player.sendMessage(objects.delete(id) ? "§aObject deleted." : "§cUnknown object.");
            case "move" -> {
                if (object == null) player.sendMessage("§cUnknown object.");
                else {
                    objects.put(object.withLocation(player.getLocation()));
                    player.sendMessage("§aMoved object §f" + id + "§a.");
                }
            }
            case "tp" -> {
                if (object == null || object.location() == null) player.sendMessage("§cObject location is unavailable.");
                else player.teleport(object.location());
            }
            case "show" -> objects.show(player, id);
            case "hide" -> objects.hide(player, id);
            case "respawn" -> {
                objects.respawn(id);
                player.sendMessage("§aRespawned object §f" + id + "§a.");
            }
            case "setmaterial" -> {
                if (object == null || args.length < 3) {
                    player.sendMessage("§cUsage: /questobject setmaterial <objectId> <material>");
                    return true;
                }
                Material material = Material.matchMaterial(args[2]);
                if (material == null || material.isAir()) {
                    player.sendMessage("§cUnknown material: " + args[2]);
                    return true;
                }
                objects.update(id, current -> current.withDisplay(new QuestObject.Display(
                        current.display().itemTemplateId(), material.name(), null,
                        current.display().scale(), current.display().glowing())));
                player.sendMessage("§aDisplay material updated.");
            }
            case "settemplate" -> {
                if (object == null || args.length < 3) {
                    player.sendMessage("§cUsage: /questobject settemplate <objectId> <templateId>");
                    return true;
                }
                if (!objects.hasTemplate(args[2])) {
                    player.sendMessage("§cUnknown item template: " + args[2]);
                    return true;
                }
                objects.update(id, current -> current.withDisplay(new QuestObject.Display(
                        args[2], current.display().material(), current.display().exactItem(),
                        current.display().scale(), current.display().glowing())));
                player.sendMessage("§aDisplay template updated.");
            }
            case "cleartemplate" -> {
                if (object == null) return true;
                objects.update(id, current -> current.withDisplay(new QuestObject.Display(
                        null, current.display().material(), current.display().exactItem(),
                        current.display().scale(), current.display().glowing())));
                player.sendMessage("§aDisplay template cleared.");
            }
            case "scale" -> updateFloat(player, object, args, "scale", value ->
                    objects.update(id, current -> current.withDisplay(new QuestObject.Display(
                            current.display().itemTemplateId(), current.display().material(),
                            current.display().exactItem(), Math.max(0.1f, value), current.display().glowing()))));
            case "yaw" -> updateFloat(player, object, args, "yaw", value ->
                    objects.update(id, current -> current.withRotation(value, current.pitch())));
            case "pitch" -> updateFloat(player, object, args, "pitch", value ->
                    objects.update(id, current -> current.withRotation(current.yaw(), value)));
            case "height" -> updateFloat(player, object, args, "height", value ->
                    objects.update(id, current -> current.withCoordinates(current.x(), current.y() + value, current.z())));
            default -> player.sendMessage("§cUnknown subcommand.");
        }
        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (!sender.hasPermission(Permissions.ADMIN)) return List.of();
        if (args.length == 1) {
            return filter(List.of("list", "create", "delete", "move", "tp", "show", "hide", "respawn",
                    "reload", "setmaterial", "settemplate", "cleartemplate", "scale", "yaw", "pitch", "height"), args[0]);
        }
        if (args.length == 2 && !args[0].equalsIgnoreCase("create")) {
            return filter(objects.ids().stream().toList(), args[1]);
        }
        if (args.length == 3 && args[0].equalsIgnoreCase("create")) {
            return filter(List.of("ITEM_DISPLAY"), args[2]);
        }
        if (args.length == 3 && args[0].equalsIgnoreCase("setmaterial")) {
            return filter(java.util.Arrays.stream(Material.values()).filter(Material::isItem)
                    .map(Enum::name).toList(), args[2]);
        }
        if (args.length == 3 && args[0].equalsIgnoreCase("settemplate")) {
            return filter(objects.templateIds().stream().toList(), args[2]);
        }
        return List.of();
    }

    private void updateFloat(Player player, QuestObject object, String[] args, String name,
                             java.util.function.Consumer<Float> update) {
        if (object == null || args.length < 3) {
            player.sendMessage("§cUsage: /questobject " + name + " <objectId> <value>");
            return;
        }
        try {
            update.accept(Float.parseFloat(args[2]));
            player.sendMessage("§aObject " + name + " updated.");
        } catch (NumberFormatException ex) {
            player.sendMessage("§cInvalid number: " + args[2]);
        }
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
