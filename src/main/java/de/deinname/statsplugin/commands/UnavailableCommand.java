package de.deinname.statsplugin.commands;

import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;

public final class UnavailableCommand implements CommandExecutor {
    private final String reason;

    public UnavailableCommand(String reason) {
        this.reason = reason;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        sender.sendMessage("§cThis command is currently unavailable: " + reason);
        return true;
    }
}
