package de.deinname.statsplugin.crafting;

import de.deinname.statsplugin.commands.Permissions;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.List;
import java.util.Locale;

public final class RecipeEditorCommand implements CommandExecutor, TabCompleter {
    private final JavaPlugin plugin;
    private final TemplateRecipeManager recipes;

    public RecipeEditorCommand(JavaPlugin plugin, TemplateRecipeManager recipes) {
        this.plugin = plugin;
        this.recipes = recipes;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player player)) {
            sender.sendMessage("§cPlayers only.");
            return true;
        }
        if (!player.hasPermission(Permissions.ADMIN)) {
            player.sendMessage("§cYou do not have permission.");
            return true;
        }
        if (args.length != 1) {
            player.sendMessage("§cUsage: /" + label + " <templateId>");
            return true;
        }
        new RecipeEditorGui(plugin, recipes, args[0]).open(player);
        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (!sender.hasPermission(Permissions.ADMIN) || args.length != 1) return List.of();
        ConfigurationSection section = plugin.getConfig().getConfigurationSection("saved-items");
        if (section == null) return List.of();
        String prefix = args[0].toLowerCase(Locale.ROOT);
        return section.getKeys(false).stream()
                .filter(id -> id.toLowerCase(Locale.ROOT).startsWith(prefix))
                .sorted()
                .toList();
    }
}
