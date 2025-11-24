package de.deinname.statsplugin.teleporters;

import de.deinname.statsplugin.StatsManager;
import de.deinname.statsplugin.quests.QuestDefinition;
import de.deinname.statsplugin.quests.QuestManager;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;

public final class TeleporterAccessService {
    public enum Method {
        RIGHT_CLICK,
        QUEST,
        ADMIN,
        AUTO_DISCOVER
    }

    private final JavaPlugin plugin;
    private final TeleporterManager teleporters;
    private final TeleporterProgressStorage progress;
    private final StatsManager stats;
    private final QuestManager quests;

    public TeleporterAccessService(JavaPlugin plugin, TeleporterManager teleporters,
                                   TeleporterProgressStorage progress, StatsManager stats,
                                   QuestManager quests) {
        this.plugin = plugin;
        this.teleporters = teleporters;
        this.progress = progress;
        this.stats = stats;
        this.quests = quests;
    }

    public Result unlock(Player player, String teleporterId, Method method) {
        TeleporterPoint point = teleporters.getById(teleporterId).orElse(null);
        if (point == null) return Result.failed("Unknown teleporter.");
        boolean alreadyUnlocked = progress.isUnlocked(player, teleporterId);
        debug(player, point, method, "attempt alreadyUnlocked=" + alreadyUnlocked);
        if (alreadyUnlocked) return Result.success(false);
        if (!point.enabled() || point.unlockMode() == TeleporterPoint.UnlockMode.DISABLED) {
            return Result.failed("This teleporter is disabled.");
        }
        if (!methodAllowed(point, method)) {
            return Result.failed(methodMessage(point, method));
        }
        String requirementFailure = requirementFailure(player, point);
        if (requirementFailure != null && method != Method.ADMIN) {
            debug(player, point, method, "requirements failed=" + requirementFailure);
            return Result.failed(requirementFailure);
        }
        boolean added = progress.unlock(player, teleporterId);
        debug(player, point, method, "success newlyUnlocked=" + added);
        if (added && quests.integrations() != null) {
            quests.integrations().teleporterUnlocked(player, teleporterId);
        }
        return Result.success(added);
    }

    public boolean canUse(Player player, TeleporterPoint point) {
        return point != null && point.enabled()
                && point.unlockMode() != TeleporterPoint.UnlockMode.DISABLED
                && progress.isUnlocked(player, point.id());
    }

    public Result canUnlock(Player player, String teleporterId, Method method) {
        TeleporterPoint point = teleporters.getById(teleporterId).orElse(null);
        if (point == null) return Result.failed("Unknown teleporter.");
        if (progress.isUnlocked(player, teleporterId)) return Result.success(false);
        if (!point.enabled() || point.unlockMode() == TeleporterPoint.UnlockMode.DISABLED) {
            return Result.failed("This teleporter is disabled.");
        }
        if (!methodAllowed(point, method)) return Result.failed(methodMessage(point, method));
        String failure = requirementFailure(player, point);
        if (failure != null && method != Method.ADMIN) return Result.failed(failure);
        return Result.success(false);
    }

    private boolean methodAllowed(TeleporterPoint point, Method method) {
        return switch (method) {
            case RIGHT_CLICK -> point.allowRightClickUnlock()
                    && point.unlockMode() == TeleporterPoint.UnlockMode.RIGHT_CLICK;
            case AUTO_DISCOVER -> point.allowRightClickUnlock()
                    && point.unlockMode() == TeleporterPoint.UnlockMode.AUTO_DISCOVER;
            case QUEST -> point.allowQuestUnlock()
                    && point.unlockMode() != TeleporterPoint.UnlockMode.DISABLED
                    && (point.unlockMode() != TeleporterPoint.UnlockMode.ADMIN_ONLY
                    || point.allowQuestUnlock());
            case ADMIN -> point.allowAdminUnlock();
        };
    }

    private String methodMessage(TeleporterPoint point, Method method) {
        if (method == Method.RIGHT_CLICK && point.unlockMode() == TeleporterPoint.UnlockMode.QUEST_ONLY) {
            return "This teleporter must be unlocked through a quest.";
        }
        if (method == Method.RIGHT_CLICK && point.unlockMode() == TeleporterPoint.UnlockMode.ADMIN_ONLY) {
            return "This teleporter can only be unlocked by an administrator.";
        }
        return "This unlock method is disabled for this teleporter.";
    }

    private String requirementFailure(Player player, TeleporterPoint point) {
        int level = stats == null ? 1 : stats.getLevel(player).getLevel();
        if (level < point.requiredLevel()) return "Required level: " + point.requiredLevel();
        if (point.requiredQuest() != null) {
            boolean matches = switch (point.requiredQuestState() == null
                    ? TeleporterPoint.RequiredQuestState.COMPLETED
                    : point.requiredQuestState()) {
                case ACTIVE -> quests.isActive(player.getUniqueId(), point.requiredQuest());
                case READY_TO_CLAIM -> quests.isReadyToClaim(player.getUniqueId(), point.requiredQuest());
                case COMPLETED -> quests.isCompleted(player.getUniqueId(), point.requiredQuest());
            };
            if (!matches) {
                QuestDefinition definition = quests.def(point.requiredQuest());
                return "Required quest: " + (definition == null ? point.requiredQuest() : definition.title());
            }
        }
        for (String questId : point.completedQuests()) {
            if (!quests.isCompleted(player.getUniqueId(), questId)) {
                QuestDefinition definition = quests.def(questId);
                return "Required quest: " + (definition == null ? questId : definition.title());
            }
        }
        return null;
    }

    private void debug(Player player, TeleporterPoint point, Method method, String message) {
        if (plugin.getConfig().getBoolean("debug.teleporters", false)) {
            plugin.getLogger().info("[Teleporters] player=" + player.getName() + " teleporter="
                    + point.id() + " method=" + method + " " + message);
        }
    }

    public record Result(boolean success, boolean newlyUnlocked, String message) {
        public static Result success(boolean newlyUnlocked) {
            return new Result(true, newlyUnlocked, null);
        }

        public static Result failed(String message) {
            return new Result(false, false, message);
        }
    }
}
