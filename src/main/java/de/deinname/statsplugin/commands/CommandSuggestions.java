package de.deinname.statsplugin.commands;

import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;

import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.function.Function;

public final class CommandSuggestions implements TabCompleter {
    private final Function<String[], Collection<String>> provider;

    public CommandSuggestions(Function<String[], Collection<String>> provider) {
        this.provider = provider;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (!sender.hasPermission(Permissions.ADMIN)) return List.of();
        Collection<String> values;
        try {
            values = provider.apply(args);
        } catch (RuntimeException ignored) {
            return List.of();
        }
        if (values == null || values.isEmpty()) return List.of();
        String prefix = args.length == 0 ? "" : args[args.length - 1].toLowerCase(Locale.ROOT);
        return values.stream()
                .filter(value -> value != null && value.toLowerCase(Locale.ROOT).startsWith(prefix))
                .distinct()
                .sorted(String.CASE_INSENSITIVE_ORDER)
                .toList();
    }
}
