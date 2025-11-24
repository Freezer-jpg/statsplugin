package de.deinname.statsplugin.menu;

import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.io.IOException;
import java.util.*;

public final class EquipmentStorage {

    private final JavaPlugin plugin;
    private final File file;
    private final Map<UUID, Map<Integer, ItemStack>> data = new HashMap<>();

    public EquipmentStorage(JavaPlugin plugin) {
        this.plugin = plugin;
        this.file = new File(plugin.getDataFolder(), "equipment.yml");
    }

    public ItemStack get(UUID uuid, int guiSlot) {
        return data.getOrDefault(uuid, Map.of()).get(guiSlot);
    }

    public void set(UUID uuid, int guiSlot, ItemStack item) {
        data.computeIfAbsent(uuid, k -> new HashMap<>()).put(guiSlot, item);
    }

    public void clear(UUID uuid, int guiSlot) {
        Map<Integer, ItemStack> m = data.get(uuid);
        if (m == null) return;
        m.remove(guiSlot);
        if (m.isEmpty()) data.remove(uuid);
    }

    public Map<Integer, ItemStack> getAll(UUID uuid) {
        return data.getOrDefault(uuid, Map.of());
    }

    public void load() {
        if (!file.exists()) return;
        YamlConfiguration yml = YamlConfiguration.loadConfiguration(file);

        data.clear();
        if (!yml.isConfigurationSection("players")) return;

        for (String uuidStr : Objects.requireNonNull(yml.getConfigurationSection("players")).getKeys(false)) {
            UUID uuid;
            try { uuid = UUID.fromString(uuidStr); } catch (Exception ex) { continue; }

            Map<Integer, ItemStack> slots = new HashMap<>();
            var sec = yml.getConfigurationSection("players." + uuidStr);
            if (sec == null) continue;

            for (String slotStr : sec.getKeys(false)) {
                int slot;
                try { slot = Integer.parseInt(slotStr); } catch (Exception ex) { continue; }
                ItemStack it = sec.getItemStack(slotStr);
                if (it != null) slots.put(slot, it);
            }
            if (!slots.isEmpty()) data.put(uuid, slots);
        }
    }

    public void save() {
        YamlConfiguration yml = new YamlConfiguration();
        yml.options().setHeader(List.of(
                "This file is managed by the plugin.",
                "Do not edit while the server is running."
        ));
        for (var entry : data.entrySet()) {
            String base = "players." + entry.getKey();
            for (var slotEntry : entry.getValue().entrySet()) {
                yml.set(base + "." + slotEntry.getKey(), slotEntry.getValue());
            }
        }
        try {
            if (!plugin.getDataFolder().exists()) plugin.getDataFolder().mkdirs();
            yml.save(file);
        } catch (IOException e) {
            plugin.getLogger().severe("Could not save equipment.yml: " + e.getMessage());
        }
    }
}
