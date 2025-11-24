package de.deinname.statsplugin.quests.admin;

import de.deinname.statsplugin.commands.Permissions;
import de.deinname.statsplugin.quests.QuestAvailability;
import de.deinname.statsplugin.quests.QuestManager;
import de.deinname.statsplugin.quests.QuestStorage;
import de.deinname.statsplugin.quests.visual.QuestVisualService;
import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

import java.util.UUID;

public final class QuestAdminCommand implements CommandExecutor {
    private final QuestManager quests;
    private final QuestStorage storage;
    private final QuestVisualService visuals;

    public QuestAdminCommand(QuestManager quests, QuestStorage storage, QuestVisualService visuals) {
        this.quests = quests;
        this.storage = storage;
        this.visuals = visuals;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!sender.hasPermission(Permissions.ADMIN)) {
            sender.sendMessage("§cNo permission.");
            return true;
        }

        if (args.length >= 1 && (args[0].equalsIgnoreCase("reload")
                || args[0].equalsIgnoreCase("validate"))) {
            storage.reloadDefinitions(quests);
            visuals.reload();
            sender.sendMessage(args[0].equalsIgnoreCase("validate")
                    ? "§aQuest validation finished. Check the console for warnings."
                    : "§aQuest definitions reloaded from quests.yml.");
            return true;
        }

        if (args.length < 2) {
            sender.sendMessage("§cUsage: /questadmin <reload|validate|reset|give> <player> [questId|all]");
            return true;
        }

        Player target = Bukkit.getPlayerExact(args[1]);
        if (target == null) {
            sender.sendMessage("§cPlayer not online.");
            return true;
        }

        UUID uuid = target.getUniqueId();
        if (args[0].equalsIgnoreCase("give")) {
            if (args.length < 3) {
                sender.sendMessage("§cUsage: /questadmin give <player> <questId>");
                return true;
            }
            String questId = args[2];
            if (quests.def(questId) == null) {
                sender.sendMessage("§cUnknown quest id: §f" + questId);
                return true;
            }
            QuestAvailability availability = quests.accept(target, questId);
            if (!availability.available()) {
                sender.sendMessage("§cCould not give quest: " + availability.message());
                return true;
            }
            storage.save(quests);
            sender.sendMessage("§aGave quest §f" + questId + " §ato §f" + target.getName());
            target.sendMessage("§aQuest accepted: §f" + quests.def(questId).title());
            return true;
        }

        if (!args[0].equalsIgnoreCase("reset")) {
            sender.sendMessage("§cUsage: /questadmin <reload|validate|reset|give> <player> [questId|all]");
            return true;
        }

        if (args.length == 2 || args[2].equalsIgnoreCase("all")) {
            quests.resetAll(uuid);
            storage.save(quests);
            sender.sendMessage("§aReset all quests for §f" + target.getName());
            target.sendMessage("§cYour quests were reset by an admin.");
            return true;
        }

        String questId = args[2];
        quests.resetQuest(uuid, questId);
        storage.save(quests);
        sender.sendMessage("§aReset quest §f" + questId + " §afor §f" + target.getName());
        target.sendMessage("§cYour quest '" + questId + "' was reset by an admin.");
        return true;
    }
}
