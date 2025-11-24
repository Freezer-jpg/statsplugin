package de.deinname.statsplugin.dungeons;

import de.deinname.statsplugin.mobs.CustomMobManager;
import de.deinname.statsplugin.mobs.CustomMobType;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Chest;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.java.JavaPlugin;
import de.deinname.statsplugin.loot.LootTableManager;
import org.bukkit.NamespacedKey;
import org.bukkit.block.Block;
import org.bukkit.block.Chest;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;

import java.io.File;
import java.io.IOException;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

public class DungeonManager {

    private final JavaPlugin plugin;
    private final World world;
    private int nextInstanceX;
    private final int INSTANCE_SIZE = 500;
    // Y-Bereich, in dem dein Dungeon liegt (anpassen je nach Bauhöhe)
    private static final int CLEAR_MIN_Y = 0;
    private static final int CLEAR_MAX_Y = 160;
    private final LootTableManager lootManager;
    private final NamespacedKey KEY_DUNGEON_CHEST;
    private final NamespacedKey KEY_DUNGEON_CHEST_ROLLED;

    private final Map<Integer, Integer> instances = new HashMap<>();
    private int nextInstanceId = 1;

    // 🔁 Recycelbare X-Slots (Start-X von freien Instanzen)
    private final java.util.List<Integer> freeSlots = new java.util.ArrayList<>();

    // Instanz -> Zeitstempel, seit wann leer (ms)
    private final Map<Integer, Long> emptySince = new HashMap<>();


    private final SchematicPaste dungeonTemplate;
    private final boolean available;
    private final int TEMPLATE_Y = 80; // Höhe, auf der der Dungeon eingefügt wird

    private final CustomMobManager customMobManager;

    public DungeonManager(JavaPlugin plugin, CustomMobManager customMobManager, LootTableManager lootManager) {
        this.plugin = plugin;
        this.customMobManager = customMobManager;
        this.lootManager = lootManager;
        this.world = Bukkit.getWorld("dungeons_world");
        this.KEY_DUNGEON_CHEST = new NamespacedKey(plugin, "dungeon_loot_table");
        this.KEY_DUNGEON_CHEST_ROLLED = new NamespacedKey(plugin, "dungeon_loot_rolled");

        if (!plugin.getConfig().getBoolean("dungeons.enabled", true)) {
            this.dungeonTemplate = null;
            this.available = false;
            plugin.getLogger().warning("[Dungeons] Dungeon system disabled in config.");
            return;
        }

        boolean requireSchematic = plugin.getConfig().getBoolean("dungeons.requireSchematicOnStartup", false);
        if (world == null) {
            this.dungeonTemplate = null;
            this.available = false;
            String message = "[Dungeons] Dungeon world not found. Dungeon system disabled.";
            if (requireSchematic) throw new IllegalStateException(message);
            plugin.getLogger().warning(message);
            return;
        }

        String schematicName = plugin.getConfig().getString("dungeons.schematic", "dungeon.schem");
        File configuredFile = new File(schematicName);
        File schematicFile = configuredFile.isAbsolute()
                ? configuredFile
                : new File("plugins/FastAsyncWorldEdit/schematics", schematicName);

        plugin.getLogger().info("Lade Schematic von: " + schematicFile.getAbsolutePath());

        if (!schematicFile.exists()) {
            this.dungeonTemplate = null;
            this.available = false;
            String message = "[Dungeons] dungeon.schem not found. Dungeon system disabled.";
            if (requireSchematic) throw new IllegalStateException(message);
            plugin.getLogger().warning(message);
            return;
        }

        try {
            this.dungeonTemplate = loadTemplate(schematicFile, requireSchematic);
            if (this.dungeonTemplate == null) {
                this.available = false;
                return;
            }
            this.available = true;
            // Periodisch prüfen, ob Instanzen leer sind
            plugin.getServer().getScheduler().runTaskTimer(
                    plugin,
                    this::checkInstancesForAutoClose,
                    20L,   // Start nach 1 Sekunde
                    20L    // alle 1 Sekunde prüfen
            );

        } catch (Exception ex) {
            throw new IllegalStateException("Konnte Dungeon-Schematic nicht laden!", ex);
        }
    }

    public boolean isAvailable() {
        return available;
    }

    private SchematicPaste loadTemplate(File schematicFile, boolean required) {
        try {
            return new SchematicPaste(schematicFile);
        } catch (Exception error) {
            if (required) {
                throw new IllegalStateException("Could not load dungeon schematic.", error);
            }
            plugin.getLogger().warning("[Dungeons] Could not load dungeon.schem. Dungeon system disabled: "
                    + error.getMessage());
            return null;
        }
    }

    private final Map<UUID, Location> returnLocations = new HashMap<>();
    private final Map<UUID, Integer> playerInstance = new HashMap<>();

    public void saveReturnLocation(Player p) {
        returnLocations.put(p.getUniqueId(), p.getLocation());
    }

    public void returnPlayer(Player p) {
        Location loc = returnLocations.remove(p.getUniqueId());
        if (loc != null) p.teleport(loc);
    }

    public void joinInstance(Player p, int instanceId) {
        // Ursprungs-Location merken
        saveReturnLocation(p);

        // Spieler -> Instanz mappen
        playerInstance.put(p.getUniqueId(), instanceId);

        // Teleport in den Dungeon
        teleportToInstance(p, instanceId);
    }

    public void leaveInstance(Player p) {
        UUID id = p.getUniqueId();

        // Spieler aus Instanz-Map entfernen
        playerInstance.remove(id);

        // Zurück teleportieren, wenn Location bekannt
        returnPlayer(p);
    }

    public Integer getInstanceOf(Player p) {
        return playerInstance.get(p.getUniqueId());
    }




    public int createInstance() {
        if (!available || dungeonTemplate == null) {
            throw new IllegalStateException("Dungeon system is currently unavailable.");
        }
        int id = nextInstanceId++;

        // 🔁 zuerst schauen, ob wir einen alten Slot recyceln können
        int baseX;
        if (!freeSlots.isEmpty()) {
            baseX = freeSlots.remove(0); // nimm den ersten freien Slot
            plugin.getLogger().info("[Dungeon] Recyclette Instanz-Position bei X=" + baseX);
        } else {
            baseX = nextInstanceX;
            nextInstanceX += INSTANCE_SIZE;
            plugin.getLogger().info("[Dungeon] Neue Instanz-Position bei X=" + baseX);
        }

        instances.put(id, baseX);

        plugin.getLogger().info("Erstelle Dungeon-Instanz #" + id + " bei X=" + baseX);

        // Dungeon pasten
        try {
            dungeonTemplate.paste(world, baseX, TEMPLATE_Y, 0);
        } catch (Exception ex) {
            ex.printStackTrace();
            return id;
        }

        // Kisten markieren
        markDungeonChests(baseX, TEMPLATE_Y, 0, INSTANCE_SIZE, INSTANCE_SIZE);

        // Marker für Mobs/Boss scannen
        scanAndSpawn(baseX, TEMPLATE_Y, 0);

        return id;
    }



    public Location getSpawnPoint(int instanceId) {
        Integer baseX = instances.get(instanceId);
        if (baseX == null) return null;

        // Hier spawnst du Spieler z.B. im Start-Raum des gedupten Dungeons
        return new Location(world, baseX + 104, 66, 60);
    }

    public void teleportToInstance(Player p, int instanceId) {
        Location loc = getSpawnPoint(instanceId);
        if (loc != null) {
            p.teleport(loc);
        } else {
            p.sendMessage("§cDungeon instance not found.");
        }
    }

    private void scanAndSpawn(int baseX, int baseY, int baseZ) {
        baseY = 0;
        if (world == null) {
            plugin.getLogger().warning("[Dungeon] scanAndSpawn: world == null!");
            return;
        }

        int size = INSTANCE_SIZE;

        plugin.getLogger().info("[Dungeon] Scanne Instanz-Bereich X=[" + baseX + ";" + (baseX + size) +
                "], Z=[" + baseZ + ";" + (baseZ + size) + "], Y=[" + baseY + ";" + (baseY + 200) + "]");

        int mobMarkers = 0;
        int chestMarkers = 0;
        int bossMarkers = 0;

        for (int x = baseX; x < baseX + size; x++) {
            for (int y = baseY; y < baseY + 200; y++) {
                for (int z = baseZ; z < baseZ + size; z++) {

                    var block = world.getBlockAt(x, y, z);
                    var type = block.getType();

                    switch (type) {

                        // === MOB-MARKER: EMERALD_BLOCK ===
                        case WHITE_SHULKER_BOX -> {
                            mobMarkers++;

                            // Marker löschen
                            block.setType(org.bukkit.Material.AIR, false);

                            // Beispiel: Zombie Warrior Level 5
                            spawnMobHere(CustomMobType.ZOMBIE_WARRIOR, 5, x, y, z);
                        }


                        case RED_SHULKER_BOX -> {
                            mobMarkers++;

                            // Marker löschen
                            block.setType(org.bukkit.Material.AIR, false);

                            // Beispiel: Zombie Warrior Level 5
                            spawnBossHere(CustomMobType.SKELETON_PRINCE, 10, x, y, z);
                        }

                        default -> {
                            // andere Blöcke ignorieren
                        }
                    }
                }
            }
        }
    }


    private void spawnMobHere(CustomMobType type, int level, int x, int y, int z) {
        if (type == null) {
            plugin.getLogger().warning("[Dungeon] spawnMobHere: type == null bei " + x + "," + y + "," + z);
            return;
        }
        if (world == null) {
            plugin.getLogger().warning("[Dungeon] spawnMobHere: world == null!");
            return;
        }

        // leicht zentrieren + 1 Block über Marker
        org.bukkit.Location loc = new org.bukkit.Location(
                world,
                x + 0.5,
                y + 1,
                z + 0.5
        );

        plugin.getLogger().info("[Dungeon] Spawne Mob " + type.getId() +
                " Lv." + level + " bei " + loc.getBlockX() + "," + loc.getBlockY() + "," + loc.getBlockZ());

        var mob = customMobManager.spawnMob(type, level, loc);
        if (mob == null) {
            plugin.getLogger().warning("[Dungeon] spawnMobHere: spawnMob() hat null zurückgegeben!");
        }
    }





    private void spawnBossHere(CustomMobType type, int level, int x, int y, int z) {
        if (type == null) {
            return;
        }
        if (world == null) {
            return;
        }

        // leicht zentrieren + 1 Block über Marker
        org.bukkit.Location loc = new org.bukkit.Location(
                world,
                x + 0.5,
                y + 1,
                z + 0.5
        );
        var mob = customMobManager.spawnMob(type, level, loc);
        if (mob == null) {
            plugin.getLogger().warning("[Dungeon] spawnMobHere: spawnMob() hat null zurückgegeben!");
        }
        //Location loc = new Location(world, x, y, z);
        //bossManager.spawnRichard(loc);
    }

    private boolean isPlayerInInstance(int instanceId) {
        Integer baseX = instances.get(instanceId);
        if (baseX == null || world == null) return false;

        int minX = baseX;
        int maxX = baseX + INSTANCE_SIZE;
        int minZ = 0;
        int maxZ = INSTANCE_SIZE;

        for (org.bukkit.entity.Player p : world.getPlayers()) {
            var loc = p.getLocation();
            int x = loc.getBlockX();
            int z = loc.getBlockZ();

            if (x >= minX && x < maxX && z >= minZ && z < maxZ) {
                return true;
            }
        }
        return false;
    }

    private void checkInstancesForAutoClose() {
        if (instances.isEmpty()) return;

        long now = System.currentTimeMillis();
        long timeout = 10_000L; // 10 Sekunden

        var toClose = new java.util.ArrayList<Integer>();

        for (Map.Entry<Integer, Integer> entry : instances.entrySet()) {
            int id = entry.getKey();

            boolean hasPlayer = isPlayerInInstance(id);

            if (hasPlayer) {
                // Instanz ist nicht leer -> Timer zurücksetzen
                emptySince.remove(id);
            } else {
                Long since = emptySince.get(id);
                if (since == null) {
                    // gerade eben leer geworden -> Startzeit setzen
                    emptySince.put(id, now);
                } else if (now - since >= timeout) {
                    // schon länger als 10s leer -> schließen
                    toClose.add(id);
                }
            }
        }

        // getrennt schließen, um ConcurrentModification zu vermeiden
        for (int id : toClose) {
            closeInstance(id);
            emptySince.remove(id);
        }
    }

    private void closeInstance(int instanceId) {
        Integer baseX = instances.remove(instanceId);
        if (baseX == null || world == null) return;

        int minX = baseX;
        int maxX = baseX + INSTANCE_SIZE;
        int minZ = 0;
        int maxZ = INSTANCE_SIZE;

        plugin.getLogger().info("[Dungeon] Schließe Instanz #" + instanceId +
                " (X=" + minX + " bis " + maxX + ", Z=" + minZ + " bis " + maxZ + ")");

        // 1) Alle Entities im Bereich entfernen (außer Spieler)
        world.getEntities().stream()
                .filter(e -> !(e instanceof org.bukkit.entity.Player))
                .filter(e -> e.getWorld().equals(world))
                .forEach(e -> {
                    var loc = e.getLocation();
                    int x = loc.getBlockX();
                    int z = loc.getBlockZ();
                    if (x >= minX && x < maxX && z >= minZ && z < maxZ) {
                        e.remove();
                    }
                });

        // 2) Alle Blöcke im Bereich auf AIR setzen
        for (int x = minX; x < maxX; x++) {
            for (int z = minZ; z < maxZ; z++) {
                for (int y = CLEAR_MIN_Y; y <= CLEAR_MAX_Y; y++) {
                    var block = world.getBlockAt(x, y, z);
                    if (block.getType() != org.bukkit.Material.AIR) {
                        block.setType(org.bukkit.Material.AIR, false);
                    }
                }
            }
        }

        // 3) Slot recyceln
        freeSlots.add(baseX);

        plugin.getLogger().info("[Dungeon] Instanz #" + instanceId +
                " vollständig gelöscht und Slot X=" + baseX + " wieder freigegeben.");
    }



    private void markDungeonChests(int baseX, int baseY, int baseZ, int sizeX, int sizeZ) {
        // Hier grob den Bereich abscannen – Y-Range je nach Dungeon-Höhe anpassen
        int minY = 0;
        int maxY = 160;

        int chests = 0;

        for (int x = baseX; x < baseX + sizeX; x++) {
            for (int z = baseZ; z < baseZ + sizeZ; z++) {
                for (int y = minY; y <= maxY; y++) {
                    Block b = world.getBlockAt(x, y, z);
                    if (!(b.getState() instanceof Chest chest)) continue;

                    // Dungeon-Chest markieren → z.B. Loot-Tabelle "dungeon_basic"
                    PersistentDataContainer pdc = chest.getPersistentDataContainer();
                    pdc.set(KEY_DUNGEON_CHEST, PersistentDataType.STRING, "dungeon_basic");
                    chest.update(); // BlockState zurückschreiben

                    chests++;
                }
            }
        }

        plugin.getLogger().info("[Dungeon] Markierte " + chests + " Dungeon-Kisten.");
    }

    public NamespacedKey getDungeonChestKey() {
        return KEY_DUNGEON_CHEST;
    }

    public NamespacedKey getDungeonChestRolledKey() {
        return KEY_DUNGEON_CHEST_ROLLED;
    }

}
