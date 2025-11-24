package de.deinname.statsplugin.backpack;

import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.io.IOException;
import java.util.*;

public final class BackpackStorage {

    private final JavaPlugin plugin;
    private final File file;

    // backpackId -> page(1..6) -> ItemStack[54]
    private final Map<UUID, Map<Integer, ItemStack[]>> data = new HashMap<>();

    public BackpackStorage(JavaPlugin plugin) {
        this.plugin = plugin;
        this.file = new File(plugin.getDataFolder(), "backpacks.yml");
    }

    public ItemStack[] getPage(UUID backpackId, int page) {
        Map<Integer, ItemStack[]> pages = data.computeIfAbsent(backpackId, k -> new HashMap<>());
        return pages.computeIfAbsent(page, k -> new ItemStack[54]);
    }

    public void setPage(UUID backpackId, int page, ItemStack[] contents) {
        if (contents == null || contents.length != 54) throw new IllegalArgumentException("Page must be 54");
        data.computeIfAbsent(backpackId, k -> new HashMap<>()).put(page, contents);
    }

    public boolean isPageEmpty(UUID backpackId, int page) {
        ItemStack[] c = getPage(backpackId, page);
        for (ItemStack it : c) {
            if (it != null && !it.getType().isAir()) return false;
        }
        return true;
    }

    public boolean arePagesEmpty(UUID backpackId, int fromPage, int toPage) {
        for (int p = fromPage; p <= toPage; p++) {
            if (!isPageEmpty(backpackId, p)) return false;
        }
        return true;
    }

    public void load() {
        if (!file.exists()) return;
        YamlConfiguration yml = YamlConfiguration.loadConfiguration(file);
        data.clear();

        if (!yml.isConfigurationSection("backpacks")) return;
        var sec = yml.getConfigurationSection("backpacks");
        if (sec == null) return;

        for (String idStr : sec.getKeys(false)) {
            UUID id;
            try { id = UUID.fromString(idStr); } catch (Exception ex) { continue; }

            var bsec = sec.getConfigurationSection(idStr);
            if (bsec == null) continue;

            Map<Integer, ItemStack[]> pages = new HashMap<>();
            for (String pageStr : bsec.getKeys(false)) {
                int page;
                try { page = Integer.parseInt(pageStr); } catch (Exception ex) { continue; }

                List<?> list = bsec.getList(pageStr);
                if (list == null) continue;

                ItemStack[] arr = new ItemStack[54];
                for (int i = 0; i < Math.min(54, list.size()); i++) {
                    Object o = list.get(i);
                    if (o instanceof ItemStack it) arr[i] = it;
                }
                pages.put(page, arr);
            }

            if (!pages.isEmpty()) data.put(id, pages);
        }
    }

    public void save() {
        YamlConfiguration yml = new YamlConfiguration();
        yml.options().setHeader(List.of(
                "This file is managed by the plugin.",
                "Do not edit while the server is running."
        ));

        for (var entry : data.entrySet()) {
            String base = "backpacks." + entry.getKey();
            for (var pageEntry : entry.getValue().entrySet()) {
                yml.set(base + "." + pageEntry.getKey(), Arrays.asList(pageEntry.getValue()));
            }
        }

        try {
            if (!plugin.getDataFolder().exists()) plugin.getDataFolder().mkdirs();
            yml.save(file);
        } catch (IOException e) {
            plugin.getLogger().severe("Could not save backpacks.yml: " + e.getMessage());
        }
    }
}
