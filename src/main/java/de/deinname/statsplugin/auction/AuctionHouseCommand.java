package de.deinname.statsplugin.auction;

import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

public final class AuctionHouseCommand implements CommandExecutor {

    private final AuctionHouseManager manager;

    public AuctionHouseCommand(AuctionHouseManager manager) {
        this.manager = manager;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player p)) {
            sender.sendMessage("Players only.");
            return true;
        }

        if (args.length == 0) {
            manager.openMain(p);
            return true;
        }

        switch (args[0].toLowerCase()) {
            case "sell" -> manager.openSell(p);
            case "mail", "mailbox" -> manager.openMailbox(p);
            case "my" -> manager.gui().openMy(p, 0);
            default -> manager.openMain(p);
        }
        return true;
    }
}
