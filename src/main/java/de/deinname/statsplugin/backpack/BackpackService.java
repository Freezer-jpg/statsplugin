package de.deinname.statsplugin.backpack;

import de.deinname.statsplugin.menu.ModelIdResolver;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;

import java.util.UUID;

public final class BackpackService {

    private final BackpackKeys keys;
    private final ModelIdResolver model;

    public BackpackService(BackpackKeys keys, ModelIdResolver model) {
        this.keys = keys;
        this.model = model;
    }

    public boolean isBackpack(ItemStack it) {
        if (it == null || it.getType().isAir() || !it.hasItemMeta()) return false;
        int pages = BackpackLevel.pagesForModel(model.getModelId(it));
        return pages > 0;
    }

    public int pages(ItemStack backpack) {
        if (!isBackpack(backpack)) return 0;
        return BackpackLevel.pagesForModel(model.getModelId(backpack));
    }

    public UUID getId(ItemStack backpack) {
        if (!isBackpack(backpack)) return null;
        ItemMeta meta = backpack.getItemMeta();
        String raw = meta.getPersistentDataContainer().get(keys.idKey, PersistentDataType.STRING);
        if (raw == null) return null;
        try { return UUID.fromString(raw); } catch (Exception ex) { return null; }
    }

    /** Writes an id to THIS ItemStack (used on the equipped clone). */
    public UUID getOrCreateId(ItemStack backpack) {
        if (!isBackpack(backpack)) return null;

        ItemMeta meta = backpack.getItemMeta();
        String raw = meta.getPersistentDataContainer().get(keys.idKey, PersistentDataType.STRING);
        if (raw != null) {
            try { return UUID.fromString(raw); } catch (Exception ignored) {}
        }

        UUID id = UUID.randomUUID();
        meta.getPersistentDataContainer().set(keys.idKey, PersistentDataType.STRING, id.toString());
        backpack.setItemMeta(meta);
        return id;
    }
}
