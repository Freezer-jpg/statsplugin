package de.deinname.statsplugin;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonObject;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.io.FileReader;
import java.io.FileWriter;
import java.io.IOException;
import java.util.UUID;
import java.util.logging.Level;

public class StatsStorage {
    private final JavaPlugin plugin;
    private final File dataFolder;
    private final Gson gson;

    public StatsStorage(JavaPlugin plugin) {
        this.plugin = plugin;
        this.dataFolder = new File(plugin.getDataFolder(), "playerdata");
        this.gson = new GsonBuilder().setPrettyPrinting().create();

        // Ordner erstellen falls nicht vorhanden
        if (!dataFolder.exists()) {
            dataFolder.mkdirs();
            plugin.getLogger().info("Playerdata Ordner erstellt: " + dataFolder.getPath());
        }
    }

    // === STATS SPEICHERN/LADEN ===

    // Stats speichern
    public void saveStats(PlayerStats stats) {
        File file = getPlayerFile(stats.getPlayerId());

        plugin.getLogger().info("Versuche Stats zu speichern für: " + stats.getPlayerId() + " nach " + file.getAbsolutePath());

        try {
            // Lade existierende Daten (falls Level schon gespeichert wurde)
            JsonObject json;
            if (file.exists()) {
                try (FileReader reader = new FileReader(file)) {
                    json = gson.fromJson(reader, JsonObject.class);
                }
            } else {
                json = new JsonObject();
            }

            // Stats-Daten hinzufügen/überschreiben
            json.addProperty("uuid", stats.getPlayerId().toString());
            json.addProperty("damage",      stats.getBaseDamage());
            json.addProperty("critChance",  stats.getBaseCritChance());
            json.addProperty("critDamage",  stats.getBaseCritDamage());
            json.addProperty("attackSpeed", stats.getBaseAttackSpeed());
            json.addProperty("range",       stats.getBaseRange());
            json.addProperty("health",      stats.getBaseHealth());
            json.addProperty("armor",       stats.getBaseArmor());
            json.addProperty("mana",        stats.getBaseMana());
            json.addProperty("manaRegen",   stats.getBaseManaRegen());
            json.addProperty("healthRegen", stats.getBaseHealthRegen());
            json.addProperty("speed",       stats.getBaseSpeed());
            json.addProperty("strength",    stats.getBaseStrength());
            json.addProperty("dexterity",   stats.getBaseDexterity());
            json.addProperty("intelligence",stats.getBaseIntelligence());
            json.addProperty("wisdom",      stats.getBaseWisdom());
            json.addProperty("blockChance", stats.getBaseBlockChance());
            json.addProperty("luck",        stats.getBaseLuck());

            json.addProperty("lastSaved", System.currentTimeMillis());

            // Speichern
            try (FileWriter writer = new FileWriter(file)) {
                gson.toJson(json, writer);
            }

            plugin.getLogger().info("✓ Stats erfolgreich gespeichert für: " + stats.getPlayerId());

        } catch (IOException e) {
            plugin.getLogger().log(Level.SEVERE, "Fehler beim Speichern der Stats für " + stats.getPlayerId(), e);
        }
    }

    // Stats laden
    public PlayerStats loadStats(UUID playerId) {
        File file = getPlayerFile(playerId);

        plugin.getLogger().info("Versuche Stats zu laden für: " + playerId + " von " + file.getAbsolutePath());

        // Wenn keine Datei existiert, neue Stats erstellen
        if (!file.exists()) {
            plugin.getLogger().info("Keine gespeicherten Stats gefunden für: " + playerId + " - Erstelle neue");
            return new PlayerStats(playerId);
        }

        try (FileReader reader = new FileReader(file)) {
            JsonObject json = gson.fromJson(reader, JsonObject.class);

            PlayerStats stats = new PlayerStats(playerId);

            if (json.has("damage"))      stats.setBaseDamage(json.get("damage").getAsDouble());
            if (json.has("critChance"))  stats.setBaseCritChance(json.get("critChance").getAsDouble());
            if (json.has("critDamage"))  stats.setBaseCritDamage(json.get("critDamage").getAsDouble());
            if (json.has("attackSpeed")) stats.setBaseAttackSpeed(json.get("attackSpeed").getAsDouble());
            if (json.has("range"))       stats.setBaseRange(json.get("range").getAsDouble());
            if (json.has("health"))      stats.setBaseHealth(json.get("health").getAsDouble());
            if (json.has("armor"))       stats.setBaseArmor(json.get("armor").getAsDouble());
            if (json.has("mana"))        stats.setBaseMana(json.get("mana").getAsDouble());
            if (json.has("manaRegen"))   stats.setBaseManaRegen(json.get("manaRegen").getAsDouble());
            if (json.has("healthRegen")) stats.setBaseHealthRegen(json.get("healthRegen").getAsDouble());
            if (json.has("speed"))       stats.setBaseSpeed(json.get("speed").getAsDouble());
            if (json.has("strength"))    stats.setBaseStrength(json.get("strength").getAsDouble());
            if (json.has("dexterity"))   stats.setBaseDexterity(json.get("dexterity").getAsDouble());
            if (json.has("intelligence"))stats.setBaseIntelligence(json.get("intelligence").getAsDouble());
            if (json.has("wisdom"))      stats.setBaseWisdom(json.get("wisdom").getAsDouble());
            if (json.has("blockChance")) stats.setBaseBlockChance(json.get("blockChance").getAsDouble());
            if (json.has("luck"))        stats.setBaseLuck(json.get("luck").getAsDouble());


            plugin.getLogger().info("✓ Stats erfolgreich geladen für: " + playerId);
            return stats;

        } catch (IOException e) {
            plugin.getLogger().log(Level.SEVERE, "Fehler beim Laden der Stats für " + playerId, e);
            return new PlayerStats(playerId);
        } catch (Exception e) {
            plugin.getLogger().log(Level.WARNING, "Korrupte Stats-Datei für " + playerId + " - Erstelle neue", e);
            return new PlayerStats(playerId);
        }
    }

    // === LEVEL SPEICHERN/LADEN ===

    // Level speichern
    public void saveLevel(PlayerLevel level, UUID playerId) {
        File file = getPlayerFile(playerId);

        plugin.getLogger().info("Versuche Level zu speichern für: " + playerId);

        try {
            // Lade existierende Daten (falls Stats schon gespeichert wurden)
            JsonObject json;
            if (file.exists()) {
                try (FileReader reader = new FileReader(file)) {
                    json = gson.fromJson(reader, JsonObject.class);
                }
            } else {
                json = new JsonObject();
                json.addProperty("uuid", playerId.toString());
            }

            // Level-Daten hinzufügen/überschreiben
            json.addProperty("level", level.getLevel());
            json.addProperty("xp", level.getXP());
            json.addProperty("skillPoints", level.getSkillPoints());
            json.addProperty("lastSaved", System.currentTimeMillis());

            // Speichern
            try (FileWriter writer = new FileWriter(file)) {
                gson.toJson(json, writer);
            }

            plugin.getLogger().info("✓ Level erfolgreich gespeichert für: " + playerId);

        } catch (IOException e) {
            plugin.getLogger().log(Level.SEVERE, "Fehler beim Speichern des Levels für " + playerId, e);
        }
    }

    // Level laden
    public void loadLevel(PlayerLevel level, UUID playerId) {
        File file = getPlayerFile(playerId);

        plugin.getLogger().info("Versuche Level zu laden für: " + playerId);

        if (!file.exists()) {
            plugin.getLogger().info("Kein Level gefunden für: " + playerId + " - Nutze Default (Level 1)");
            return;
        }

        try (FileReader reader = new FileReader(file)) {
            JsonObject json = gson.fromJson(reader, JsonObject.class);

            if (json.has("level")) {
                level.setLevel(json.get("level").getAsInt());
            }
            if (json.has("xp")) {
                level.setXP(json.get("xp").getAsDouble());
            }
            if (json.has("skillPoints")) {
                level.setSkillPoints(json.get("skillPoints").getAsInt());
            }

            plugin.getLogger().info("✓ Level erfolgreich geladen für: " + playerId);

        } catch (IOException e) {
            plugin.getLogger().log(Level.SEVERE, "Fehler beim Laden des Levels für " + playerId, e);
        } catch (Exception e) {
            plugin.getLogger().log(Level.WARNING, "Korrupte Level-Daten für " + playerId + " - Nutze Defaults", e);
        }
    }



// === MINING LEVEL SPEICHERN/LADEN ===

public void saveMining(de.deinname.statsplugin.mining.PlayerMining mining, UUID playerId) {
    File file = getPlayerFile(playerId);

    try {
        JsonObject json;
        if (file.exists()) {
            try (FileReader reader = new FileReader(file)) {
                json = gson.fromJson(reader, JsonObject.class);
            }
        } else {
            json = new JsonObject();
            json.addProperty("uuid", playerId.toString());
        }

        json.addProperty("miningLevel", mining.getLevel());
        json.addProperty("miningXp", mining.getXP());
        json.addProperty("breakingPowerBonus", mining.getBreakingPowerBonus());
        json.addProperty("miningSpeedBonus", mining.getMiningSpeedBonus());
        json.addProperty("miningLuckBonus", mining.getMiningLuckBonus());
        json.addProperty("lastSaved", System.currentTimeMillis());

        try (FileWriter writer = new FileWriter(file)) {
            gson.toJson(json, writer);
        }
    } catch (IOException e) {
        plugin.getLogger().log(Level.SEVERE, "Failed to save mining data for " + playerId, e);
    }
}

public void loadMining(de.deinname.statsplugin.mining.PlayerMining mining, UUID playerId) {
    File file = getPlayerFile(playerId);
    if (!file.exists()) return;

    try (FileReader reader = new FileReader(file)) {
        JsonObject json = gson.fromJson(reader, JsonObject.class);
        if (json.has("miningLevel")) mining.setLevel(json.get("miningLevel").getAsInt());
        if (json.has("miningXp")) mining.setXP(json.get("miningXp").getAsDouble());
        if (json.has("breakingPowerBonus")) mining.setBreakingPowerBonus(json.get("breakingPowerBonus").getAsDouble());
        if (json.has("miningSpeedBonus")) mining.setMiningSpeedBonus(json.get("miningSpeedBonus").getAsDouble());
        if (json.has("miningLuckBonus")) mining.setMiningLuckBonus(json.get("miningLuckBonus").getAsDouble());
    } catch (IOException e) {
        plugin.getLogger().log(Level.SEVERE, "Failed to load mining data for " + playerId, e);
    } catch (Exception e) {
        plugin.getLogger().log(Level.WARNING, "Corrupt mining data for " + playerId + " - using defaults", e);
    }
}

public void saveForaging(de.deinname.statsplugin.foraging.PlayerForaging foraging, UUID playerId) {
    File file = getPlayerFile(playerId);
    try {
        JsonObject json = file.exists() ? readObject(file) : new JsonObject();
        json.addProperty("uuid", playerId.toString());
        json.addProperty("foragingLevel", foraging.getLevel());
        json.addProperty("foragingXp", foraging.getXP());
        json.addProperty("foragingPowerBonus", foraging.getForagingPowerBonus());
        json.addProperty("foragingSpeedBonus", foraging.getForagingSpeedBonus());
        json.addProperty("foragingFortuneBonus", foraging.getForagingFortuneBonus());
        json.addProperty("lastSaved", System.currentTimeMillis());
        try (FileWriter writer = new FileWriter(file)) { gson.toJson(json, writer); }
    } catch (IOException e) {
        plugin.getLogger().log(Level.SEVERE, "Failed to save foraging data for " + playerId, e);
    }
}

public void loadForaging(de.deinname.statsplugin.foraging.PlayerForaging foraging, UUID playerId) {
    File file = getPlayerFile(playerId);
    if (!file.exists()) return;
    try {
        JsonObject json = readObject(file);
        if (json.has("foragingLevel")) foraging.setLevel(json.get("foragingLevel").getAsInt());
        if (json.has("foragingXp")) foraging.setXP(json.get("foragingXp").getAsDouble());
        if (json.has("foragingPowerBonus")) foraging.setForagingPowerBonus(json.get("foragingPowerBonus").getAsDouble());
        if (json.has("foragingSpeedBonus")) foraging.setForagingSpeedBonus(json.get("foragingSpeedBonus").getAsDouble());
        if (json.has("foragingFortuneBonus")) foraging.setForagingFortuneBonus(json.get("foragingFortuneBonus").getAsDouble());
    } catch (Exception e) {
        plugin.getLogger().log(Level.WARNING, "Corrupt foraging data for " + playerId + " - using defaults", e);
    }
}

private JsonObject readObject(File file) throws IOException {
    try (FileReader reader = new FileReader(file)) {
        JsonObject json = gson.fromJson(reader, JsonObject.class);
        return json == null ? new JsonObject() : json;
    }
}

    // === HILFSMETHODEN ===

    // Stats löschen
    public boolean deleteStats(UUID playerId) {
        File file = getPlayerFile(playerId);
        if (file.exists()) {
            boolean deleted = file.delete();
            if (deleted) {
                plugin.getLogger().info("Stats gelöscht für: " + playerId);
            }
            return deleted;
        }
        return false;
    }

    // Prüft ob Stats existieren
    public boolean hasStats(UUID playerId) {
        return getPlayerFile(playerId).exists();
    }

    // Gibt die Datei für einen Spieler zurück
    private File getPlayerFile(UUID playerId) {
        return new File(dataFolder, playerId.toString() + ".json");
    }

    // Alle Stats speichern
    public void saveAll(StatsManager manager) {
        int count = 0;
        for (PlayerStats stats : manager.getAllStats()) {
            saveStats(stats);
            PlayerLevel lvl = manager.getLevel(stats.getPlayerId());
            if (lvl != null) {
                saveLevel(lvl, stats.getPlayerId());
            }
            de.deinname.statsplugin.mining.PlayerMining mining = manager.getMining(stats.getPlayerId());
            if (mining != null) saveMining(mining, stats.getPlayerId());
            de.deinname.statsplugin.foraging.PlayerForaging foraging = manager.getForaging(stats.getPlayerId());
            if (foraging != null) saveForaging(foraging, stats.getPlayerId());
            count++;
        }
        plugin.getLogger().info("[Storage] Alle Stats & Level gespeichert (" + count + " Spieler)");
    }

}
