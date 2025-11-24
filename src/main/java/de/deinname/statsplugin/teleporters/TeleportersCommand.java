package de.deinname.statsplugin.teleporters;

import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

public final class TeleportersCommand implements CommandExecutor {

    private final TeleporterGui gui;

    public TeleportersCommand(TeleporterGui gui) {
        this.gui = gui;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player p)) return true;
        gui.open(p);
        return true;
    }
}
