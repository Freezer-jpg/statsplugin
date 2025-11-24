package de.deinname.statsplugin.skills;

import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

public final class SkillCommand implements CommandExecutor, TabCompleter {
    private final SkillManager skills;

    public SkillCommand(SkillManager skills) { this.skills = skills; }

    @Override
    public boolean onCommand(@NotNull CommandSender sender, @NotNull Command command,
                             @NotNull String label, @NotNull String[] args) {
        if (args.length == 0 || args[0].equalsIgnoreCase("list")) {
            sender.sendMessage("§6Skills");
            for (Skill skill : skills.all()) {
                sender.sendMessage("§e" + skill.id() + " §7- §f" + skill.displayName()
                        + " §8| §7Trigger: §f" + skill.trigger()
                        + " §8| §b" + skill.manaCost() + " Mana"
                        + " §8| §a" + skill.cooldownSeconds() + "s"
                        + " §8| " + (skill.enabled() ? "§aEnabled" : "§cDisabled"));
            }
            return true;
        }
        if (args[0].equalsIgnoreCase("reload")) {
            skills.reload();
            sender.sendMessage("§aSkills reloaded.");
            return true;
        }
        if (args[0].equalsIgnoreCase("cast")) {
            if (!(sender instanceof Player player)) {
                sender.sendMessage("This command must be used in-game.");
                return true;
            }
            if (args.length < 2) {
                sender.sendMessage("§cUsage: /skill cast <skillId>");
                return true;
            }
            skills.cast(player, args[1], SkillTrigger.COMMAND);
            return true;
        }
        if (args[0].equalsIgnoreCase("info")) {
            if (args.length < 2) {
                sender.sendMessage("§cUsage: /skill info <skillId>");
                return true;
            }
            Skill skill = skills.get(args[1]);
            if (skill == null) {
                sender.sendMessage("§cUnknown skill.");
                return true;
            }
            sender.sendMessage("§6" + skill.displayName() + " §8(" + skill.id() + ")");
            Player player = sender instanceof Player value ? value : null;
            for (String line : skills.description(skill, player)) sender.sendMessage("§7" + line);
            return true;
        }
        sender.sendMessage("§cUsage: /skill <cast|list|info|reload>");
        return true;
    }

    @Override
    public @Nullable List<String> onTabComplete(@NotNull CommandSender sender, @NotNull Command command,
                                                 @NotNull String alias, @NotNull String[] args) {
        if (args.length == 1) return filter(List.of("cast", "list", "info", "reload"), args[0]);
        if (args.length == 2 && (args[0].equalsIgnoreCase("cast") || args[0].equalsIgnoreCase("info"))) {
            return filter(skills.all().stream().map(Skill::id).toList(), args[1]);
        }
        return List.of();
    }

    private List<String> filter(List<String> values, String prefix) {
        String lower = prefix.toLowerCase(Locale.ROOT);
        List<String> result = new ArrayList<>();
        for (String value : values) if (value.toLowerCase(Locale.ROOT).startsWith(lower)) result.add(value);
        return result;
    }
}
