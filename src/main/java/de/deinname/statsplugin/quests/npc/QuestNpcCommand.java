package de.deinname.statsplugin.quests.npc;

import de.deinname.statsplugin.commands.Permissions;
import org.bukkit.entity.Entity;
import org.bukkit.entity.EntityType;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import java.util.Arrays;

public final class QuestNpcCommand implements CommandExecutor {

    private final QuestNpcManager npc;
    private final QuestNpcAdminGui gui;

    public QuestNpcCommand(QuestNpcManager npc, QuestNpcAdminGui gui) {
        this.npc = npc;
        this.gui = gui;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player player)) return true;
        if (!player.hasPermission(Permissions.ADMIN)) {
            player.sendMessage("§cNo permission.");
            return true;
        }
        if (args.length == 0) {
            gui.open(player);
            return true;
        }

        if (args[0].equalsIgnoreCase("reload")) {
            npc.reload();
            player.sendMessage("§aQuest NPCs reloaded.");
            return true;
        }
        if (args[0].equalsIgnoreCase("list")) {
            if (npc.all().isEmpty()) {
                player.sendMessage("§7No quest NPCs configured.");
            } else {
                player.sendMessage("§aQuest NPCs:");
                npc.all().forEach(definition -> player.sendMessage(" §7- §e" + definition.npcId()
                        + " §8(" + definition.worldName() + ")"));
            }
            return true;
        }
        if (args.length >= 2 && args[0].equalsIgnoreCase("teleport")) {
            Entity entity = npc.entity(args[1]);
            if (entity == null) {
                player.sendMessage("§cUnknown or unloaded npcId.");
            } else {
                player.teleport(entity.getLocation());
                player.sendMessage("§aTeleported to quest NPC §f" + args[1]);
            }
            return true;
        }
        if (args.length >= 2 && args[0].equalsIgnoreCase("delete")) {
            player.sendMessage(npc.delete(args[1]) ? "§aQuest NPC deleted." : "§cUnknown npcId.");
            return true;
        }
        if (args.length >= 2 && args[0].equalsIgnoreCase("respawn")) {
            player.sendMessage(npc.respawn(args[1]) != null ? "§aQuest NPC respawned." : "§cUnknown npcId.");
            return true;
        }
        if (args.length < 2 || !args[0].equalsIgnoreCase("create")) {
            player.sendMessage("§cUsage: /questnpc [create <npcId> [entityType] [display name...]|delete|respawn|reload]");
            return true;
        }

        String npcId = args[1];
        EntityType entityType = EntityType.VILLAGER;
        if (args.length >= 3) {
            try {
                entityType = EntityType.valueOf(args[2].toUpperCase());
            } catch (IllegalArgumentException ex) {
                player.sendMessage("§cUnknown entity type: §f" + args[2]);
                return true;
            }
        }
        String displayName = args.length >= 4
                ? String.join(" ", Arrays.copyOfRange(args, 3, args.length))
                : readable(npcId);
        Entity entity = npc.create(npcId, entityType, displayName, player.getLocation());
        if (entity == null) {
            player.sendMessage("§cCould not create quest NPC.");
            return true;
        }

        player.sendMessage("§aQuest NPC created with id: §f" + npcId);
        return true;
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
