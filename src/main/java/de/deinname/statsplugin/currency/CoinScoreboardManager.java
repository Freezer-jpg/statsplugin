package de.deinname.statsplugin.currency;

import de.deinname.statsplugin.quests.QuestDefinition;
import de.deinname.statsplugin.quests.QuestManager;
import de.deinname.statsplugin.quests.QuestObjectiveDefinition;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.scoreboard.DisplaySlot;
import org.bukkit.scoreboard.Objective;
import org.bukkit.scoreboard.Scoreboard;
import org.bukkit.scoreboard.Team;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public final class CoinScoreboardManager implements Listener {
    private static final int MAX_LINES = 15;
    private final JavaPlugin plugin;
    private final CurrencyManager currency;
    private final QuestManager quests;
    private final Map<UUID, Scoreboard> boards = new HashMap<>();

    public CoinScoreboardManager(JavaPlugin plugin, CurrencyManager currency, QuestManager quests) {
        this.plugin = plugin;
        this.currency = currency;
        this.quests = quests;
        new BukkitRunnable() {
            @Override public void run() { updateAll(); }
        }.runTaskTimer(plugin, 20L, 20L);
    }

    @EventHandler public void onJoin(PlayerJoinEvent event) { setup(event.getPlayer()); }
    @EventHandler public void onQuit(PlayerQuitEvent event) { boards.remove(event.getPlayer().getUniqueId()); }

    private void setup(Player player) {
        if (!plugin.getConfig().getBoolean("scoreboard.enabled", true)) return;
        Scoreboard board = Bukkit.getScoreboardManager().getNewScoreboard();
        Objective objective = board.registerNewObjective("ayri", "dummy", "§aAyricraft");
        objective.setDisplaySlot(DisplaySlot.SIDEBAR);
        for (int index = 0; index < MAX_LINES; index++) {
            String entry = entry(index);
            Team team = board.registerNewTeam("line" + index);
            team.addEntry(entry);
            objective.getScore(entry).setScore(MAX_LINES - index);
        }
        player.setScoreboard(board);
        boards.put(player.getUniqueId(), board);
        update(player);
    }

    private void updateAll() {
        for (Player player : Bukkit.getOnlinePlayers()) {
            if (!boards.containsKey(player.getUniqueId())) setup(player);
            else update(player);
        }
    }

    private void update(Player player) {
        Scoreboard board = boards.get(player.getUniqueId());
        if (board == null) return;
        List<String> lines = new ArrayList<>(Collections.nCopies(MAX_LINES, ""));
        lines.set(0, "§fPlayer: §a" + player.getName());
        if (plugin.getConfig().getBoolean("scoreboard.showCurrency", true)) {
            lines.set(1, currency.formatter().legacyWithLabel(currency.getBronze(player)));
        }
        boolean keepFooterAtBottom = plugin.getConfig().getBoolean(
                "scoreboard.keepOnlineAndIpAtBottom", true);
        boolean showOnline = plugin.getConfig().getBoolean("scoreboard.showOnline", true);
        String ip = plugin.getConfig().getString("scoreboard.serverIp", "");
        boolean showIp = plugin.getConfig().getBoolean("scoreboard.showIp", true)
                && ip != null && !ip.isBlank();
        int footerLines = (showOnline ? 1 : 0) + (showIp ? 1 : 0);
        int questEnd = keepFooterAtBottom ? MAX_LINES - footerLines : MAX_LINES;
        if (plugin.getConfig().getBoolean("scoreboard.showTrackedQuests", true)) {
            appendQuestLines(player, lines, 3, questEnd);
        }
        if (keepFooterAtBottom) {
            int footerSlot = MAX_LINES - footerLines;
            if (showOnline) lines.set(footerSlot++, "§7Online: §f" + Bukkit.getOnlinePlayers().size());
            if (showIp) lines.set(footerSlot, "§7IP: §f" + ip);
        } else {
            int slot = firstEmpty(lines, 3);
            if (showOnline && slot < MAX_LINES) lines.set(slot++, "§7Online: §f" + Bukkit.getOnlinePlayers().size());
            if (showIp && slot < MAX_LINES) lines.set(slot, "§7IP: §f" + ip);
        }
        for (int index = 0; index < MAX_LINES; index++) {
            setLine(board.getTeam("line" + index), index < lines.size() ? lines.get(index) : "");
        }
        if (plugin.getConfig().getBoolean("debug.scoreboard", false)) {
            plugin.getLogger().info("[Scoreboard] player=" + player.getName() + " lines=" + lines.size());
        }
    }

    private void appendQuestLines(Player player, List<String> lines, int start, int endExclusive) {
        int remaining = Math.max(0, Math.min(8,
                plugin.getConfig().getInt("scoreboard.maxTrackedQuestLines", 8)));
        int slot = start;
        for (String questId : quests.getTracked(player.getUniqueId())) {
            if (remaining <= 0 || slot >= endExclusive) break;
            QuestDefinition definition = quests.def(questId);
            if (definition == null || quests.isCompleted(player.getUniqueId(), questId)) continue;
            lines.set(slot++, "§b" + shorten(definition.title(), 24));
            remaining--;
            for (QuestObjectiveDefinition objective : quests.currentObjectives(player.getUniqueId(), questId)) {
                if (remaining <= 0 || slot >= endExclusive) break;
                int current = quests.getDisplayObjectiveAmount(player, questId, objective);
                lines.set(slot++, "§f" + shorten(objective.displayName(), 19)
                        + ": " + current + "/" + objective.requiredAmount());
                remaining--;
            }
        }
    }

    private int firstEmpty(List<String> lines, int start) {
        for (int slot = start; slot < lines.size(); slot++) {
            if (lines.get(slot).isEmpty()) return slot;
        }
        return lines.size();
    }

    private String shorten(String value, int max) {
        return value.length() <= max ? value : value.substring(0, Math.max(1, max - 1)) + "…";
    }

    private String entry(int index) { return "§" + Integer.toHexString(index) + "§r"; }

    private void setLine(Team team, String text) {
        if (team == null) return;
        String value = text == null ? "" : text;
        team.setPrefix(value.substring(0, Math.min(64, value.length())));
        team.setSuffix(value.length() > 64 ? value.substring(64, Math.min(128, value.length())) : "");
    }
}
