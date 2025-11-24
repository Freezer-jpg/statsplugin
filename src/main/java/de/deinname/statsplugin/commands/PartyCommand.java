// de/deinname/statsplugin/commands/PartyCommand.java
package de.deinname.statsplugin.commands;

import de.deinname.statsplugin.party.Party;
import de.deinname.statsplugin.party.PartyManager;
import org.bukkit.Bukkit;
import org.bukkit.command.*;
import org.bukkit.entity.Player;

import java.util.*;

public class PartyCommand implements CommandExecutor, TabCompleter {

    private final PartyManager partyManager;

    public PartyCommand(PartyManager partyManager) {
        this.partyManager = partyManager;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command cmd, String label, String[] args) {
        if (!(sender instanceof Player p)) {
            sender.sendMessage("§cNur ingame nutzbar.");
            return true;
        }

        if (args.length == 0) {
            sendHelp(p, label);
            return true;
        }

        String sub = args[0].toLowerCase(Locale.ROOT);

        switch (sub) {
            case "invite" -> handleInvite(p, args);
            case "join"   -> handleJoin(p, args);
            case "leave"  -> partyManager.leave(p);
            case "disband"-> partyManager.disband(p);
            case "list", "info" -> partyManager.showInfo(p);
            case "kick"  -> handleKick(p, args);
            case "promote" -> handlePromote(p, args);
            case "chat" -> handleChat(p, args);
            default -> sendHelp(p, label);
        }

        return true;
    }

    private void sendHelp(Player p, String label) {
        p.sendMessage("§9[Party] §a--- Party Commands ---");
        p.sendMessage("§e/" + label + " invite <player> §7- invite a player");
        p.sendMessage("§e/" + label + " join <leader> §7- join a party");
        p.sendMessage("§e/" + label + " leave §7- leave your party");
        p.sendMessage("§e/" + label + " disband §7- disband your party");
        p.sendMessage("§e/" + label + " list §7- list members");
        p.sendMessage("§e/" + label + " kick <player> §7- kick a member");
        p.sendMessage("§e/" + label + " promote <player> §7- make someone leader");
        p.sendMessage("§e/" + label + " chat <message> §7- party chat");
        p.sendMessage("§7(du kannst auch §a/p§7 statt §a/party§7 benutzen)");
    }

    // ==== /party invite <player> ====

    private void handleInvite(Player sender, String[] args) {
        if (args.length < 2) {
            sender.sendMessage("§9[Party] §cUsage: /party invite <player>");
            return;
        }

        Player target = Bukkit.getPlayerExact(args[1]);
        if (target == null || !target.isOnline()) {
            sender.sendMessage("§9[Party] §cPlayer not found or offline.");
            return;
        }

        if (target.getUniqueId().equals(sender.getUniqueId())) {
            sender.sendMessage("§9[Party] §cYou cannot invite yourself.");
            return;
        }

        partyManager.invite(sender, target);
    }

    // ==== /party join <leader> ====

    private void handleJoin(Player sender, String[] args) {
        if (args.length < 2) {
            sender.sendMessage("§9[Party] §cUsage: /party join <leader>");
            return;
        }

        String leaderName = args[1];
        partyManager.join(sender, leaderName);
    }

    // ==== /party kick <player> ====

    private void handleKick(Player sender, String[] args) {
        if (args.length < 2) {
            sender.sendMessage("§9[Party] §cUsage: /party kick <player>");
            return;
        }

        Party party = partyManager.getParty(sender);
        if (party == null) {
            sender.sendMessage("§9[Party] §cYou're not in a party.");
            return;
        }

        UUID senderId = sender.getUniqueId();
        if (!party.isLeader(senderId)) {
            sender.sendMessage("§9[Party] §cOnly the leader can kick.");
            return;
        }

        Player target = Bukkit.getPlayerExact(args[1]);
        if (target == null) {
            sender.sendMessage("§9[Party] §cPlayer not found.");
            return;
        }

        if (!party.contains(target.getUniqueId())) {
            sender.sendMessage("§9[Party] §cThat player is not in your party.");
            return;
        }

        if (target.getUniqueId().equals(senderId)) {
            sender.sendMessage("§9[Party] §cYou can't kick yourself. Use /party leave.");
            return;
        }

        party.removeMember(target.getUniqueId());
        partyManager.removePlayerFromMap(target.getUniqueId());

        target.sendMessage("§9[Party] §cYou were kicked from the party by §e" + sender.getName() + "§c.");
        partyManager.broadcast(party, "§9[Party] §e" + target.getName() + " §cwas kicked from the party.");

        partyManager.cleanupParty(party);
    }

    // ==== /party promote <player> ====

    private void handlePromote(Player sender, String[] args) {
        if (args.length < 2) {
            sender.sendMessage("§9[Party] §cUsage: /party promote <player>");
            return;
        }

        Party party = partyManager.getParty(sender);
        if (party == null) {
            sender.sendMessage("§9[Party] §cYou're not in a party.");
            return;
        }

        UUID senderId = sender.getUniqueId();
        if (!party.isLeader(senderId)) {
            sender.sendMessage("§9[Party] §cOnly the current leader can promote.");
            return;
        }

        Player target = Bukkit.getPlayerExact(args[1]);
        if (target == null) {
            sender.sendMessage("§9[Party] §cPlayer not found.");
            return;
        }

        if (!party.contains(target.getUniqueId())) {
            sender.sendMessage("§9[Party] §cThat player is not in your party.");
            return;
        }

        if (target.getUniqueId().equals(senderId)) {
            sender.sendMessage("§9[Party] §cYou are already the leader.");
            return;
        }

        party.setLeader(target.getUniqueId());
        partyManager.broadcast(party, "§9[Party] §e" + target.getName() + " §ais now the Party-Leader.");
    }

    // ==== /party chat <message> ====

    private void handleChat(Player sender, String[] args) {
        if (args.length < 2) {
            sender.sendMessage("§9[Party] §cUsage: /party chat <message>");
            return;
        }
        String msg = String.join(" ", Arrays.copyOfRange(args, 1, args.length));
        partyManager.sendPartyChat(sender, msg);
    }

    // ==== Tab-Complete ====

    @Override
    public List<String> onTabComplete(CommandSender sender, Command cmd, String alias, String[] args) {
        if (!(sender instanceof Player p)) return List.of();

        if (args.length == 1) {
            List<String> subs = List.of("invite", "join", "leave", "disband", "list", "kick", "promote", "chat");
            String pref = args[0].toLowerCase(Locale.ROOT);
            List<String> out = new ArrayList<>();
            for (String s : subs) {
                if (s.startsWith(pref)) out.add(s);
            }
            return out;
        }

        if (args.length == 2) {
            String sub = args[0].toLowerCase(Locale.ROOT);
            String pref = args[1].toLowerCase(Locale.ROOT);

            switch (sub) {
                case "invite", "join" -> {
                    List<String> out = new ArrayList<>();
                    for (Player pl : Bukkit.getOnlinePlayers()) {
                        if (pl.getName().toLowerCase(Locale.ROOT).startsWith(pref)) {
                            out.add(pl.getName());
                        }
                    }
                    return out;
                }
                case "kick", "promote" -> {
                    Party party = partyManager.getParty(p);
                    if (party == null) return List.of();

                    List<String> out = new ArrayList<>();
                    for (UUID id : party.getMembers()) {
                        Player pl = Bukkit.getPlayer(id);
                        if (pl == null) continue;
                        if (pl.getName().toLowerCase(Locale.ROOT).startsWith(pref)) {
                            out.add(pl.getName());
                        }
                    }
                    return out;
                }
            }
        }

        return List.of();
    }
}
