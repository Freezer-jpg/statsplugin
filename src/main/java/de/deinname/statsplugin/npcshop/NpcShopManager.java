package de.deinname.statsplugin.npcshop;

import de.deinname.statsplugin.currency.CurrencyManager;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.Player;
import org.bukkit.entity.Villager;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;

public final class NpcShopManager {

    private final JavaPlugin plugin;
    private final CurrencyManager currency;
    private final TemplateItemProvider templates;

    private final NpcShopRepository repo;
    private final NpcBuybackRepository buybackRepo;
    private final NpcBuybackGui buybackGui;
    private final NpcShopGui gui;

    public final NamespacedKey KEY_SHOP_ID;

    public NpcShopManager(JavaPlugin plugin, CurrencyManager currency, TemplateItemProvider templates) {
        this.plugin = plugin;
        this.currency = currency;
        this.templates = templates;

        this.KEY_SHOP_ID = new NamespacedKey(plugin, "npc_shop_id");

        this.repo = new NpcShopRepository(plugin);
        this.repo.reload();

        this.buybackRepo = new NpcBuybackRepository(plugin);
        this.buybackGui = new NpcBuybackGui(plugin, currency, buybackRepo);

        this.gui = new NpcShopGui(plugin, repo, currency, templates, buybackRepo, buybackGui);

        startLookTask();
    }

    public void reload() {
        repo.reload();
        buybackRepo.reload();
    }

    public NpcShopRepository repo() { return repo; }
    public NpcShopGui gui() { return gui; }
    public NpcBuybackGui buybackGui() { return buybackGui; }

    private void startLookTask() {
        plugin.getServer().getScheduler().runTaskTimer(plugin, () -> {
            for (var w : plugin.getServer().getWorlds()) {
                for (Villager v : w.getEntitiesByClass(Villager.class)) {
                    String shopId = v.getPersistentDataContainer().get(KEY_SHOP_ID, PersistentDataType.STRING);
                    if (shopId == null || shopId.isBlank()) continue;

                    Player nearest = null;
                    double best = 6.0 * 6.0;

                    for (Player p : w.getPlayers()) {
                        if (!p.isOnline() || p.isDead()) continue;
                        double d = p.getLocation().distanceSquared(v.getLocation());
                        if (d < best) {
                            best = d;
                            nearest = p;
                        }
                    }

                    if (nearest != null) {
                        try {
                            v.lookAt(nearest);
                        } catch (Throwable ignored) {
                            var from = v.getLocation();
                            var to = nearest.getLocation();
                            double dx = to.getX() - from.getX();
                            double dz = to.getZ() - from.getZ();
                            float yaw = (float) Math.toDegrees(Math.atan2(-dx, dz));
                            from.setYaw(yaw);
                            v.teleport(from);
                        }
                    }
                }
            }
        }, 20L, 10L);
    }
}
