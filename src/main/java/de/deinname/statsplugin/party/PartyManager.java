// de/deinname/statsplugin/party/PartyManager.java
package de.deinname.statsplugin.party;

import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.*;

public class PartyManager {

    private static final String PREFIX = "§9[Party]§r ";

    private final JavaPlugin plugin;
    private final int MAX_SIZE = 5;

    // Spieler -> Party
    private final Map<UUID, Party> partiesByMember = new HashMap<>();

    // Einladungen: target -> Invite
    private final Map<UUID, PartyInvite> invites = new HashMap<>();

    private static class PartyInvite {
        final UUID leaderId;
        final long expiresAt;

        PartyInvite(UUID leaderId, long expiresAt) {
            this.leaderId = leaderId;
            this.expiresAt = expiresAt;
        }
    }

    public PartyManager(JavaPlugin plugin) {
        this.plugin = plugin;
    }

    // -------- Basics --------

    public Party getParty(Player p) {
        return partiesByMember.get(p.getUniqueId());
    }

    public Party getParty(UUID id) {
        return partiesByMember.get(id);
    }

    public boolean isInParty(Player p) {
        return getParty(p) != null;
    }

    public boolean isLeader(Player p) {
        Party party = getParty(p);
        return party != null && party.isLeader(p.getUniqueId());
    }

    // Wird z.B. beim Kicken gebraucht
    public void removePlayerFromMap(UUID id) {
        partiesByMember.remove(id);
    }

    // -------- Einladen / Joinen --------

    public void invite(Player leader, Player target) {
        UUID lid = leader.getUniqueId();
        UUID tid = target.getUniqueId();

        Party party = getParty(leader);
        if (party == null) {
            party = new Party(lid);
            partiesByMember.put(lid, party);
        }

        if (!party.isLeader(lid)) {
            leader.sendMessage(PREFIX + "§cOnly the Party-Leader can invite.");
            return;
        }

        if (party.size() >= MAX_SIZE) {
            leader.sendMessage(PREFIX + "§cYour party is full (§e" + MAX_SIZE + "§c).");
            return;
        }

        if (getParty(target) != null) {
            leader.sendMessage(PREFIX + "§c" + target.getName() + " is already in a party.");
            return;
        }

        long expiresAt = System.currentTimeMillis() + 2 * 60_000L; // 2 Minuten
        PartyInvite invite = new PartyInvite(lid, expiresAt);
        invites.put(tid, invite);

        leader.sendMessage(PREFIX + "§aInvite sent to §e" + target.getName() + "§a.");
        target.sendMessage(PREFIX + "§e" + leader.getName() + " §ainvited you to their party.");
        target.sendMessage("§7Use §a/party join " + leader.getName() + " §7to join.");

        // Expire-Task nach 2 Minuten
        final UUID finalLeaderId = lid;
        final UUID finalTargetId = tid;

        plugin.getServer().getScheduler().runTaskLater(plugin, () -> {
            PartyInvite current = invites.get(finalTargetId);
            if (current == null) return;                      // Invite inzwischen genutzt/gelöscht
            if (!current.leaderId.equals(finalLeaderId)) return; // Invite inzwischen von anderem Leader überschrieben?

            // -> Dieses Invite läuft jetzt ab
            invites.remove(finalTargetId);

            Player l = Bukkit.getPlayer(finalLeaderId);
            Player t = Bukkit.getPlayer(finalTargetId);
            OfflinePlayer lo = Bukkit.getOfflinePlayer(finalLeaderId);
            OfflinePlayer to = Bukkit.getOfflinePlayer(finalTargetId);

            String leaderName = (l != null) ? l.getName()
                    : (lo.getName() != null ? lo.getName() : "Unknown");
            String targetName = (t != null) ? t.getName()
                    : (to.getName() != null ? to.getName() : "Unknown");

            if (l != null) {
                l.sendMessage(PREFIX + "§7Your invite to §e" + targetName + " §7has expired.");
            }
            if (t != null) {
                t.sendMessage(PREFIX + "§7The party invite from §e" + leaderName + " §7has expired.");
            }
        }, 2 * 60 * 20L);

    }

    public void join(Player player, String leaderName) {
        UUID pid = player.getUniqueId();
        Player leader = Bukkit.getPlayerExact(leaderName);
        if (leader == null) {
            player.sendMessage(PREFIX + "§cLeader §e" + leaderName + " §cis not online.");
            return;
        }

        UUID lid = leader.getUniqueId();
        PartyInvite invite = invites.get(pid);
        if (invite == null || !invite.leaderId.equals(lid) || invite.expiresAt < System.currentTimeMillis()) {
            player.sendMessage(PREFIX + "§cYou don't have a valid invite from §e" + leader.getName() + "§c.");
            invites.remove(pid);
            return;
        }

        Party party = getParty(leader);
        if (party == null) {
            player.sendMessage(PREFIX + "§cThe party from §e" + leader.getName() + " §cdoesn't exist.");
            invites.remove(pid);
            return;
        }

        if (party.size() >= MAX_SIZE) {
            player.sendMessage(PREFIX + "§cThe party is full.");
            return;
        }

        party.addMember(pid);
        partiesByMember.put(pid, party);
        invites.remove(pid);

        broadcast(party, PREFIX + "§a" + player.getName() + " §7joined the party.");
    }

    // -------- Leave / Disband / Cleanup --------

    public void leave(Player p) {
        Party party = getParty(p);
        if (party == null) {
            p.sendMessage(PREFIX + "§cYou're not in a Party.");
            return;
        }

        UUID pid = p.getUniqueId();
        boolean wasLeader = party.isLeader(pid);

        party.removeMember(pid);
        partiesByMember.remove(pid);

        p.sendMessage(PREFIX + "§7You left the party.");

        if (party.size() == 0) {
            // komplett weg
            return;
        }

        if (wasLeader) {
            if (party.size() == 0) {
                return;
            }
            UUID newLeaderId = party.getMembers().iterator().next();
            party.setLeader(newLeaderId);
            Player newLeader = Bukkit.getPlayer(newLeaderId);
            String newLeaderName;
            if (newLeader != null) {
                newLeaderName = newLeader.getName();
            } else {
                OfflinePlayer op = Bukkit.getOfflinePlayer(newLeaderId);
                newLeaderName = op.getName() != null ? op.getName() : "Unknown";
            }
            broadcast(party, PREFIX + "§e" + newLeaderName + " §7is now Party-Leader.");
        }

        broadcast(party, PREFIX + "§e" + p.getName() + " §7has left the party.");

        cleanupParty(party);
    }

    public void disband(Player p) {
        Party party = getParty(p);
        if (party == null) {
            p.sendMessage(PREFIX + "§cYou're not in a party.");
            return;
        }
        if (!party.isLeader(p.getUniqueId())) {
            p.sendMessage(PREFIX + "§cOnly the leader can disband the party.");
            return;
        }

        for (UUID id : new HashSet<>(party.getMembers())) {
            partiesByMember.remove(id);
            Player pl = Bukkit.getPlayer(id);
            if (pl != null) {
                pl.sendMessage(PREFIX + "§cThe party has been disbanded by §e" + p.getName() + "§c.");
            }
        }
    }

    /** disbandet automatisch, wenn nur noch 1 oder 0 Leute in der Party sind */
    public void cleanupParty(Party party) {
        if (party.size() <= 1) {
            for (UUID id : new HashSet<>(party.getMembers())) {
                partiesByMember.remove(id);
                Player pl = Bukkit.getPlayer(id);
                if (pl != null) {
                    pl.sendMessage(PREFIX + "§cYour party has been disbanded.");
                }
            }
        }
    }


    // de/deinname/statsplugin/party/PartyManager.java

    public void removeOfflineMember(UUID memberId, Party expectedParty) {
        Party party = partiesByMember.get(memberId);
        if (party == null || party != expectedParty) {
            // Spieler ist entweder nicht mehr in einer Party
            // oder nicht mehr in dieser speziellen Party
            return;
        }

        boolean wasLeader = party.isLeader(memberId);

        // Name holen (auch wenn offline)
        String name = Optional.ofNullable(Bukkit.getOfflinePlayer(memberId).getName())
                .orElse("Unknown");

        // aus Party entfernen
        party.removeMember(memberId);
        partiesByMember.remove(memberId);

        if (party.size() == 0) {
            // Party ist leer, fertig
            return;
        }



        broadcast(party, "§9[Party] §e" + name + " §7was offline too long and has been removed.");


        // Optional: wenn du willst, dass eine 1-Mann-Party sich direkt auflöst:
        if (party.size() == 1) {
            UUID last = party.getMembers().iterator().next();
            partiesByMember.remove(last);
            Player lastPl = Bukkit.getPlayer(last);
            if (lastPl != null) {
                lastPl.sendMessage("§9[Party] §cYour party has been disbanded (only you remained).");
            }
        }
    }


    // -------- Info --------

    public void showInfo(Player p) {
        Party party = getParty(p);
        if (party == null) {
            p.sendMessage(PREFIX + "§7You're not in a party.");
            return;
        }

        p.sendMessage(PREFIX + "§a--- Your Party ---");
        for (UUID id : party.getMembers()) {
            Player online = Bukkit.getPlayer(id);
            OfflinePlayer op = Bukkit.getOfflinePlayer(id);
            String name = online != null
                    ? online.getName()
                    : (op.getName() != null ? op.getName() : "Unknown");

            boolean isLeader = party.isLeader(id);
            String mark = isLeader ? "§6[L] " : "§6[M] ";
            String status = (online != null) ? "§aonline" : "§coffline";

            p.sendMessage(mark + "§f" + name + " §7(" + status + ")");
        }
    }

    public void broadcast(Party party, String msg) {
        for (UUID id : party.getMembers()) {
            Player pl = Bukkit.getPlayer(id);
            if (pl != null) {
                pl.sendMessage(msg);
            }
        }
    }

    // -------- Party-Chat --------

    public void sendPartyChat(Player sender, String message) {
        Party party = getParty(sender);
        if (party == null) {
            sender.sendMessage(PREFIX + "§cYou're not in a party.");
            return;
        }

        String line = "§9[Party] §b" + sender.getName() + "§7: §f" + message;
        for (UUID id : party.getMembers()) {
            Player pl = Bukkit.getPlayer(id);
            if (pl != null) {
                pl.sendMessage(line);
            }
        }
    }
}
