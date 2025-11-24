package de.deinname.statsplugin.auction;

import com.comphenix.protocol.ProtocolLibrary;
import com.comphenix.protocol.ProtocolManager;
import com.comphenix.protocol.PacketType;
import com.comphenix.protocol.events.PacketAdapter;
import com.comphenix.protocol.events.PacketEvent;
import com.comphenix.protocol.wrappers.BlockPosition;
import com.comphenix.protocol.wrappers.WrappedBlockData;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;

public final class SignInput {

    private final Plugin plugin;
    private final ProtocolManager pm;

    private final Map<UUID, Pending> pending = new ConcurrentHashMap<>();

    public SignInput(Plugin plugin) {
        this.plugin = plugin;
        this.pm = ProtocolLibrary.getProtocolManager();

        pm.addPacketListener(new PacketAdapter(plugin, PacketType.Play.Client.UPDATE_SIGN) {
            @Override
            public void onPacketReceiving(PacketEvent event) {
                Player p = event.getPlayer();
                Pending pen = pending.remove(p.getUniqueId());
                if (pen == null) return;

                // prevent writing to real world
                event.setCancelled(true);

                String[] lines;
                try {
                    lines = event.getPacket().getStringArrays().read(0);
                } catch (Throwable t) {
                    lines = new String[]{"", "", "", ""};
                }

                final String[] finalLines = lines;

                // Run callback immediately on main thread (your GUI reopening etc.)
                plugin.getServer().getScheduler().runTask(plugin, () -> {
                    try {
                        pen.onDone().accept(finalLines);
                    } catch (Throwable ignored) {}
                });

                // Restore original block AFTER the editor has really closed (2 ticks later)
                plugin.getServer().getScheduler().runTaskLater(plugin, () -> {
                    restoreClientBlock(p, pen.pos(), pen.oldData());
                }, 2L);
            }
        });
    }

    public void open(Player p, String l1, String l2, String l3, String l4, Consumer<String[]> onDone) {
        Location loc = p.getLocation();

        // Put sign near the player (must be close, otherwise client closes instantly)
        int x = loc.getBlockX();
        int z = loc.getBlockZ();
        int y = loc.getBlockY() - 4;

        int minY = p.getWorld().getMinHeight() + 1;
        if (y < minY) y = minY;

        BlockPosition pos = new BlockPosition(x, y, z);

        WrappedBlockData oldData = WrappedBlockData.createData(
                p.getWorld().getBlockAt(pos.getX(), pos.getY(), pos.getZ()).getBlockData()
        );
        WrappedBlockData signData = WrappedBlockData.createData(Material.OAK_SIGN);

        pending.put(p.getUniqueId(), new Pending(pos, oldData, onDone));

        try {
            // 1) Fake sign client-side
            var bc = pm.createPacket(PacketType.Play.Server.BLOCK_CHANGE);
            bc.getBlockPositionModifier().write(0, pos);
            bc.getBlockData().write(0, signData);
            pm.sendServerPacket(p, bc);

            // 2) Open editor (DO NOT restore here!)
            var open = pm.createPacket(PacketType.Play.Server.OPEN_SIGN_EDITOR);
            open.getBlockPositionModifier().write(0, pos);
            pm.sendServerPacket(p, open);

            // 3) Safety cleanup: if no UPDATE_SIGN arrives (ESC / disconnect),
            // restore after 10 seconds.
            plugin.getServer().getScheduler().runTaskLater(plugin, () -> {
                Pending still = pending.remove(p.getUniqueId());
                if (still != null) {
                    restoreClientBlock(p, still.pos(), still.oldData());
                }
            }, 20L * 10);

        } catch (Throwable t) {
            pending.remove(p.getUniqueId());
            p.sendMessage("§cCould not open sign input.");
        }
    }

    private void restoreClientBlock(Player p, BlockPosition pos, WrappedBlockData oldData) {
        try {
            var restore = pm.createPacket(PacketType.Play.Server.BLOCK_CHANGE);
            restore.getBlockPositionModifier().write(0, pos);
            restore.getBlockData().write(0, oldData);
            pm.sendServerPacket(p, restore);
        } catch (Throwable ignored) {}
    }

    private record Pending(BlockPosition pos, WrappedBlockData oldData, Consumer<String[]> onDone) {}
}
