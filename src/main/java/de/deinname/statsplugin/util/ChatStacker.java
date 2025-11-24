package de.deinname.statsplugin.util;

import com.comphenix.protocol.PacketType;
import com.comphenix.protocol.ProtocolLibrary;
import com.comphenix.protocol.ProtocolManager;
import com.comphenix.protocol.events.PacketAdapter;
import com.comphenix.protocol.events.PacketEvent;
import com.comphenix.protocol.wrappers.WrappedChatComponent;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Hypixel-like chat stacking.
 *
 * Vanilla Minecraft doesn't provide a clean "edit previous chat line" feature for system messages.
 * With ProtocolLib we can still avoid spam by cancelling identical messages and re-sending the
 * latest variant with an increasing (xN) suffix.
 */
public final class ChatStacker {

    private static final long DEFAULT_WINDOW_MS = 2500L;

    private final Map<UUID, Entry> last = new ConcurrentHashMap<>();

    /**
     * Registers a ProtocolLib listener to de-duplicate identical outgoing system chat packets.
     */
    public void hookProtocol(Plugin plugin) {
        if (Bukkit.getPluginManager().getPlugin("ProtocolLib") == null) {
            plugin.getLogger().warning("ProtocolLib not found. Chat stacking will fall back to normal chat.");
            return;
        }

        ProtocolManager pm = ProtocolLibrary.getProtocolManager();

        pm.addPacketListener(new PacketAdapter(plugin, PacketType.Play.Server.SYSTEM_CHAT) {
            @Override
            public void onPacketSending(PacketEvent event) {
                Player p = event.getPlayer();

                WrappedChatComponent comp;
                try {
                    comp = event.getPacket().getChatComponents().read(0);
                } catch (Exception ignored) {
                    return;
                }
                if (comp == null) return;

                String json = comp.getJson();
                if (json == null) return;

                // Only touch messages produced by our own ChatStacker#send.
                if (!json.contains("\"ssp_stack\":true")) return;

                long now = System.currentTimeMillis();
                Entry e = last.get(p.getUniqueId());
                if (e != null && e.rawJson.equals(json) && (now - e.timeMs) <= DEFAULT_WINDOW_MS) {
                    e.count++;
                    e.timeMs = now;
                    last.put(p.getUniqueId(), e);
                    event.setCancelled(true);

                    // Send updated version.
                    sendInternal(p, e.baseLegacy, e.count);
                    return;
                }

                String baseLegacy = extractBaseLegacy(json);
                last.put(p.getUniqueId(), new Entry(json, baseLegacy, 1, now));
            }
        });
    }

    /**
     * Sends a stackable chat message.
     */
    public void send(Player p, String legacyText) {
        if (p == null || legacyText == null || legacyText.isEmpty()) return;

        Entry e = last.get(p.getUniqueId());
        long now = System.currentTimeMillis();
        if (e != null && e.baseLegacy.equals(legacyText) && (now - e.timeMs) <= DEFAULT_WINDOW_MS) {
            e.count++;
            e.timeMs = now;
            last.put(p.getUniqueId(), e);
            sendInternal(p, legacyText, e.count);
            return;
        }

        last.put(p.getUniqueId(), new Entry(tagJson(legacyText), legacyText, 1, now));
        sendInternal(p, legacyText, 1);
    }

    private void sendInternal(Player p, String legacyText, int count) {
        String out = legacyText;
        if (count >= 2) out = legacyText + " §7(x" + count + ")";

        // Prefer ProtocolLib so our de-dup listener can catch it.
        if (Bukkit.getPluginManager().getPlugin("ProtocolLib") != null) {
            try {
                ProtocolManager pm = ProtocolLibrary.getProtocolManager();
                var packet = pm.createPacket(PacketType.Play.Server.SYSTEM_CHAT);

                String json = tagJson(out);
                packet.getChatComponents().write(0, WrappedChatComponent.fromJson(json));

                // overlay=false (normal chat)
                try {
                    packet.getBooleans().write(0, false);
                } catch (Exception ignored) {
                }

                pm.sendServerPacket(p, packet);
                return;
            } catch (Exception ignored) {
            }
        }

        p.sendMessage(out);
    }

    private static String escapeJson(String s) {
        return s.replace("\\", "\\\\")
                .replace("\"", "\\\"")
                .replace("\n", "\\n")
                .replace("\r", "\\r");
    }

    private static String tagJson(String legacyText) {
        return "{\"text\":\"" + escapeJson(legacyText) + "\",\"ssp_stack\":true}";
    }

    private static String extractBaseLegacy(String json) {
        int i = json.indexOf("\"text\":\"");
        if (i < 0) return json;
        i += 9;
        int j = json.indexOf('"', i);
        if (j < 0) return json;
        String raw = json.substring(i, j);
        return raw.replace("\\\"", "\"")
                .replace("\\n", "\n")
                .replace("\\r", "\r")
                .replace("\\\\", "\\");
    }

    private static final class Entry {
        final String rawJson;
        final String baseLegacy;
        int count;
        long timeMs;

        Entry(String rawJson, String baseLegacy, int count, long timeMs) {
            this.rawJson = rawJson;
            this.baseLegacy = baseLegacy;
            this.count = count;
            this.timeMs = timeMs;
        }
    }
}
