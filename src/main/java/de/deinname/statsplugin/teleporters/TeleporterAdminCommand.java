package de.deinname.statsplugin.teleporters;

import de.deinname.statsplugin.commands.Permissions;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.OfflinePlayer;
import org.bukkit.block.Block;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

public final class TeleporterAdminCommand implements CommandExecutor, TabCompleter {
    private final TeleporterManager teleporters;
    private final TeleporterProgressStorage progress;
    private final TeleporterAccessService access;
    private final TeleporterAdminGui gui;

    public TeleporterAdminCommand(TeleporterManager teleporters,
                                  TeleporterProgressStorage progress,
                                  TeleporterAccessService access,
                                  TeleporterAdminGui gui) {
        this.teleporters = teleporters;
        this.progress = progress;
        this.access = access;
        this.gui = gui;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!sender.hasPermission(Permissions.ADMIN)) {
            sender.sendMessage("§cNo permission.");
            return true;
        }
        if (args.length == 0) {
            if (sender instanceof Player player) gui.openList(player);
            else help(sender);
            return true;
        }

        String sub = args[0].toLowerCase(Locale.ROOT);
        if (List.of("unlock", "lock", "remove", "reset", "resetall", "listunlocked").contains(sub)) {
            return handlePlayerProgress(sender, sub, args, label);
        }
        if (!(sender instanceof Player player)) {
            sender.sendMessage("Only players can edit physical teleporters.");
            return true;
        }

        switch (sub) {
            case "create" -> create(player, args, label);
            case "delete" -> delete(player, args, label);
            case "list" -> gui.openList(player);
            case "reload" -> {
                teleporters.reload();
                player.sendMessage("§aReloaded teleporters.yml");
                gui.openList(player);
            }
            default -> help(sender);
        }
        return true;
    }

    private boolean handlePlayerProgress(CommandSender sender, String sub, String[] args, String label) {
        if (args.length < 2) {
            sender.sendMessage("§cUsage: /" + label + " " + sub + " <player> [teleporterId]");
            return true;
        }
        OfflinePlayer target = Bukkit.getOfflinePlayer(args[1]);
        if (!target.hasPlayedBefore() && !target.isOnline()) {
            sender.sendMessage("§cUnknown player: " + args[1]);
            return true;
        }
        if (sub.equals("listunlocked")) {
            sender.sendMessage("§eUnlocked for " + target.getName() + ": §f"
                    + String.join(", ", progress.unlockedIds(target.getUniqueId())));
            return true;
        }
        if (sub.equals("resetall")) {
            progress.resetAll(target.getUniqueId());
            debug("resetall player=" + target.getName());
            sender.sendMessage("§aRemoved all teleporter unlocks from §f" + target.getName());
            return true;
        }
        if (args.length < 3 || teleporters.getById(args[2]).isEmpty()) {
            sender.sendMessage("§cUnknown or missing teleporter id.");
            return true;
        }
        String id = args[2];
        if (sub.equals("unlock")) {
            TeleporterPoint point = teleporters.getById(id).orElseThrow();
            if (!point.allowAdminUnlock()) {
                sender.sendMessage("§cAdmin unlock is disabled for this teleporter.");
                return true;
            }
            if (!(target instanceof Player online)) {
                progress.unlock(target.getUniqueId(), id);
            } else {
                TeleporterAccessService.Result result =
                        access.unlock(online, id, TeleporterAccessService.Method.ADMIN);
                if (!result.success()) {
                    sender.sendMessage("§c" + result.message());
                    return true;
                }
            }
            sender.sendMessage("§aUnlocked §e" + id + " §afor §f" + target.getName());
        } else {
            progress.lock(target.getUniqueId(), id);
            debug("lock player=" + target.getName() + " teleporter=" + id);
            sender.sendMessage("§aLocked §e" + id + " §afor §f" + target.getName());
        }
        return true;
    }

    private void create(Player player, String[] args, String label) {
        if (args.length < 3) {
            player.sendMessage("§cUsage: /" + label + " create <id> <name...>");
            return;
        }
        String id = args[1].toLowerCase(Locale.ROOT);
        String name = String.join(" ", java.util.Arrays.copyOfRange(args, 2, args.length));
        Block block = player.getLocation().clone().subtract(0, 1, 0).getBlock();
        if (block.getType().isAir()) block = player.getTargetBlockExact(6);
        if (block == null || block.getType().isAir()) {
            player.sendMessage("§cStand on or look at a block.");
            return;
        }
        var location = block.getLocation();
        teleporters.upsert(new TeleporterPoint(id, name, location.getWorld().getName(),
                location.getBlockX(), location.getBlockY(), location.getBlockZ(),
                player.getYaw(), player.getPitch(), block.getType()));
        player.sendMessage("§aCreated teleporter §e" + id);
    }

    private void delete(Player player, String[] args, String label) {
        if (args.length < 2) {
            player.sendMessage("§cUsage: /" + label + " delete <teleporterId>");
            return;
        }
        player.sendMessage(teleporters.delete(args[1])
                ? "§aDeleted teleporter §e" + args[1]
                : "§cUnknown teleporter.");
    }

    private void help(CommandSender sender) {
        sender.sendMessage("§e/teleporteradmin §7- open editor");
        sender.sendMessage("§e/teleporteradmin create|delete|list|reload");
        sender.sendMessage("§e/teleporteradmin unlock|lock|remove|reset <player> <teleporterId>");
        sender.sendMessage("§e/teleporteradmin resetall|listunlocked <player>");
    }

    private void debug(String message) {
        if (gui.plugin().getConfig().getBoolean("debug.teleporters", false)) {
            gui.plugin().getLogger().info("[Teleporters] admin " + message);
        }
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (!sender.hasPermission(Permissions.ADMIN)) return List.of();
        if (args.length == 1) {
            return filter(List.of("create", "delete", "list", "reload", "unlock", "lock",
                    "remove", "reset", "resetall", "listunlocked"), args[0]);
        }
        String sub = args[0].toLowerCase(Locale.ROOT);
        if (args.length == 2 && List.of("unlock", "lock", "remove", "reset",
                "resetall", "listunlocked").contains(sub)) {
            return filter(Bukkit.getOnlinePlayers().stream().map(Player::getName).toList(), args[1]);
        }
        if (args.length == 2 && sub.equals("delete")) return filter(teleporters.ids(), args[1]);
        if (args.length == 3 && List.of("unlock", "lock", "remove", "reset").contains(sub)) {
            return filter(teleporters.ids(), args[2]);
        }
        return List.of();
    }

    private List<String> filter(Iterable<String> values, String prefix) {
        List<String> result = new ArrayList<>();
        for (String value : values) {
            if (value.toLowerCase(Locale.ROOT).startsWith(prefix.toLowerCase(Locale.ROOT))) result.add(value);
        }
        return result;
    }
}
