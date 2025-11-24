package de.deinname.statsplugin.db;

import de.deinname.statsplugin.core.PerformanceMonitor;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.sql.*;
import java.util.Optional;
import java.util.UUID;
import java.util.logging.Level;

/**
 * Kleine, robuste SQLite-DB-Hülle.
 *
 * Ziel: minimal-invasiv für das bestehende Plugin.
 * - Keine Connection-Pools
 * - Pro Operation eine Connection (threadsicher)
 * - Schema wird automatisch angelegt
 */
public final class SQLiteDatabase {

    private final JavaPlugin plugin;
    private final File dbFile;
    private final String jdbcUrl;
    private final PerformanceMonitor performance;

    public SQLiteDatabase(JavaPlugin plugin, File dbFile) {
        this.plugin = plugin;
        this.dbFile = dbFile;
        this.jdbcUrl = "jdbc:sqlite:" + dbFile.getAbsolutePath();
        this.performance = new PerformanceMonitor(plugin);
    }

    public void init() {
        try {
            dbFile.getParentFile().mkdirs();
        } catch (Exception ignored) {}

        try (Connection c = open()) {
            try (Statement st = c.createStatement()) {
                // Performance/Robustheit
                st.execute("PRAGMA journal_mode=WAL");
                st.execute("PRAGMA synchronous=NORMAL");
                st.execute("PRAGMA foreign_keys=ON");

                // Minimal-Schema für Player Persistenz
                st.execute("CREATE TABLE IF NOT EXISTS players (" +
                        "uuid TEXT PRIMARY KEY," +
                        "name TEXT NOT NULL," +
                        "last_seen INTEGER NOT NULL" +
                        ")");

                st.execute("CREATE TABLE IF NOT EXISTS player_stats (" +
                        "uuid TEXT PRIMARY KEY," +
                        "damage REAL NOT NULL," +
                        "crit_chance REAL NOT NULL," +
                        "crit_damage REAL NOT NULL," +
                        "attack_speed REAL NOT NULL," +
                        "range REAL NOT NULL," +
                        "health REAL NOT NULL," +
                        "armor REAL NOT NULL," +
                        "mana REAL NOT NULL," +
                        "mana_regen REAL NOT NULL," +
                        "health_regen REAL NOT NULL," +
                        "speed REAL NOT NULL," +
                        "current_health REAL NOT NULL," +
                        "last_saved INTEGER NOT NULL" +
                        ")");

                st.execute("CREATE TABLE IF NOT EXISTS player_level (" +
                        "uuid TEXT PRIMARY KEY," +
                        "level INTEGER NOT NULL," +
                        "xp REAL NOT NULL," +
                        "skill_points INTEGER NOT NULL," +
                        "last_saved INTEGER NOT NULL" +
                        ")");

                st.execute("CREATE TABLE IF NOT EXISTS player_coins (" +
                        "uuid TEXT PRIMARY KEY," +
                        "bronze INTEGER NOT NULL," +
                        "last_saved INTEGER NOT NULL" +
                        ")");

                // --- Auction House ---
                st.execute("CREATE TABLE IF NOT EXISTS ah_listings (" +
                        "listing_id INTEGER PRIMARY KEY AUTOINCREMENT," +
                        "seller_uuid TEXT NOT NULL," +
                        "seller_name TEXT NOT NULL," +
                        "price_bronze INTEGER NOT NULL," +
                        "created_at INTEGER NOT NULL," +
                        "expires_at INTEGER NOT NULL," +
                        "status TEXT NOT NULL," +
                        "buyer_uuid TEXT," +
                        "buyer_name TEXT," +
                        "sold_at INTEGER" +
                        ")");

                st.execute("CREATE INDEX IF NOT EXISTS idx_ah_listings_status ON ah_listings(status)");
                st.execute("CREATE INDEX IF NOT EXISTS idx_ah_listings_expires ON ah_listings(expires_at)");
                st.execute("CREATE INDEX IF NOT EXISTS idx_ah_listings_seller_status ON ah_listings(seller_uuid, status)");
                st.execute("CREATE INDEX IF NOT EXISTS idx_ah_listings_status_expires ON ah_listings(status, expires_at)");
                st.execute("CREATE INDEX IF NOT EXISTS idx_ah_listings_status_price ON ah_listings(status, price_bronze)");
                st.execute("CREATE INDEX IF NOT EXISTS idx_ah_listings_status_created ON ah_listings(status, created_at)");

                st.execute("CREATE TABLE IF NOT EXISTS ah_items (" +
                        "listing_id INTEGER PRIMARY KEY," +
                        "item_blob BLOB NOT NULL," +
                        "material TEXT," +
                        "display_name TEXT" +
                        ")");
                st.execute("CREATE INDEX IF NOT EXISTS idx_ah_items_material ON ah_items(material)");
                st.execute("CREATE INDEX IF NOT EXISTS idx_ah_items_display_name ON ah_items(display_name)");

                st.execute("CREATE TABLE IF NOT EXISTS ah_mailbox (" +
                        "entry_id INTEGER PRIMARY KEY AUTOINCREMENT," +
                        "owner_uuid TEXT NOT NULL," +
                        "owner_name TEXT NOT NULL," +
                        "type TEXT NOT NULL," +
                        "item_blob BLOB," +
                        "coins_bronze INTEGER," +
                        "note TEXT," +
                        "created_at INTEGER NOT NULL," +
                        "claimed_at INTEGER" +
                        ")");

                st.execute("CREATE INDEX IF NOT EXISTS idx_ah_mailbox_owner_claimed ON ah_mailbox(owner_uuid, claimed_at)");
            }
        } catch (SQLException e) {
            plugin.getLogger().log(Level.SEVERE, "[DB] Konnte SQLite nicht initialisieren: " + dbFile.getAbsolutePath(), e);
        }
    }

    public Connection open() throws SQLException {
        performance.warnMainThreadSqlite("open connection");
        return DriverManager.getConnection(jdbcUrl);
    }

    public void upsertPlayerMeta(UUID uuid, String name) {
        long now = System.currentTimeMillis();
        String sql = "INSERT INTO players(uuid,name,last_seen) VALUES(?,?,?) " +
                "ON CONFLICT(uuid) DO UPDATE SET name=excluded.name, last_seen=excluded.last_seen";
        try (Connection c = open(); PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setString(1, uuid.toString());
            ps.setString(2, name == null ? "" : name);
            ps.setLong(3, now);
            ps.executeUpdate();
        } catch (SQLException e) {
            plugin.getLogger().log(Level.WARNING, "[DB] upsertPlayerMeta fehlgeschlagen für " + uuid, e);
        }
    }

    // ---- Stats ----

    public Optional<PlayerStatsRow> loadStats(UUID uuid) {
        String sql = "SELECT damage,crit_chance,crit_damage,attack_speed,range,health,armor,mana,mana_regen,health_regen,speed,current_health " +
                "FROM player_stats WHERE uuid=?";
        try (Connection c = open(); PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setString(1, uuid.toString());
            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next()) return Optional.empty();
                return Optional.of(new PlayerStatsRow(
                        rs.getDouble(1), rs.getDouble(2), rs.getDouble(3), rs.getDouble(4),
                        rs.getDouble(5), rs.getDouble(6), rs.getDouble(7), rs.getDouble(8),
                        rs.getDouble(9), rs.getDouble(10), rs.getDouble(11), rs.getDouble(12)
                ));
            }
        } catch (SQLException e) {
            plugin.getLogger().log(Level.WARNING, "[DB] loadStats fehlgeschlagen für " + uuid, e);
            return Optional.empty();
        }
    }

    public void saveStats(UUID uuid, PlayerStatsRow row) {
        long now = System.currentTimeMillis();
        String sql = "INSERT INTO player_stats(uuid,damage,crit_chance,crit_damage,attack_speed,range,health,armor,mana,mana_regen,health_regen,speed,current_health,last_saved) " +
                "VALUES(?,?,?,?,?,?,?,?,?,?,?,?,?,?) " +
                "ON CONFLICT(uuid) DO UPDATE SET " +
                "damage=excluded.damage, crit_chance=excluded.crit_chance, crit_damage=excluded.crit_damage, " +
                "attack_speed=excluded.attack_speed, range=excluded.range, health=excluded.health, armor=excluded.armor, " +
                "mana=excluded.mana, mana_regen=excluded.mana_regen, health_regen=excluded.health_regen, speed=excluded.speed, " +
                "current_health=excluded.current_health, last_saved=excluded.last_saved";
        try (Connection c = open(); PreparedStatement ps = c.prepareStatement(sql)) {
            int i = 1;
            ps.setString(i++, uuid.toString());
            ps.setDouble(i++, row.damage);
            ps.setDouble(i++, row.critChance);
            ps.setDouble(i++, row.critDamage);
            ps.setDouble(i++, row.attackSpeed);
            ps.setDouble(i++, row.range);
            ps.setDouble(i++, row.health);
            ps.setDouble(i++, row.armor);
            ps.setDouble(i++, row.mana);
            ps.setDouble(i++, row.manaRegen);
            ps.setDouble(i++, row.healthRegen);
            ps.setDouble(i++, row.speed);
            ps.setDouble(i++, row.currentHealth);
            ps.setLong(i, now);
            ps.executeUpdate();
        } catch (SQLException e) {
            plugin.getLogger().log(Level.WARNING, "[DB] saveStats fehlgeschlagen für " + uuid, e);
        }
    }

    // ---- Level ----

    public Optional<PlayerLevelRow> loadLevel(UUID uuid) {
        String sql = "SELECT level,xp,skill_points FROM player_level WHERE uuid=?";
        try (Connection c = open(); PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setString(1, uuid.toString());
            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next()) return Optional.empty();
                return Optional.of(new PlayerLevelRow(rs.getInt(1), rs.getDouble(2), rs.getInt(3)));
            }
        } catch (SQLException e) {
            plugin.getLogger().log(Level.WARNING, "[DB] loadLevel fehlgeschlagen für " + uuid, e);
            return Optional.empty();
        }
    }

    public void saveLevel(UUID uuid, PlayerLevelRow row) {
        long now = System.currentTimeMillis();
        String sql = "INSERT INTO player_level(uuid,level,xp,skill_points,last_saved) VALUES(?,?,?,?,?) " +
                "ON CONFLICT(uuid) DO UPDATE SET level=excluded.level, xp=excluded.xp, skill_points=excluded.skill_points, last_saved=excluded.last_saved";
        try (Connection c = open(); PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setString(1, uuid.toString());
            ps.setInt(2, row.level);
            ps.setDouble(3, row.xp);
            ps.setInt(4, row.skillPoints);
            ps.setLong(5, now);
            ps.executeUpdate();
        } catch (SQLException e) {
            plugin.getLogger().log(Level.WARNING, "[DB] saveLevel fehlgeschlagen für " + uuid, e);
        }
    }

    // ---- Coins ----

    public long loadBronze(UUID uuid) {
        String sql = "SELECT bronze FROM player_coins WHERE uuid=?";
        try (Connection c = open(); PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setString(1, uuid.toString());
            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next()) return 0L;
                return rs.getLong(1);
            }
        } catch (SQLException e) {
            plugin.getLogger().log(Level.WARNING, "[DB] loadBronze fehlgeschlagen für " + uuid, e);
            return 0L;
        }
    }

    public void saveBronze(UUID uuid, long bronze) {
        long now = System.currentTimeMillis();
        String sql = "INSERT INTO player_coins(uuid,bronze,last_saved) VALUES(?,?,?) " +
                "ON CONFLICT(uuid) DO UPDATE SET bronze=excluded.bronze, last_saved=excluded.last_saved";
        try (Connection c = open(); PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setString(1, uuid.toString());
            ps.setLong(2, Math.max(0L, bronze));
            ps.setLong(3, now);
            ps.executeUpdate();
        } catch (SQLException e) {
            plugin.getLogger().log(Level.WARNING, "[DB] saveBronze fehlgeschlagen für " + uuid, e);
        }
    }

    public record PlayerStatsRow(
            double damage,
            double critChance,
            double critDamage,
            double attackSpeed,
            double range,
            double health,
            double armor,
            double mana,
            double manaRegen,
            double healthRegen,
            double speed,
            double currentHealth
    ) {}

    public record PlayerLevelRow(int level, double xp, int skillPoints) {}
}
