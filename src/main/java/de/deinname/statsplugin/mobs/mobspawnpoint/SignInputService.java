package de.deinname.statsplugin.mobs.mobspawnpoint;

import com.comphenix.protocol.ProtocolLibrary;
import com.comphenix.protocol.ProtocolManager;
import com.comphenix.protocol.PacketType;
import com.comphenix.protocol.events.*;
import com.comphenix.protocol.wrappers.BlockPosition;
import com.comphenix.protocol.wrappers.WrappedBlockData;
import com.comphenix.protocol.wrappers.WrappedChatComponent;
import org.bukkit.*;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.*;
import java.util.function.Consumer;

public class SignInputService {

    private final JavaPlugin plugin;
    private final ProtocolManager protocol;

    private static class Session {
        final BlockPosition pos;
        final Consumer<String> callback;
        Session(BlockPosition pos, Consumer<String> callback) {
            this.pos = pos;
            this.callback = callback;
        }
    }

    private final Map<UUID, Session> sessions = new HashMap<>();

    public SignInputService(JavaPlugin plugin) {
        this.plugin = plugin;
        this.protocol = ProtocolLibrary.getProtocolManager();

        protocol.addPacketListener(new PacketAdapter(plugin, ListenerPriority.HIGHEST, PacketType.Play.Client.UPDATE_SIGN) {
            @Override
            public void onPacketReceiving(PacketEvent event) {
                Player p = event.getPlayer();
                Session s = sessions.get(p.getUniqueId());
                if (s == null) return;

                BlockPosition got = event.getPacket().getBlockPositionModifier().read(0);
                if (!got.equals(s.pos)) return;

                event.setCancelled(true);
                sessions.remove(p.getUniqueId());

                String input = readFirstLine(event.getPacket()).trim();

                // block client-side sofort zurücksetzen
                revertClientBlock(p, s.pos);

                Bukkit.getScheduler().runTask(plugin, () -> s.callback.accept(input));
            }
        });
    }

    /**
     * Öffnet ein client-only Sign zum Tippen.
     * Wir nehmen line 0 als Input. (Prompt/Hinweis machen wir optional später hübsch.)
     */
    public void ask(Player p, String prompt, Consumer<String> onAnswer) {
        Location base = p.getLocation();
        World w = base.getWorld();
        if (w == null) return;

        BlockPosition pos = new BlockPosition(base.getBlockX(), base.getBlockY() + 2, base.getBlockZ());
        sessions.put(p.getUniqueId(), new Session(pos, onAnswer));

        try {
            // Fake Sign Block (nur Client)
            PacketContainer blockChange = protocol.createPacket(PacketType.Play.Server.BLOCK_CHANGE);
            blockChange.getBlockPositionModifier().write(0, pos);
            blockChange.getBlockData().write(0, WrappedBlockData.createData(Material.OAK_SIGN.createBlockData()));
            protocol.sendServerPacket(p, blockChange);

            // Sign Editor öffnen (1.21 kann boolean/front haben -> nur setzen wenn Feld existiert)
            PacketContainer open = protocol.createPacket(PacketType.Play.Server.OPEN_SIGN_EDITOR);
            open.getBlockPositionModifier().write(0, pos);

            // manche Versionen haben zusätzlich einen boolean (front side)
            if (open.getBooleans().size() > 0) {
                open.getBooleans().write(0, true);
            }
            protocol.sendServerPacket(p, open);

            // optional: du kannst dem Spieler zusätzlich kurz eine Actionbar/Message mit Prompt schicken
            // p.sendMessage("§7✎ §e" + prompt);

        } catch (Exception ex) {
            sessions.remove(p.getUniqueId());
            p.sendMessage("§cSignInput error: " + ex.getMessage());
        }
    }

    /**
     * Liest Zeile 0 aus UPDATE_SIGN robust über mehrere ProtocolLib Layouts.
     */
    private String readFirstLine(PacketContainer packet) {
        // 1) Ältere Versionen: String[]
        try {
            if (packet.getStringArrays().size() > 0) {
                String[] arr = packet.getStringArrays().read(0);
                if (arr != null && arr.length > 0 && arr[0] != null) return arr[0];
            }
        } catch (Throwable ignored) {}

        // 2) Viele neuere: ChatComponent Arrays
        try {
            if (packet.getChatComponentArrays().size() > 0) {
                WrappedChatComponent[] arr = packet.getChatComponentArrays().read(0);
                if (arr != null && arr.length > 0 && arr[0] != null) return stripLegacy(arr[0].getJson());
            }
        } catch (Throwable ignored) {}

        // 3) Manche ProtocolLib Builds: List<WrappedChatComponent> / ChatComponents
        try {
            if (packet.getChatComponents().size() >= 4) {
                WrappedChatComponent c0 = packet.getChatComponents().read(0);
                if (c0 != null) return stripLegacy(c0.getJson());
            } else if (packet.getChatComponents().size() > 0) {
                WrappedChatComponent c0 = packet.getChatComponents().read(0);
                if (c0 != null) return stripLegacy(c0.getJson());
            }
        } catch (Throwable ignored) {}

        // 4) Last resort: raw strings (wenn vorhanden)
        try {
            if (packet.getStrings().size() > 0) {
                String s = packet.getStrings().read(0);
                if (s != null) return s;
            }
        } catch (Throwable ignored) {}

        return "";
    }

    /**
     * Json von WrappedChatComponent ist z.B. {"text":"abc"} – wir wollen daraus "abc".
     * Minimaler "strip" ohne JSON Parser: holt den text grob raus.
     */
    private String stripLegacy(String json) {
        if (json == null) return "";
        // sehr simple extraction für {"text":"..."} Fälle
        int idx = json.indexOf("\"text\"");
        if (idx >= 0) {
            int colon = json.indexOf(':', idx);
            int q1 = json.indexOf('"', colon + 1);
            int q2 = json.indexOf('"', q1 + 1);
            if (q1 >= 0 && q2 > q1) return json.substring(q1 + 1, q2);
        }
        return json;
    }

    private void revertClientBlock(Player p, BlockPosition pos) {
        try {
            World w = p.getWorld();
            Block real = w.getBlockAt(pos.getX(), pos.getY(), pos.getZ());
            WrappedBlockData realData = WrappedBlockData.createData(real.getBlockData());

            PacketContainer blockChange = protocol.createPacket(PacketType.Play.Server.BLOCK_CHANGE);
            blockChange.getBlockPositionModifier().write(0, pos);
            blockChange.getBlockData().write(0, realData);

            protocol.sendServerPacket(p, blockChange);
        } catch (Exception ignored) {}
    }
}
