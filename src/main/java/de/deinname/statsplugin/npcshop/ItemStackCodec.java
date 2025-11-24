package de.deinname.statsplugin.npcshop;

import org.bukkit.inventory.ItemStack;
import org.bukkit.util.io.BukkitObjectInputStream;
import org.bukkit.util.io.BukkitObjectOutputStream;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.util.Base64;

final class ItemStackCodec {

    private ItemStackCodec() {}

    static String toBase64(ItemStack stack) {
        try {
            ByteArrayOutputStream baos = new ByteArrayOutputStream();
            try (BukkitObjectOutputStream out = new BukkitObjectOutputStream(baos)) {
                out.writeObject(stack);
            }
            return Base64.getEncoder().encodeToString(baos.toByteArray());
        } catch (Exception e) {
            return null;
        }
    }

    static ItemStack fromBase64(String base64) {
        if (base64 == null || base64.isBlank()) return null;
        try {
            byte[] data = Base64.getDecoder().decode(base64);
            try (BukkitObjectInputStream in = new BukkitObjectInputStream(new ByteArrayInputStream(data))) {
                Object o = in.readObject();
                if (o instanceof ItemStack st) return st;
            }
            return null;
        } catch (Exception e) {
            return null;
        }
    }
}
