package de.deinname.statsplugin.commands;

import de.deinname.statsplugin.menu.StatsMenuGui;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

public final class MenuCommand implements CommandExecutor {

    private final StatsMenuGui gui;

    public MenuCommand(StatsMenuGui gui) {
        this.gui = gui;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player p)) return true;
        gui.open(p);
        return true;
    }
}
