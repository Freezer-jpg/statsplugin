package de.deinname.statsplugin.core;

import org.bukkit.Bukkit;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.function.Supplier;

public final class PerformanceMonitor {

    private final JavaPlugin plugin;

    public PerformanceMonitor(JavaPlugin plugin) {
        this.plugin = plugin;
    }

    public void warnMainThreadSqlite(String operation) {
        if (!plugin.getConfig().getBoolean("debug.warn-main-thread-sqlite", true)) return;
        if (!Bukkit.isPrimaryThread()) return;
        plugin.getLogger().warning("[Perf] SQLite on main thread: " + operation);
    }

    public void measure(String operation, Runnable runnable) {
        long start = System.nanoTime();
        try {
            runnable.run();
        } finally {
            warnIfSlow(operation, start);
        }
    }

    public <T> T measure(String operation, Supplier<T> supplier) {
        long start = System.nanoTime();
        try {
            return supplier.get();
        } finally {
            warnIfSlow(operation, start);
        }
    }

    public void warnIfSlow(String operation, long startNs) {
        if (!plugin.getConfig().getBoolean("debug.performance", false)) return;
        long elapsedMs = (System.nanoTime() - startNs) / 1_000_000L;
        long thresholdMs = plugin.getConfig().getLong("debug.slow-operation-ms", 50L);
        if (elapsedMs < thresholdMs) return;

        plugin.getLogger().warning("[Perf] Slow operation '" + operation + "' took "
                + elapsedMs + "ms mainThread=" + Bukkit.isPrimaryThread());
    }
}
