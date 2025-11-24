package de.deinname.statsplugin.dungeons;

import de.deinname.statsplugin.party.Party;
import de.deinname.statsplugin.party.PartyManager;
import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

import java.util.UUID;

public class DungeonStartCommand implements CommandExecutor {

    private final DungeonManager dungeonManager;
    private final PartyManager partyManager;

    public DungeonStartCommand(DungeonManager dungeonManager, PartyManager partyManager) {
        this.dungeonManager = dungeonManager;
        this.partyManager = partyManager;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command cmd, String label, String[] args) {
        if (dungeonManager == null || !dungeonManager.isAvailable()) {
            sender.sendMessage("Dungeon system is currently unavailable.");
            return true;
        }
        if (!(sender instanceof Player p)) {
            sender.sendMessage("§cNur Ingame nutzbar.");
            return true;
        }

        // === 1) Versuch Party zu bekommen (kann auch null sein) ===
        Party party = partyManager.getParty(p);

        // === SOLO-DUNGEON ===
        if (party == null) {

            int id = dungeonManager.createInstance();
            dungeonManager.joinInstance(p, id);  // <--- korrekt!

            p.sendMessage("§aEntering solo dungeon instance #" + id + "!");
            return true;
        }

        // === PARTY-DUNGEON ===

        // 2) Check: ist er der Leader?
        UUID leaderId = party.getLeader();
        if (!leaderId.equals(p.getUniqueId())) {
            p.sendMessage("§cOnly the Party-Leader can start a dungeon.");
            return true;
        }

        // 3) Instanz erstellen
        int id = dungeonManager.createInstance();

        // 4) Alle Party-Mitglieder in dieselbe Instanz schicken
        for (UUID memberId : party.getMembers()) {

            Player member = Bukkit.getPlayer(memberId);
            if (member == null || !member.isOnline()) continue;

            dungeonManager.joinInstance(member, id); // <--- der wichtige Fix
            member.sendMessage("§aYour party is entering a dungeon (Instance #" + id + ")!");
        }

        return true;
    }
}
