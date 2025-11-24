package de.deinname.statsplugin.mobs.mobspawnpoint;

import java.util.Collection;
import java.util.Optional;

public interface MobSpawnStore {
    void load();
    void save();

    Collection<MobSpawnPoint> all();
    Optional<MobSpawnPoint> get(String id);

    MobSpawnPoint create(MobSpawnPoint point);
    void upsert(MobSpawnPoint point);
    boolean delete(String id);

    String nextId();
}
