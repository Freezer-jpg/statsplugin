package de.deinname.statsplugin.auction;

import de.deinname.statsplugin.core.LifecycleService;
import de.deinname.statsplugin.currency.CurrencyManager;
import de.deinname.statsplugin.db.SQLiteDatabase;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitTask;

public final class AuctionHouseManager implements LifecycleService {

    private final JavaPlugin plugin;
    private final AuctionHouseRepository repo;
    private final AuctionHouseGui gui;
    private BukkitTask expireTask;

    public AuctionHouseManager(JavaPlugin plugin, SQLiteDatabase db, CurrencyManager currency) {
        this.plugin = plugin;
        this.repo = new AuctionHouseRepository(plugin, db);
        this.repo.ensureTables();

        start();

        SignInput signInput = new SignInput(plugin);
        this.gui = new AuctionHouseGui(plugin, repo, currency, signInput);
    }

    @Override
    public void start() {
        if (expireTask != null) expireTask.cancel();

        expireTask = plugin.getServer().getScheduler().runTaskTimerAsynchronously(plugin, () -> {
            // process in small batches to avoid lag spikes
            int total = 0;
            for (int i = 0; i < 10; i++) { // up to 10 batches per run
                int n = repo.expireDueListings(50);
                total += n;
                if (n < 50) break;
            }
            if (total > 0) {
                plugin.getLogger().info("[AH] Expired auctions processed: " + total);
            }
        }, 20L * 10, 20L * 30);
    }

    @Override
    public void shutdown() {
        if (expireTask != null) {
            expireTask.cancel();
            expireTask = null;
        }
    }

    public AuctionHouseGui gui() { return gui; }
    public AuctionHouseRepository repo() { return repo; }

    public void openMain(Player p) {
        gui.openAll(p, 0);
    }

    public void openSell(Player p) {
        gui.openSell(p);
    }

    public void openMailbox(Player p) {
        gui.openMailbox(p, 0);
    }
}
