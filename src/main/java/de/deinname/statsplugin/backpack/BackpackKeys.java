package de.deinname.statsplugin.backpack;

import org.bukkit.NamespacedKey;
import org.bukkit.plugin.java.JavaPlugin;

public final class BackpackKeys {
    public final NamespacedKey idKey;

    public BackpackKeys(JavaPlugin plugin) {
        this.idKey = new NamespacedKey(plugin, "backpack_id");
    }
}
