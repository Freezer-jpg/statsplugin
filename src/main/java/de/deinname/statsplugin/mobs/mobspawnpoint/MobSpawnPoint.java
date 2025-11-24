package de.deinname.statsplugin.mobs.mobspawnpoint;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;

public class MobSpawnPoint {

    private final String id;

    private String mobId;
    private int level;

    private String worldName;
    private double x, y, z;

    private double homeRadius;
    private double leashRadius;

    private int maxAlive;
    private int respawnDelaySeconds;

    /** AI profile: "vanilla" | "wild_boar" */
    private String aiProfile;

    /** Assist behavior: "vanilla" | "custom" | "off" */
    private String assistMode;

    /** Used only when assistMode == "custom" */
    private double assistRange;

    private boolean enabled;

    public MobSpawnPoint(
            String id,
            String mobId,
            int level,
            String worldName,
            double x, double y, double z,
            double homeRadius,
            double leashRadius,
            int maxAlive,
            int respawnDelaySeconds,
            String aiProfile,
            String assistMode,
            double assistRange,
            boolean enabled
    ) {
        this.id = id;
        this.mobId = mobId;
        this.level = level;

        this.worldName = worldName;
        this.x = x;
        this.y = y;
        this.z = z;

        this.homeRadius = homeRadius;
        this.leashRadius = leashRadius;

        this.maxAlive = maxAlive;
        this.respawnDelaySeconds = respawnDelaySeconds;

        this.aiProfile = normalizeAi(aiProfile);
        this.assistMode = normalizeAssist(assistMode);
        this.assistRange = assistRange > 0 ? assistRange : 12.0;

        this.enabled = enabled;
    }

    /** Backwards compatible constructor (older YAML / code) */
    public MobSpawnPoint(
            String id,
            String mobId,
            int level,
            String worldName,
            double x, double y, double z,
            double homeRadius,
            double leashRadius,
            int maxAlive,
            int respawnDelaySeconds,
            boolean enabled
    ) {
        this(id, mobId, level, worldName, x, y, z, homeRadius, leashRadius, maxAlive, respawnDelaySeconds,
                "vanilla", "vanilla", 12.0, enabled);
    }

    private String normalizeAi(String s) {
        if (s == null || s.isBlank()) return "vanilla";
        s = s.trim().toLowerCase();
        if (!s.equals("vanilla") && !s.equals("wild_boar")) return "vanilla";
        return s;
    }

    private String normalizeAssist(String s) {
        if (s == null || s.isBlank()) return "vanilla";
        s = s.trim().toLowerCase();
        if (!s.equals("vanilla") && !s.equals("custom") && !s.equals("off")) return "vanilla";
        return s;
    }

    public String id() { return id; }

    public String mobId() { return mobId; }
    public int level() { return level; }

    public String worldName() { return worldName; }
    public double x() { return x; }
    public double y() { return y; }
    public double z() { return z; }

    public double homeRadius() { return homeRadius; }
    public double leashRadius() { return leashRadius; }

    public int maxAlive() { return maxAlive; }
    public int respawnDelaySeconds() { return respawnDelaySeconds; }

    public String aiProfile() { return normalizeAi(aiProfile); }
    public String assistMode() { return normalizeAssist(assistMode); }
    public double assistRange() { return assistRange; }

    public boolean enabled() { return enabled; }

    public void setMobId(String mobId) { this.mobId = mobId; }
    public void setLevel(int level) { this.level = level; }

    public void setWorldName(String worldName) { this.worldName = worldName; }
    public void setCenter(double x, double y, double z) { this.x = x; this.y = y; this.z = z; }

    public void setHomeRadius(double homeRadius) { this.homeRadius = homeRadius; }
    public void setLeashRadius(double leashRadius) { this.leashRadius = leashRadius; }

    public void setMaxAlive(int maxAlive) { this.maxAlive = maxAlive; }
    public void setRespawnDelaySeconds(int respawnDelaySeconds) { this.respawnDelaySeconds = respawnDelaySeconds; }

    public void setAiProfile(String aiProfile) { this.aiProfile = normalizeAi(aiProfile); }
    public void setAssistMode(String assistMode) { this.assistMode = normalizeAssist(assistMode); }
    public void setAssistRange(double assistRange) { this.assistRange = assistRange > 0 ? assistRange : 12.0; }

    public void setEnabled(boolean enabled) { this.enabled = enabled; }

    public Location centerOrNull() {
        if (worldName == null) return null;
        World w = Bukkit.getWorld(worldName);
        if (w == null) return null;
        return new Location(w, x, y, z);
    }
}
