package de.deinname.statsplugin.auction;

import org.bukkit.Bukkit;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.util.io.BukkitObjectInputStream;
import org.bukkit.util.io.BukkitObjectOutputStream;

import java.io.*;

/**
 * Bukkit ItemStack -> byte[] und zurück.
 * Speichert ALLES (Meta, Enchants, CustomModelData, PersistentDataContainer, ...)
 */
public final class ItemSerialization {

    private ItemSerialization() {}

    public static byte[] serialize(ItemStack item) {
        try (ByteArrayOutputStream bos = new ByteArrayOutputStream();
             BukkitObjectOutputStream out = new BukkitObjectOutputStream(bos)) {
            out.writeObject(item);
            out.flush();
            return bos.toByteArray();
        } catch (IOException e) {
            throw new RuntimeException(e);
        }
    }

    public static ItemStack deserialize(byte[] data) {
        if (data == null || data.length == 0) return null;
        try (ByteArrayInputStream bis = new ByteArrayInputStream(data);
             BukkitObjectInputStream in = new BukkitObjectInputStream(bis)) {
            Object obj = in.readObject();
            return (ItemStack) obj;
        } catch (IOException | ClassNotFoundException e) {
            throw new RuntimeException(e);
        }
    }

    public static String safeDisplayName(ItemStack item) {
        try {
            ItemMeta meta = item.getItemMeta();
            if (meta == null) return null;
            if (!meta.hasDisplayName()) return null;
            // legacy stringify (Paper/Adventure können Components haben, aber Bukkit liefert String)
            return meta.getDisplayName();
        } catch (Throwable t) {
            return null;
        }
    }
}
