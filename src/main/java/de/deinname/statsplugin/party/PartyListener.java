// de/deinname/statsplugin/party/PartyListener.java
package de.deinname.statsplugin.party;

import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.HashSet;
import java.util.Optional;
import java.util.UUID;

public class PartyListener implements Listener {

    private static final String PREFIX = "§9[Party]§r ";

    private final JavaPlugin plugin;
    private final PartyManager partyManager;

    public PartyListener(JavaPlugin plugin, PartyManager partyManager) {
        this.plugin = plugin;
        this.partyManager = partyManager;
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        Player p = e.getPlayer();
        Party party = partyManager.getParty(p);
        if (party == null) return;

        UUID pid = p.getUniqueId();
        boolean isLeader = party.isLeader(pid);
        if (!isLeader) {
            partyManager.broadcast(party,
                    PREFIX + "§e" + p.getName() + " §7has left the server.");
        } else {

            partyManager.broadcast(party,
                    PREFIX + "§e" + p.getName() + " §7has left the server, if they don't return in §c2 minutes§7, a new leader will be chosen.");
        }
        // ===== 5-Minuten-Offline-Kick für JEDEN (Leader + Members) =====
        Party capturedPartyForKick = party;
        UUID quittingId = pid;

        plugin.getServer().getScheduler().runTaskLater(plugin, () -> {
            // Falls Spieler wieder online → nichts tun
            Player still = Bukkit.getPlayer(quittingId);
            if (still != null && still.isOnline()) {
                return;
            }

            // Spieler immer noch offline → aus Party entfernen (regelt Leader-Switch / Disband)
            partyManager.removeOfflineMember(quittingId, capturedPartyForKick);

        }, 5 * 60 * 20L); // 5 Minuten in Ticks


        if (!isLeader) {
            return;
        }
        // Leader ist offline → nach 2 Minuten prüfen
        Party capturedParty = party;
        UUID leaderId = pid;

        plugin.getServer().getScheduler().runTaskLater(plugin, () -> {
            // 1) Wenn der Leader inzwischen wieder online ist -> nichts tun
            Player leaderOnline = Bukkit.getPlayer(leaderId);
            if (leaderOnline != null) {
                return;
            }

            // 2) Check: ist diese Party überhaupt noch "registriert"?
            boolean anyRegistered = false;
            for (UUID id : capturedParty.getMembers()) {
                Party pty = partyManager.getParty(id);
                if (pty == capturedParty) {
                    anyRegistered = true;
                    break;
                }
            }
            if (!anyRegistered) {
                // Niemand in partiesByMember zeigt mehr auf diese Party -> wurde unterwegs disbanded.
                return;
            }

            // 3) Sicherheitschecks wie vorher
            if (capturedParty.size() == 0) return;
            if (!capturedParty.contains(leaderId)) return;
            if (!capturedParty.isLeader(leaderId)) return;

            int size = capturedParty.size();
            if (size <= 1) {
                // disband
                for (UUID id : new HashSet<>(capturedParty.getMembers())) {
                    partyManager.removePlayerFromMap(id);
                    Player pl = Bukkit.getPlayer(id);
                    if (pl != null) {
                        pl.sendMessage("§9[Party] §cYour party has been disbanded (leader did not return).");
                    }
                }
                // optional, wenn du clearMembers in Party eingebaut hast:
                // capturedParty.clearMembers();
                return;
            }

            // neuen Leader bestimmen
            UUID newLeaderId = null;
            for (UUID id : capturedParty.getMembers()) {
                if (!id.equals(leaderId)) {
                    newLeaderId = id;
                    break;
                }
            }
            if (newLeaderId == null) return;

            capturedParty.setLeader(newLeaderId);

            Player newLeader = Bukkit.getPlayer(newLeaderId);
            OfflinePlayer op = Bukkit.getOfflinePlayer(newLeaderId);
            String newLeaderName = newLeader != null
                    ? newLeader.getName()
                    : (op.getName() != null ? op.getName() : "Unknown");

            partyManager.broadcast(capturedParty,
                    "§9[Party] §e" + newLeaderName + " §7is now the Party-Leader (previous leader disconnected).");
        }, 2 * 60 * 20L);
    }
}
