package de.deinname.statsplugin.auction;

import de.deinname.statsplugin.db.SQLiteDatabase;
import org.bukkit.Material;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.java.JavaPlugin;

import java.sql.*;
import java.util.*;
import java.util.logging.Level;

public final class AuctionHouseRepository {

    public static final long DEFAULT_DURATION_MS = 1000L * 60 * 60 * 24; // 24h

    private final JavaPlugin plugin;
    private final SQLiteDatabase db;

    public AuctionHouseRepository(JavaPlugin plugin, SQLiteDatabase db) {
        this.plugin = plugin;
        this.db = db;
    }

    public enum SortMode {
        NEWEST,
        PRICE_ASC,
        PRICE_DESC
    }

    public long loadBronze(UUID uuid) {
        try (Connection c = db.open();
             PreparedStatement ps = c.prepareStatement("SELECT bronze FROM player_coins WHERE uuid=?")) {
            ps.setString(1, uuid.toString());
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? rs.getLong(1) : 0L;
            }
        } catch (Exception e) {
            return 0L;
        }
    }

    public record Listing(
            long id,
            UUID sellerUuid,
            String sellerName,
            long priceBronze,
            long createdAt,
            long expiresAt,
            String status,
            ItemStack item
    ) {}

    public record MailEntry(
            long id,
            UUID ownerUuid,
            String type, // ITEM | COINS
            ItemStack item,
            Long coinsBronze,
            String note
    ) {}

    // ---------------- Schema ensure (call once in manager) ----------------

    public void ensureTables() {
        try (Connection c = db.open(); Statement st = c.createStatement()) {
            st.executeUpdate("""
                CREATE TABLE IF NOT EXISTS ah_listings(
                  listing_id INTEGER PRIMARY KEY AUTOINCREMENT,
                  seller_uuid TEXT NOT NULL,
                  seller_name TEXT NOT NULL,
                  price_bronze INTEGER NOT NULL,
                  created_at INTEGER NOT NULL,
                  expires_at INTEGER NOT NULL,
                  status TEXT NOT NULL,
                  buyer_uuid TEXT,
                  buyer_name TEXT,
                  sold_at INTEGER
                )
            """);
            st.executeUpdate("""
                CREATE TABLE IF NOT EXISTS ah_items(
                  listing_id INTEGER PRIMARY KEY,
                  item_blob BLOB NOT NULL,
                  material TEXT,
                  display_name TEXT
                )
            """);
            st.executeUpdate("CREATE INDEX IF NOT EXISTS idx_ah_listings_seller_status ON ah_listings(seller_uuid, status)");
            st.executeUpdate("CREATE INDEX IF NOT EXISTS idx_ah_listings_status_expires ON ah_listings(status, expires_at)");
            st.executeUpdate("CREATE INDEX IF NOT EXISTS idx_ah_listings_status_price ON ah_listings(status, price_bronze)");
            st.executeUpdate("CREATE INDEX IF NOT EXISTS idx_ah_listings_status_created ON ah_listings(status, created_at)");
            st.executeUpdate("CREATE INDEX IF NOT EXISTS idx_ah_items_material ON ah_items(material)");
            st.executeUpdate("CREATE INDEX IF NOT EXISTS idx_ah_items_display_name ON ah_items(display_name)");
            st.executeUpdate("""
                CREATE TABLE IF NOT EXISTS ah_mailbox(
                  entry_id INTEGER PRIMARY KEY AUTOINCREMENT,
                  owner_uuid TEXT NOT NULL,
                  owner_name TEXT NOT NULL,
                  type TEXT NOT NULL,
                  item_blob BLOB,
                  coins_bronze INTEGER,
                  note TEXT,
                  created_at INTEGER NOT NULL,
                  claimed_at INTEGER
                )
            """);
            st.executeUpdate("CREATE INDEX IF NOT EXISTS idx_ah_mailbox_owner_claimed ON ah_mailbox(owner_uuid, claimed_at)");
        } catch (Exception e) {
            plugin.getLogger().log(Level.SEVERE, "[AH] ensureTables failed", e);
        }
    }

    // ---------------- Listing create ----------------

    public long createListing(UUID sellerUuid, String sellerName, ItemStack item, long priceBronze, long durationMs) {
        Objects.requireNonNull(item, "item");
        if (item.getType() == Material.AIR) throw new IllegalArgumentException("AIR");
        if (priceBronze <= 0) throw new IllegalArgumentException("price");

        long now = System.currentTimeMillis();
        long expires = now + Math.max(1000L * 60, durationMs);

        byte[] blob = ItemSerialization.serialize(item);
        String material = item.getType().name();
        String display = ItemSerialization.safeDisplayName(item);

        try (Connection c = db.open()) {
            c.setAutoCommit(false);

            long listingId;
            try (PreparedStatement ps = c.prepareStatement(
                    "INSERT INTO ah_listings(seller_uuid,seller_name,price_bronze,created_at,expires_at,status) VALUES(?,?,?,?,?,?)",
                    Statement.RETURN_GENERATED_KEYS)) {
                ps.setString(1, sellerUuid.toString());
                ps.setString(2, sellerName == null ? "" : sellerName);
                ps.setLong(3, priceBronze);
                ps.setLong(4, now);
                ps.setLong(5, expires);
                ps.setString(6, "ACTIVE");
                ps.executeUpdate();
                try (ResultSet rs = ps.getGeneratedKeys()) {
                    rs.next();
                    listingId = rs.getLong(1);
                }
            }

            try (PreparedStatement ps = c.prepareStatement(
                    "INSERT INTO ah_items(listing_id,item_blob,material,display_name) VALUES(?,?,?,?)")) {
                ps.setLong(1, listingId);
                ps.setBytes(2, blob);
                ps.setString(3, material);
                ps.setString(4, display);
                ps.executeUpdate();
            }

            c.commit();
            return listingId;
        } catch (Exception e) {
            plugin.getLogger().log(Level.WARNING, "[AH] createListing failed", e);
            throw new RuntimeException(e);
        }
    }

    // ---------------- Browse / Search / Sort ----------------

    public int countActive(String query) {
        boolean hasQ = query != null && !query.isBlank();
        String sql = hasQ
                ? "SELECT COUNT(*) FROM ah_listings l JOIN ah_items i ON i.listing_id=l.listing_id WHERE l.status='ACTIVE' AND (LOWER(i.material) LIKE ? OR LOWER(i.display_name) LIKE ?)"
                : "SELECT COUNT(*) FROM ah_listings WHERE status='ACTIVE'";

        try (Connection c = db.open(); PreparedStatement ps = c.prepareStatement(sql)) {
            if (hasQ) {
                String q = "%" + query.toLowerCase(Locale.ROOT) + "%";
                ps.setString(1, q);
                ps.setString(2, q);
            }
            try (ResultSet rs = ps.executeQuery()) {
                rs.next();
                return rs.getInt(1);
            }
        } catch (Exception e) {
            return 0;
        }
    }

    public List<Listing> loadActivePage(int page, int pageSize, SortMode sort, String query) {
        int offset = Math.max(0, page) * pageSize;
        boolean hasQ = query != null && !query.isBlank();

        String order = switch (sort) {
            case PRICE_ASC -> "l.price_bronze ASC";
            case PRICE_DESC -> "l.price_bronze DESC";
            default -> "l.created_at DESC";
        };

        String whereQ = hasQ
                ? " AND (LOWER(i.material) LIKE ? OR LOWER(i.display_name) LIKE ?)"
                : "";

        String sql = """
            SELECT l.listing_id,l.seller_uuid,l.seller_name,l.price_bronze,l.created_at,l.expires_at,l.status,i.item_blob
            FROM ah_listings l JOIN ah_items i ON i.listing_id=l.listing_id
            WHERE l.status='ACTIVE'
            """ + whereQ + " ORDER BY " + order + " LIMIT ? OFFSET ?";

        List<Listing> out = new ArrayList<>();
        try (Connection c = db.open(); PreparedStatement ps = c.prepareStatement(sql)) {
            int idx = 1;
            if (hasQ) {
                String q = "%" + query.toLowerCase(Locale.ROOT) + "%";
                ps.setString(idx++, q);
                ps.setString(idx++, q);
            }
            ps.setInt(idx++, pageSize);
            ps.setInt(idx, offset);

            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    long id = rs.getLong(1);
                    UUID seller = UUID.fromString(rs.getString(2));
                    String sellerName = rs.getString(3);
                    long price = rs.getLong(4);
                    long created = rs.getLong(5);
                    long expires = rs.getLong(6);
                    String status = rs.getString(7);
                    ItemStack item = ItemSerialization.deserialize(rs.getBytes(8));
                    out.add(new Listing(id, seller, sellerName, price, created, expires, status, item));
                }
            }
        } catch (Exception e) {
            plugin.getLogger().warning("[AH] loadActivePage failed: " + e.getMessage());
        }
        return out;
    }

    public int countMyActive(UUID sellerUuid, String query) {
        boolean hasQ = query != null && !query.isBlank();
        String sql = hasQ
                ? "SELECT COUNT(*) FROM ah_listings l JOIN ah_items i ON i.listing_id=l.listing_id WHERE l.status='ACTIVE' AND l.seller_uuid=? AND (LOWER(i.material) LIKE ? OR LOWER(i.display_name) LIKE ?)"
                : "SELECT COUNT(*) FROM ah_listings WHERE status='ACTIVE' AND seller_uuid=?";

        try (Connection c = db.open(); PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setString(1, sellerUuid.toString());
            if (hasQ) {
                String q = "%" + query.toLowerCase(Locale.ROOT) + "%";
                ps.setString(2, q);
                ps.setString(3, q);
            }
            try (ResultSet rs = ps.executeQuery()) {
                rs.next();
                return rs.getInt(1);
            }
        } catch (Exception e) {
            return 0;
        }
    }

    public List<Listing> loadMyActivePage(UUID sellerUuid, int page, int pageSize, SortMode sort, String query) {
        int offset = Math.max(0, page) * pageSize;
        boolean hasQ = query != null && !query.isBlank();

        String order = switch (sort) {
            case PRICE_ASC -> "l.price_bronze ASC";
            case PRICE_DESC -> "l.price_bronze DESC";
            default -> "l.created_at DESC";
        };

        String whereQ = hasQ
                ? " AND (LOWER(i.material) LIKE ? OR LOWER(i.display_name) LIKE ?)"
                : "";

        String sql = """
            SELECT l.listing_id,l.seller_uuid,l.seller_name,l.price_bronze,l.created_at,l.expires_at,l.status,i.item_blob
            FROM ah_listings l JOIN ah_items i ON i.listing_id=l.listing_id
            WHERE l.status='ACTIVE' AND l.seller_uuid=?
            """ + whereQ + " ORDER BY " + order + " LIMIT ? OFFSET ?";

        List<Listing> out = new ArrayList<>();
        try (Connection c = db.open(); PreparedStatement ps = c.prepareStatement(sql)) {
            int idx = 1;
            ps.setString(idx++, sellerUuid.toString());
            if (hasQ) {
                String q = "%" + query.toLowerCase(Locale.ROOT) + "%";
                ps.setString(idx++, q);
                ps.setString(idx++, q);
            }
            ps.setInt(idx++, pageSize);
            ps.setInt(idx, offset);

            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    long id = rs.getLong(1);
                    UUID seller = UUID.fromString(rs.getString(2));
                    String sellerName = rs.getString(3);
                    long price = rs.getLong(4);
                    long created = rs.getLong(5);
                    long expires = rs.getLong(6);
                    String status = rs.getString(7);
                    ItemStack item = ItemSerialization.deserialize(rs.getBytes(8));
                    out.add(new Listing(id, seller, sellerName, price, created, expires, status, item));
                }
            }
        } catch (Exception e) {
            plugin.getLogger().warning("[AH] loadMyActivePage failed: " + e.getMessage());
        }
        return out;
    }

    public Optional<Listing> loadListing(long listingId) {
        String sql = """
            SELECT l.listing_id,l.seller_uuid,l.seller_name,l.price_bronze,l.created_at,l.expires_at,l.status,i.item_blob
            FROM ah_listings l JOIN ah_items i ON i.listing_id=l.listing_id
            WHERE l.listing_id=?
        """;
        try (Connection c = db.open(); PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setLong(1, listingId);
            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next()) return Optional.empty();
                long id = rs.getLong(1);
                UUID seller = UUID.fromString(rs.getString(2));
                String sellerName = rs.getString(3);
                long price = rs.getLong(4);
                long created = rs.getLong(5);
                long expires = rs.getLong(6);
                String status = rs.getString(7);
                ItemStack item = ItemSerialization.deserialize(rs.getBytes(8));
                return Optional.of(new Listing(id, seller, sellerName, price, created, expires, status, item));
            }
        } catch (Exception e) {
            return Optional.empty();
        }
    }

    // ---------------- Buy (atomic) ----------------

    public enum BuyResult { OK, NOT_FOUND, NOT_ACTIVE, EXPIRED, SELF_BUY, NOT_ENOUGH_COINS, CONFLICT, ERROR }

    public BuyResult buyListing(long listingId, UUID buyerUuid, String buyerName) {
        long now = System.currentTimeMillis();

        try (Connection c = db.open()) {
            c.setAutoCommit(false);

            Listing listing;
            try (PreparedStatement ps = c.prepareStatement(
                    "SELECT l.seller_uuid,l.seller_name,l.price_bronze,l.expires_at,l.status,i.item_blob " +
                            "FROM ah_listings l JOIN ah_items i ON i.listing_id=l.listing_id WHERE l.listing_id=?")) {
                ps.setLong(1, listingId);
                try (ResultSet rs = ps.executeQuery()) {
                    if (!rs.next()) {
                        c.rollback();
                        return BuyResult.NOT_FOUND;
                    }
                    UUID seller = UUID.fromString(rs.getString(1));
                    String sellerName = rs.getString(2);
                    long price = rs.getLong(3);
                    long expiresAt = rs.getLong(4);
                    String status = rs.getString(5);
                    ItemStack item = ItemSerialization.deserialize(rs.getBytes(6));
                    listing = new Listing(listingId, seller, sellerName, price, 0, expiresAt, status, item);
                }
            }

            if (!"ACTIVE".equalsIgnoreCase(listing.status())) {
                c.rollback();
                return BuyResult.NOT_ACTIVE;
            }
            if (listing.expiresAt() <= now) {
                c.rollback();
                return BuyResult.EXPIRED;
            }
            if (listing.sellerUuid().equals(buyerUuid)) {
                c.rollback();
                return BuyResult.SELF_BUY;
            }

            long buyerBronze;
            try (PreparedStatement ps = c.prepareStatement("SELECT bronze FROM player_coins WHERE uuid=?")) {
                ps.setString(1, buyerUuid.toString());
                try (ResultSet rs = ps.executeQuery()) {
                    buyerBronze = rs.next() ? rs.getLong(1) : 0L;
                }
            }
            if (buyerBronze < listing.priceBronze()) {
                c.rollback();
                return BuyResult.NOT_ENOUGH_COINS;
            }

            // lock listing by conditional update
            int updated;
            try (PreparedStatement ps = c.prepareStatement(
                    "UPDATE ah_listings SET status='SOLD', buyer_uuid=?, buyer_name=?, sold_at=? WHERE listing_id=? AND status='ACTIVE'")) {
                ps.setString(1, buyerUuid.toString());
                ps.setString(2, buyerName == null ? "" : buyerName);
                ps.setLong(3, now);
                ps.setLong(4, listingId);
                updated = ps.executeUpdate();
            }
            if (updated != 1) {
                c.rollback();
                return BuyResult.CONFLICT;
            }

            // subtract coins
            try (PreparedStatement ps = c.prepareStatement("UPDATE player_coins SET bronze=? WHERE uuid=?")) {
                ps.setLong(1, buyerBronze - listing.priceBronze());
                ps.setString(2, buyerUuid.toString());
                ps.executeUpdate();
            }

            // buyer mailbox item
            try (PreparedStatement ps = c.prepareStatement(
                    "INSERT INTO ah_mailbox(owner_uuid,owner_name,type,item_blob,coins_bronze,note,created_at,claimed_at) VALUES(?,?,?,?,?,?,?,NULL)")) {
                ps.setString(1, buyerUuid.toString());
                ps.setString(2, buyerName == null ? "" : buyerName);
                ps.setString(3, "ITEM");
                ps.setBytes(4, ItemSerialization.serialize(listing.item()));
                ps.setObject(5, null);
                ps.setString(6, "Purchased from " + listing.sellerName());
                ps.setLong(7, now);
                ps.executeUpdate();
            }

            // seller mailbox coins
            try (PreparedStatement ps = c.prepareStatement(
                    "INSERT INTO ah_mailbox(owner_uuid,owner_name,type,item_blob,coins_bronze,note,created_at,claimed_at) VALUES(?,?,?,?,?,?,?,NULL)")) {
                ps.setString(1, listing.sellerUuid().toString());
                ps.setString(2, listing.sellerName() == null ? "" : listing.sellerName());
                ps.setString(3, "COINS");
                ps.setObject(4, null);
                ps.setLong(5, listing.priceBronze());
                ps.setString(6, "Sold to " + (buyerName == null ? "buyer" : buyerName));
                ps.setLong(7, now);
                ps.executeUpdate();
            }

            c.commit();
            return BuyResult.OK;

        } catch (Exception e) {
            plugin.getLogger().log(Level.WARNING, "[AH] buyListing failed", e);
            return BuyResult.ERROR;
        }
    }

    // ---------------- Mailbox ----------------

    public int countMailboxUnclaimed(UUID owner) {
        try (Connection c = db.open();
             PreparedStatement ps = c.prepareStatement("SELECT COUNT(*) FROM ah_mailbox WHERE owner_uuid=? AND claimed_at IS NULL")) {
            ps.setString(1, owner.toString());
            try (ResultSet rs = ps.executeQuery()) {
                rs.next();
                return rs.getInt(1);
            }
        } catch (Exception e) {
            return 0;
        }
    }

    public List<MailEntry> loadMailboxPage(UUID owner, int page, int pageSize) {
        int offset = Math.max(0, page) * pageSize;
        List<MailEntry> out = new ArrayList<>();
        String sql = """
            SELECT entry_id, owner_uuid, type, item_blob, coins_bronze, note
            FROM ah_mailbox
            WHERE owner_uuid=? AND claimed_at IS NULL
            ORDER BY created_at DESC
            LIMIT ? OFFSET ?
        """;
        try (Connection c = db.open(); PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setString(1, owner.toString());
            ps.setInt(2, pageSize);
            ps.setInt(3, offset);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    long id = rs.getLong(1);
                    UUID u = UUID.fromString(rs.getString(2));
                    String type = rs.getString(3);
                    byte[] blob = rs.getBytes(4);
                    Long coins = rs.getObject(5) == null ? null : rs.getLong(5);
                    String note = rs.getString(6);
                    ItemStack item = blob == null ? null : ItemSerialization.deserialize(blob);
                    out.add(new MailEntry(id, u, type, item, coins, note));
                }
            }
        } catch (Exception e) {
            plugin.getLogger().warning("[AH] loadMailboxPage failed: " + e.getMessage());
        }
        return out;
    }

    public record ClaimResult(boolean ok, String code, ItemStack item, Long coinsBronze) {}

    public ClaimResult claimMailbox(long entryId, UUID owner) {
        try (Connection c = db.open()) {
            c.setAutoCommit(false);

            String type;
            byte[] blob;
            Long coins;
            try (PreparedStatement ps = c.prepareStatement(
                    "SELECT type,item_blob,coins_bronze FROM ah_mailbox WHERE entry_id=? AND owner_uuid=? AND claimed_at IS NULL")) {
                ps.setLong(1, entryId);
                ps.setString(2, owner.toString());
                try (ResultSet rs = ps.executeQuery()) {
                    if (!rs.next()) {
                        c.rollback();
                        return new ClaimResult(false, "NOT_FOUND", null, null);
                    }
                    type = rs.getString(1);
                    blob = rs.getBytes(2);
                    coins = rs.getObject(3) == null ? null : rs.getLong(3);
                }
            }

            try (PreparedStatement ps = c.prepareStatement("UPDATE ah_mailbox SET claimed_at=? WHERE entry_id=?")) {
                ps.setLong(1, System.currentTimeMillis());
                ps.setLong(2, entryId);
                ps.executeUpdate();
            }

            if ("COINS".equalsIgnoreCase(type) && coins != null && coins > 0) {
                long cur;
                try (PreparedStatement ps = c.prepareStatement("SELECT bronze FROM player_coins WHERE uuid=?")) {
                    ps.setString(1, owner.toString());
                    try (ResultSet rs = ps.executeQuery()) {
                        cur = rs.next() ? rs.getLong(1) : 0L;
                    }
                }
                try (PreparedStatement ps = c.prepareStatement("UPDATE player_coins SET bronze=? WHERE uuid=?")) {
                    ps.setLong(1, cur + coins);
                    ps.setString(2, owner.toString());
                    ps.executeUpdate();
                }
            }

            c.commit();

            ItemStack item = (blob == null) ? null : ItemSerialization.deserialize(blob);
            return new ClaimResult(true, "OK", item, coins);

        } catch (Exception e) {
            plugin.getLogger().warning("[AH] claimMailbox failed: " + e.getMessage());
            return new ClaimResult(false, "ERROR", null, null);
        }
    }

    // ---------------- My auctions: cancel & edit price ----------------

    public boolean cancelListing(long listingId, UUID sellerUuid) {
        try (Connection c = db.open()) {
            c.setAutoCommit(false);

            // load item (only if active and correct seller)
            byte[] blob;
            try (PreparedStatement ps = c.prepareStatement(
                    "SELECT i.item_blob FROM ah_listings l JOIN ah_items i ON i.listing_id=l.listing_id WHERE l.listing_id=? AND l.status='ACTIVE' AND l.seller_uuid=?")) {
                ps.setLong(1, listingId);
                ps.setString(2, sellerUuid.toString());
                try (ResultSet rs = ps.executeQuery()) {
                    if (!rs.next()) {
                        c.rollback();
                        return false;
                    }
                    blob = rs.getBytes(1);
                }
            }

            // mark cancelled
            try (PreparedStatement ps = c.prepareStatement(
                    "UPDATE ah_listings SET status='CANCELLED' WHERE listing_id=? AND status='ACTIVE' AND seller_uuid=?")) {
                ps.setLong(1, listingId);
                ps.setString(2, sellerUuid.toString());
                int upd = ps.executeUpdate();
                if (upd != 1) {
                    c.rollback();
                    return false;
                }
            }

            // return item to seller mailbox
            try (PreparedStatement ps = c.prepareStatement(
                    "INSERT INTO ah_mailbox(owner_uuid,owner_name,type,item_blob,coins_bronze,note,created_at,claimed_at) VALUES(?,?,?,?,?,?,?,NULL)")) {
                ps.setString(1, sellerUuid.toString());
                ps.setString(2, "");
                ps.setString(3, "ITEM");
                ps.setBytes(4, blob);
                ps.setObject(5, null);
                ps.setString(6, "Auction cancelled");
                ps.setLong(7, System.currentTimeMillis());
                ps.executeUpdate();
            }

            c.commit();
            return true;
        } catch (Exception e) {
            plugin.getLogger().warning("[AH] cancelListing failed: " + e.getMessage());
            return false;
        }
    }

    public boolean updateListingPrice(long listingId, UUID sellerUuid, long newPriceBronze) {
        if (newPriceBronze <= 0) return false;
        try (Connection c = db.open();
             PreparedStatement ps = c.prepareStatement(
                     "UPDATE ah_listings SET price_bronze=? WHERE listing_id=? AND status='ACTIVE' AND seller_uuid=?")) {
            ps.setLong(1, newPriceBronze);
            ps.setLong(2, listingId);
            ps.setString(3, sellerUuid.toString());
            return ps.executeUpdate() == 1;
        } catch (Exception e) {
            return false;
        }
    }

    public int expireDueListings(int batchSize) {
        long now = System.currentTimeMillis();
        int processed = 0;

        try (Connection c = db.open()) {
            c.setAutoCommit(false);

            // 1) load due ACTIVE listings (batch)
            record Due(long id, UUID sellerUuid, String sellerName, byte[] itemBlob) {}
            List<Due> due = new ArrayList<>();

            try (PreparedStatement ps = c.prepareStatement(
                    "SELECT l.listing_id, l.seller_uuid, l.seller_name, i.item_blob " +
                            "FROM ah_listings l " +
                            "JOIN ah_items i ON i.listing_id = l.listing_id " +
                            "WHERE l.status='ACTIVE' AND l.expires_at <= ? " +
                            "ORDER BY l.expires_at ASC " +
                            "LIMIT ?")) {
                ps.setLong(1, now);
                ps.setInt(2, Math.max(1, batchSize));
                try (ResultSet rs = ps.executeQuery()) {
                    while (rs.next()) {
                        long id = rs.getLong(1);
                        UUID seller = UUID.fromString(rs.getString(2));
                        String sellerName = rs.getString(3);
                        byte[] blob = rs.getBytes(4);
                        due.add(new Due(id, seller, sellerName, blob));
                    }
                }
            }

            // 2) for each: mark expired (conditional), then mailbox return
            for (Due d : due) {
                int upd;
                try (PreparedStatement ps = c.prepareStatement(
                        "UPDATE ah_listings SET status='EXPIRED' " +
                                "WHERE listing_id=? AND status='ACTIVE'")) {
                    ps.setLong(1, d.id());
                    upd = ps.executeUpdate();
                }
                if (upd != 1) continue; // already sold/cancelled by race

                try (PreparedStatement ps = c.prepareStatement(
                        "INSERT INTO ah_mailbox(owner_uuid,owner_name,type,item_blob,coins_bronze,note,created_at,claimed_at) " +
                                "VALUES(?,?,?,?,?,?,?,NULL)")) {
                    ps.setString(1, d.sellerUuid().toString());
                    ps.setString(2, d.sellerName() == null ? "" : d.sellerName());
                    ps.setString(3, "ITEM");
                    ps.setBytes(4, d.itemBlob());
                    ps.setObject(5, null);
                    ps.setString(6, "Auction expired");
                    ps.setLong(7, now);
                    ps.executeUpdate();
                }

                processed++;
            }

            c.commit();
            return processed;
        } catch (Exception e) {
            plugin.getLogger().warning("[AH] expireDueListings failed: " + e.getMessage());
            return 0;
        }
    }

}
