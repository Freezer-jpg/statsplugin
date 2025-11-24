package de.deinname.statsplugin.quests;

import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.Locale;

public final class QuestCommand implements CommandExecutor {

    private final QuestManager quests;
    private final JavaPlugin plugin;

    public QuestCommand(JavaPlugin plugin, QuestManager quests) {
        this.plugin = plugin;
        this.quests = quests;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player player)) return true;
        if (args.length < 1) {
            player.sendMessage("§cUsage: /quest <accept|decline|skip> <id>");
            return true;
        }

        String sub = args[0].toLowerCase(Locale.ROOT);
        if (sub.equals("skip")) {
            player.sendMessage("§7Dialogue skipped.");
            return true;
        }
        if (args.length < 2) {
            player.sendMessage("§cUsage: /quest " + sub + " <id>");
            return true;
        }

        String questId = args[1];
        if (sub.equals("track")) {
            if (!quests.track(player.getUniqueId(), questId)) {
                player.sendMessage("§cCould not track that quest. It must be active and you can track at most 3 quests.");
            } else {
                player.sendMessage("§aTracking quest: §f" + questId);
            }
            return true;
        }
        if (sub.equals("untrack")) {
            quests.untrack(player.getUniqueId(), questId);
            player.sendMessage("§aStopped tracking quest: §f" + questId);
            return true;
        }
        if (sub.equals("accept")) {
            QuestDefinition definition = quests.def(questId);
            if (definition == null) {
                player.sendMessage("§cUnknown quest id: §f" + questId);
                return true;
            }
            QuestAvailability availability = quests.accept(player, questId);
            if (!availability.available()) {
                player.sendMessage("§c" + availability.message());
                return true;
            }

            player.sendMessage("§aQuest accepted: §f" + definition.title());
            if (definition.autoTrackOnAccept() && !quests.isTracked(player.getUniqueId(), questId)) {
                player.sendMessage("§eQuest accepted, but your 3 tracking slots are full.");
            }
            debug("quest accepted quest=" + questId + " player=" + player.getName()
                    + " autoTracked=" + quests.isTracked(player.getUniqueId(), questId));
            return true;
        }

        if (sub.equals("decline")) {
            player.sendMessage("§7Quest declined.");
        }
        return true;
    }

    private void debug(String message) {
        if (plugin.getConfig().getBoolean("debug.quests", false)) {
            plugin.getLogger().info("[Quests] " + message);
        }
    }
}
