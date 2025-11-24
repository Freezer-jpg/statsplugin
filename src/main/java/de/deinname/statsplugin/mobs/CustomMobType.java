package de.deinname.statsplugin.mobs;

import org.bukkit.ChatColor;
import org.bukkit.entity.EntityType;

public enum CustomMobType {

    Zombie_Wild_Boar(
            "zombie_wild_boar",
            ChatColor.GREEN + "Zombified Wild Boar",
            EntityType.ZOGLIN,
            40.0,   // HP bei Level 1
            6.0,    // Damage bei Level 1
            0,    // Armor
            0.24,   // MovementSpeed
            10      // XP bei Level 1
    ),

    Baby_Wild_Boar(
            "baby_wild_boar",
            ChatColor.GREEN + "Baby Wild Boar",
            EntityType.PIG,
            40.0,   // HP bei Level 1
            6.0,    // Damage bei Level 1
            0,    // Armor
            0.24,   // MovementSpeed
            10      // XP bei Level 1
    ),

    Wild_Boar(
            "wild_boar",
            ChatColor.GREEN + "Wild Boar",
            EntityType.PIG,
            40.0,   // HP bei Level 1
            6.0,    // Damage bei Level 1
            0,    // Armor
            0.24,   // MovementSpeed
            10      // XP bei Level 1
    ),

    ZOMBIE_WARRIOR(
            "zombie_warrior",
            ChatColor.DARK_GREEN + "Zombie Warrior",
            EntityType.ZOMBIE,
            40.0,   // HP bei Level 1
            6.0,    // Damage bei Level 1
            200.0,    // Armor
            0.24,   // MovementSpeed
            10      // XP bei Level 1
    ),

    SKELETON_ARCHER(
            "skeleton_archer",
            ChatColor.WHITE + "Skeleton Archer",
            EntityType.SKELETON,
            20.0,
            10.0,
            0.0,
            0.27,
            12
    ),

    SKELETON_TANK(
            "skeleton_tank",
            ChatColor.RED + "Skeleton Tank",
            EntityType.SKELETON,
            100.0,   // mehr HP
            5.0,    // okay Damage
            60.0,   // eigene Armor (wird im Custom-System benutzt)
            0.20,   // etwas langsamer
            20      // XP
    ),

    SKELETON_PRINCE(
        "skeleton_prince",
        ChatColor.GOLD + "" + ChatColor.BOLD + "Richard, the Skeleton Prince",
        EntityType.SKELETON,
        25000.0, // sehr viel HP
                50.0,    // Grundschaden
                0.0,    // Armor
                0.30,    // etwas schneller
                500      // viel XP
    ),

    SKELETON_NECROMANCER(
            "skeleton_necromancer",
            ChatColor.DARK_PURPLE + "Skeleton Necromancer",
            EntityType.WITHER_SKELETON,
            60.0,   // HP
            8.0,    // Damage
            2.0,    // Armor
            0.23,   // Speed
            25      // XP
    ),

    SKELETON_ASSASSIN(
            "skeleton_assassin",
            ChatColor.BLACK + "Skeleton Assassin",
            EntityType.SKELETON,
            40.0,
            10.0,
            1.0,
            0.30,
            30
    ),

    SKELETON_WARRIOR(
            "skeleton_warrior",
            ChatColor.DARK_RED + "Skeleton Warrior",
            EntityType.SKELETON,
            60.0,
            8.0,
            30.0,
            0.25,
            30
    ),

    SKELETON_MAGE(
            "skeleton_mage",
            ChatColor.AQUA + "Skeleton Mage",
            EntityType.SKELETON,
            20.0,
            10.0,
            0.0,
            0.30,
            30
    ),

    SKELETON_PALADIN(
            "skeleton_paladin",
            ChatColor.DARK_BLUE + "Skeleton Paladin",
            EntityType.SKELETON,
            200.0,
            10.0,
            70.0,
            0.30,
            30
    ),

    SKELETON_MINION(
            "skeleton_minion",
            ChatColor.GRAY + "Skeletal Minion",
            EntityType.SKELETON,
            10.0,
            3.0,
            0.0,
            0.26,
            5
    );



    private final String id;
    private final String displayName;
    private final EntityType entityType;
    private final double baseHealth;
    private final double baseDamage;
    private final double baseArmor;
    private final double baseSpeed;
    private final int baseXp;

    CustomMobType(String id,
                  String displayName,
                  EntityType entityType,
                  double baseHealth,
                  double baseDamage,
                  double baseArmor,
                  double baseSpeed,
                  int baseXp) {
        this.id = id;
        this.displayName = displayName;
        this.entityType = entityType;
        this.baseHealth = baseHealth;
        this.baseDamage = baseDamage;
        this.baseArmor = baseArmor;
        this.baseSpeed = baseSpeed;
        this.baseXp = baseXp;
    }

    public String getId() { return id; }
    public String getDisplayName() { return displayName; }
    public EntityType getEntityType() { return entityType; }
    public double getBaseHealth() { return baseHealth; }
    public double getBaseDamage() { return baseDamage; }
    public double getBaseArmor() { return baseArmor; }
    public double getBaseSpeed() { return baseSpeed; }
    public int getBaseXp() { return baseXp; }

    /** Simple Scaling: Level 1 = base, Level N = base * (1 + 0.15*(N-1)) */
    public double scale(double base, int level) {
        if (level <= 1) return base;
        double mult = 1.0 + 0.15 * (level - 1);
        return base * mult;
    }

    public double healthAt(int level) { return scale(baseHealth, level); }
    public double damageAt(int level) { return scale(baseDamage, level); }
    public double armorAt(int level)  { return scale(baseArmor, level); }
    public double speedAt(int level)  { return scale(baseSpeed, 1); }
    public int xpAt(int level)        { return (int) Math.round(scale(baseXp, level)); }

    public static CustomMobType byId(String id) {
        if (id == null) return null;
        String lower = id.toLowerCase();
        for (CustomMobType t : values()) {
            if (t.id.equalsIgnoreCase(lower)) return t;
        }
        return null;
    }
}
