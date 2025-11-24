package de.deinname.statsplugin.gathering;

import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.scheduler.BukkitTask;

import java.util.EnumSet;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

public final class GatheringZoneEffectManager {
    private final JavaPlugin plugin;
    private final Map<UUID, PlayerState> states = new HashMap<>();
    private BukkitTask refreshTask;

    public GatheringZoneEffectManager(JavaPlugin plugin) {
        this.plugin = plugin;
        ensureRefreshTask();
    }

    public void addSource(Player player, GatheringEffectSource source) {
        if (!Bukkit.isPrimaryThread()) {
            UUID playerId = player.getUniqueId();
            plugin.getServer().getScheduler().runTask(plugin, () -> {
                Player syncPlayer = Bukkit.getPlayer(playerId);
                if (syncPlayer != null && syncPlayer.isOnline()) addSource(syncPlayer, source);
            });
            return;
        }
        if (!enabled()) return;
        PlayerState state = state(player);
        boolean changed = state.sources.add(source);
        if (changed) {
            debug("addSource player=" + player.getName() + " source=" + source + " sources=" + state.sources);
        }
        recalculate(player, state);
    }

    public void removeSource(Player player, GatheringEffectSource source) {
        if (!Bukkit.isPrimaryThread()) {
            UUID playerId = player.getUniqueId();
            plugin.getServer().getScheduler().runTask(plugin, () -> {
                Player syncPlayer = Bukkit.getPlayer(playerId);
                if (syncPlayer != null && syncPlayer.isOnline()) removeSource(syncPlayer, source);
            });
            return;
        }
        PlayerState state = states.get(player.getUniqueId());
        if (state == null) return;
        boolean changed = state.sources.remove(source);
        if (changed) {
            debug("removeSource player=" + player.getName() + " source=" + source
                    + " sources=" + state.sources
                    + " keepEffects=" + !state.sources.isEmpty()
                    + " restoreEffects=" + state.sources.isEmpty());
        }
        recalculate(player, state);
    }

    public void removeAll(Player player) {
        if (!Bukkit.isPrimaryThread()) {
            UUID playerId = player.getUniqueId();
            plugin.getServer().getScheduler().runTask(plugin, () -> {
                Player syncPlayer = Bukkit.getPlayer(playerId);
                if (syncPlayer != null && syncPlayer.isOnline()) removeAll(syncPlayer);
            });
            return;
        }
        PlayerState state = states.get(player.getUniqueId());
        if (state == null) return;
        state.sources.clear();
        recalculate(player, state);
    }

    public void reload() {
        if (refreshTask != null) {
            refreshTask.cancel();
            refreshTask = null;
        }
        if (enabled()) {
            ensureRefreshTask();
        } else {
            for (Player player : plugin.getServer().getOnlinePlayers()) {
                removeAll(player);
            }
        }
    }

    public void shutdown() {
        if (refreshTask != null) {
            refreshTask.cancel();
            refreshTask = null;
        }
        for (Player player : plugin.getServer().getOnlinePlayers()) {
            removeAll(player);
        }
        states.clear();
    }

    private void ensureRefreshTask() {
        if (refreshTask != null || !enabled()) return;
        long period = Math.max(5L, plugin.getConfig().getLong("gatheringEffects.refreshTicks", 20L));
        refreshTask = plugin.getServer().getScheduler().runTaskTimer(plugin, () -> {
            for (Player player : plugin.getServer().getOnlinePlayers()) {
                PlayerState state = states.get(player.getUniqueId());
                if (state != null && !state.sources.isEmpty()) {
                    recalculate(player, state);
                }
            }
        }, 1L, period);
    }

    private void recalculate(Player player, PlayerState state) {
        if (!enabled() || state.sources.isEmpty()) {
            restore(player, state, hasteType());
            restore(player, state, miningFatigueType());
            states.remove(player.getUniqueId());
            return;
        }
        ensureEffect(player, state, hasteType(), "gatheringEffects.haste", "HASTE");
        ensureEffect(player, state, miningFatigueType(), "gatheringEffects.miningFatigue", "MINING_FATIGUE");
    }

    private void ensureEffect(Player player, PlayerState state, PotionEffectType type, String path, String name) {
        if (type == null || !plugin.getConfig().getBoolean(path + ".enabled", true)) return;
        PotionEffect current = player.getPotionEffect(type);
        ManagedEffect lastApplied = state.applied.get(type);

        if (lastApplied != null && current != null && !matches(current, lastApplied)) {
            debug("skipRefreshExternal player=" + player.getName() + " type=" + name
                    + " reason=currentEffectNotOurs");
            return;
        }
        if (lastApplied == null && current != null) {
            state.originals.putIfAbsent(type, current);
        }

        ManagedEffect next = configuredEffect(path);
        player.addPotionEffect(new PotionEffect(type, next.durationTicks(), next.amplifier(),
                next.ambient(), next.particles(), next.icon()));
        PotionEffect after = player.getPotionEffect(type);
        if (after != null && matches(after, next)) {
            state.applied.put(type, next);
            debug("applyZone sync=" + Bukkit.isPrimaryThread()
                    + " player=" + player.getName()
                    + " hasteAmp=" + configuredEffect("gatheringEffects.haste").amplifier()
                    + " fatigueAmp=" + configuredEffect("gatheringEffects.miningFatigue").amplifier()
                    + " hidden=true");
        } else if (after != null) {
            debug("skipRefreshExternal player=" + player.getName() + " type=" + name
                    + " reason=currentEffectNotOurs");
        }
    }

    private void restore(Player player, PlayerState state, PotionEffectType type) {
        if (type == null) return;
        ManagedEffect ours = state.applied.remove(type);
        PotionEffect original = state.originals.remove(type);
        PotionEffect current = player.getPotionEffect(type);
        String name = effectName(type);
        if (ours == null) return;
        if (current != null && matches(current, ours)) {
            player.removePotionEffect(type);
            if (original != null) {
                player.addPotionEffect(original);
            }
            debug("restore player=" + player.getName() + " type=" + name
                    + " restoredExternal=" + (original != null));
        } else {
            debug("skipRemoveExternal player=" + player.getName() + " type=" + name
                    + " reason=currentEffectNotOurs");
        }
    }

    private PlayerState state(Player player) {
        return states.computeIfAbsent(player.getUniqueId(), id -> new PlayerState());
    }

    private ManagedEffect configuredEffect(String path) {
        int duration = Math.max(20, plugin.getConfig().getInt("gatheringEffects.durationTicks", 60));
        int amplifier = Math.max(0, plugin.getConfig().getInt(path + ".amplifier", path.endsWith("haste") ? 1 : 0));
        boolean ambient = plugin.getConfig().getBoolean("gatheringEffects.ambient", false);
        boolean particles = !plugin.getConfig().getBoolean("gatheringEffects.hideParticles", true);
        boolean icon = !plugin.getConfig().getBoolean("gatheringEffects.hideIcon", true);
        return new ManagedEffect(amplifier, duration, ambient, particles, icon);
    }

    private boolean enabled() {
        return plugin.getConfig().getBoolean("gatheringEffects.enabled", true);
    }

    private boolean matches(PotionEffect effect, ManagedEffect managed) {
        return effect.getAmplifier() == managed.amplifier()
                && effect.isAmbient() == managed.ambient()
                && effect.hasParticles() == managed.particles()
                && effect.hasIcon() == managed.icon();
    }

    private PotionEffectType miningFatigueType() {
        try {
            return PotionEffectType.MINING_FATIGUE;
        } catch (Throwable ignored) {
            return PotionEffectType.getByName("SLOW_DIGGING");
        }
    }

    private PotionEffectType hasteType() {
        PotionEffectType type = PotionEffectType.getByName("HASTE");
        return type == null ? PotionEffectType.getByName("FAST_DIGGING") : type;
    }

    private String effectName(PotionEffectType type) {
        PotionEffectType haste = hasteType();
        return haste != null && haste.equals(type) ? "HASTE" : "MINING_FATIGUE";
    }

    private void debug(String message) {
        if (plugin.getConfig().getBoolean("debug.gatheringEffects", false)) {
            plugin.getLogger().info("[GatheringEffect] " + message);
        }
    }

    private static final class PlayerState {
        private final EnumSet<GatheringEffectSource> sources = EnumSet.noneOf(GatheringEffectSource.class);
        private final Map<PotionEffectType, PotionEffect> originals = new HashMap<>();
        private final Map<PotionEffectType, ManagedEffect> applied = new HashMap<>();
    }

    private record ManagedEffect(int amplifier, int durationTicks, boolean ambient, boolean particles, boolean icon) {}
}
