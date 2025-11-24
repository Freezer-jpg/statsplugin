package de.deinname.statsplugin.npcshop;

import org.bukkit.Material;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Villager;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.util.*;

public final class NpcShopRepository {

    public enum Mode { BUY, SELL }

    /**
     * One offer can either use a templateId (preferred) or a vanilla material.
     * If templateId is not null, material is ignored.
     */
    public record Offer(Mode mode, String templateId, Material material, int amount, long priceBronze) {}

    public record Shop(String id, String name, Villager.Profession profession, List<Offer> offers) {}

    private final JavaPlugin plugin;
    private final Map<String, Shop> shops = new HashMap<>();
    private File file;

    public NpcShopRepository(JavaPlugin plugin) {
        this.plugin = plugin;
    }

    public void reload() {
        if (file == null) {
            file = new File(plugin.getDataFolder(), "shops.yml");
        }
        if (!plugin.getDataFolder().exists()) plugin.getDataFolder().mkdirs();

        if (!file.exists()) {
            try {
                plugin.saveResource("shops.yml", false);
            } catch (IllegalArgumentException ignored) {
                // no default resource in jar
            }
        }

        shops.clear();
        YamlConfiguration cfg = YamlConfiguration.loadConfiguration(file);
        ConfigurationSection root = cfg.getConfigurationSection("shops");
        if (root == null) return;

        for (String shopId : root.getKeys(false)) {
            ConfigurationSection s = root.getConfigurationSection(shopId);
            if (s == null) continue;

            String name = s.getString("name", shopId);

            String profRaw = s.getString("npc.profession", "NONE");
            Villager.Profession prof = parseProfessionSafe(profRaw);

            List<Offer> offers = new ArrayList<>();
            List<Map<?, ?>> list = s.getMapList("offers");
            for (Map<?, ?> m : list) {
                String modeRaw = asString(m.get("mode"), "BUY").toUpperCase(Locale.ROOT);
                Mode mode = "SELL".equals(modeRaw) ? Mode.SELL : Mode.BUY;

                String templateId = asString(m.get("template_id"), null);
                String itemRaw = asString(m.get("item"), null);

                Material mat = Material.STONE;
                if (itemRaw != null) {
                    Material tmp = Material.matchMaterial(itemRaw.toUpperCase(Locale.ROOT));
                    if (tmp != null) mat = tmp;
                }

                int amount = Math.max(1, asInt(m.get("amount"), 1));
                long price = Math.max(0, asLong(m.get("price_bronze"), 0L));

                // ignore invalid offers
                if (templateId == null && itemRaw == null) continue;

                offers.add(new Offer(mode, templateId, mat, amount, price));
            }

            shops.put(shopId.toLowerCase(Locale.ROOT), new Shop(shopId, name, prof, offers));
        }
    }

    public Set<String> shopIds() {
        return Collections.unmodifiableSet(shops.keySet());
    }

    public Shop getShop(String id) {
        if (id == null) return null;
        return shops.get(id.toLowerCase(Locale.ROOT));
    }

    private static Villager.Profession parseProfessionSafe(String raw) {
        if (raw == null) return Villager.Profession.NONE;
        String s = raw.trim().toUpperCase(Locale.ROOT);
        for (Villager.Profession p : Villager.Profession.values()) {
            if (p.name().equals(s)) return p;
        }
        return Villager.Profession.NONE;
    }

    private static String asString(Object o, String def) {
        if (o == null) return def;
        String s = String.valueOf(o).trim();
        return s.isEmpty() ? def : s;
    }

    private static int asInt(Object o, int def) {
        if (o == null) return def;
        try {
            if (o instanceof Number n) return n.intValue();
            return Integer.parseInt(String.valueOf(o));
        } catch (Exception e) {
            return def;
        }
    }

    private static long asLong(Object o, long def) {
        if (o == null) return def;
        try {
            if (o instanceof Number n) return n.longValue();
            return Long.parseLong(String.valueOf(o));
        } catch (Exception e) {
            return def;
        }
    }
}
