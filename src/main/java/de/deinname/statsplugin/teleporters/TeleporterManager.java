package de.deinname.statsplugin.teleporters;

import org.bukkit.block.Block;

import java.util.*;

/**
 * Runtime access + fast lookup by block location.
 */
public final class TeleporterManager {

    private final TeleporterStore store;
    private final Map<String, TeleporterPoint> byBlockKey = new HashMap<>();

    public TeleporterManager(TeleporterStore store) {
        this.store = store;
        rebuildIndex();
    }

    public void reload() {
        store.load();
        rebuildIndex();
    }

    private void rebuildIndex() {
        byBlockKey.clear();
        for (TeleporterPoint tp : store.all()) {
            byBlockKey.put(tp.blockKey(), tp);
        }
    }

    public Collection<TeleporterPoint> all() {
        return store.all();
    }

    public Optional<TeleporterPoint> getById(String id) {
        return store.get(id);
    }

    public Optional<TeleporterPoint> getByBlock(Block b) {
        if (b == null || b.getWorld() == null) return Optional.empty();
        String key = b.getWorld().getName() + ":" + b.getX() + ":" + b.getY() + ":" + b.getZ();
        return Optional.ofNullable(byBlockKey.get(key));
    }

    public void upsert(TeleporterPoint tp) {
        store.upsert(tp);
        rebuildIndex();
    }

    public boolean delete(String id) {
        boolean ok = store.delete(id);
        rebuildIndex();
        return ok;
    }

    public Set<String> ids() {
        return store.ids();
    }
}
