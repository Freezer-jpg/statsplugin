package de.deinname.statsplugin.npcshop;

import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.io.IOException;
import java.util.*;

public final class NpcBuybackRepository {

    public record Entry(long id, UUID owner, ItemStack item, long priceBronze, long createdAt, long expiresAt) {}

    private final JavaPlugin plugin;
    private final File file;
    private YamlConfiguration cfg;

    private long nextId = 1L;

    public NpcBuybackRepository(JavaPlugin plugin) {
        this.plugin = plugin;
        this.file = new File(plugin.getDataFolder(), "npc_buyback.yml");
        reload();
    }

    public synchronized void reload() {
        if (!plugin.getDataFolder().exists()) plugin.getDataFolder().mkdirs();
        if (!file.exists()) {
            try { file.createNewFile(); } catch (IOException ignored) {}
        }
        this.cfg = YamlConfiguration.loadConfiguration(file);
        this.nextId = Math.max(1L, cfg.getLong("meta.next_id", 1L));
        cleanupExpired();
    }

    public synchronized void save() {
        cfg.options().setHeader(List.of(
                "This file is managed by the plugin.",
                "Do not edit while the server is running."
        ));
        cfg.set("meta.next_id", nextId);
        try { cfg.save(file); } catch (IOException ignored) {}
    }

    public synchronized void add(UUID owner, ItemStack item, long priceBronze) {
        if (owner == null || item == null) return;
        long now = System.currentTimeMillis();
        long expires = now + 60L * 60L * 1000L; // 1 hour

        long id = nextId++;
        String base = "entries." + owner + "." + id;

        cfg.set(base + ".price", priceBronze);
        cfg.set(base + ".created_at", now);
        cfg.set(base + ".expires_at", expires);
        cfg.set(base + ".item", ItemStackCodec.toBase64(item));

        save();
    }

    public synchronized List<Entry> list(UUID owner) {
        if (owner == null) return List.of();
        cleanupExpired();

        String base = "entries." + owner;
        if (!cfg.isConfigurationSection(base)) return List.of();

        List<Entry> out = new ArrayList<>();
        long now = System.currentTimeMillis();

        for (String key : Objects.requireNonNull(cfg.getConfigurationSection(base)).getKeys(false)) {
            long id;
            try { id = Long.parseLong(key); } catch (Exception e) { continue; }

            long price = cfg.getLong(base + "." + key + ".price", 0L);
            long created = cfg.getLong(base + "." + key + ".created_at", 0L);
            long expires = cfg.getLong(base + "." + key + ".expires_at", 0L);
            String itemB64 = cfg.getString(base + "." + key + ".item", null);
            ItemStack item = ItemStackCodec.fromBase64(itemB64);

            if (item == null) continue;
            if (expires > 0 && expires <= now) continue;

            out.add(new Entry(id, owner, item, price, created, expires));
        }

        out.sort(Comparator.comparingLong(Entry::expiresAt));
        return out;
    }

    /** Returns the entry (and removes it) if present and not expired. */
    public synchronized Entry take(UUID owner, long entryId) {
        if (owner == null) return null;
        cleanupExpired();

        String base = "entries." + owner + "." + entryId;
        if (!cfg.isConfigurationSection(base) && !cfg.contains(base + ".item")) return null;

        long now = System.currentTimeMillis();
        long price = cfg.getLong(base + ".price", 0L);
        long created = cfg.getLong(base + ".created_at", 0L);
        long expires = cfg.getLong(base + ".expires_at", 0L);
        if (expires > 0 && expires <= now) {
            cfg.set(base, null);
            save();
            return null;
        }
        ItemStack item = ItemStackCodec.fromBase64(cfg.getString(base + ".item", null));
        if (item == null) {
            cfg.set(base, null);
            save();
            return null;
        }

        cfg.set(base, null);
        save();
        return new Entry(entryId, owner, item, price, created, expires);
    }

    private void cleanupExpired() {
        long now = System.currentTimeMillis();
        if (!cfg.isConfigurationSection("entries")) return;

        var entriesSec = cfg.getConfigurationSection("entries");
        if (entriesSec == null) return;

        boolean changed = false;

        for (String ownerKey : entriesSec.getKeys(false)) {
            var ownerSec = entriesSec.getConfigurationSection(ownerKey);
            if (ownerSec == null) continue;

            for (String idKey : new ArrayList<>(ownerSec.getKeys(false))) {
                long expires = cfg.getLong("entries." + ownerKey + "." + idKey + ".expires_at", 0L);
                if (expires > 0 && expires <= now) {
                    cfg.set("entries." + ownerKey + "." + idKey, null);
                    changed = true;
                }
            }

            // remove empty owner sections
            ownerSec = entriesSec.getConfigurationSection(ownerKey);
            if (ownerSec != null && ownerSec.getKeys(false).isEmpty()) {
                cfg.set("entries." + ownerKey, null);
                changed = true;
            }
        }

        if (changed) save();
    }
}
