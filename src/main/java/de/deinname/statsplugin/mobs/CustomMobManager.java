package de.deinname.statsplugin.mobs;

import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.entity.*;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;

public class CustomMobManager {

    private final JavaPlugin plugin;
    private final NamespacedKey KEY_MOB_ID;
    private final NamespacedKey KEY_MOB_LEVEL;
    private final NamespacedKey KEY_MOB_XP;
    private final NamespacedKey KEY_MOB_MAX_HP;
    private final NamespacedKey KEY_MOB_CUR_HP;
    private final NamespacedKey KEY_MOB_ARMOR;
    private final NamespacedKey KEY_MINION_OWNER;
    private final NamespacedKey KEY_IS_MINION;
    private final NamespacedKey KEY_MOB_DMG;




    public CustomMobManager(JavaPlugin plugin) {
        this.plugin = plugin;
        this.KEY_MOB_ID    = new NamespacedKey(plugin, "mmomob_id");
        this.KEY_MOB_LEVEL = new NamespacedKey(plugin, "mmomob_level");
        this.KEY_MOB_XP    = new NamespacedKey(plugin, "mmomob_xp");
        this.KEY_MOB_MAX_HP = new NamespacedKey(plugin, "mmomob_max_hp");
        this.KEY_MOB_CUR_HP = new NamespacedKey(plugin, "mmomob_cur_hp");
        this.KEY_MOB_ARMOR  = new NamespacedKey(plugin, "mmomob_armor");
        this.KEY_MINION_OWNER = new NamespacedKey(plugin, "mmomob_minion_owner");
        this.KEY_IS_MINION    = new NamespacedKey(plugin, "mmomob_is_minion");
        this.KEY_MOB_DMG   = new NamespacedKey(plugin, "mmomob_damage");
    }

    public NamespacedKey keyId()    { return KEY_MOB_ID; }
    public NamespacedKey keyLevel() { return KEY_MOB_LEVEL; }
    public NamespacedKey keyXp()    { return KEY_MOB_XP; }

    /**
     * Spawnt einen CustomMob als den im Typ definierten Vanilla-EntityType.
     */
    public LivingEntity spawnMob(CustomMobType type, int level, Location loc) {
        if (type == null || level <= 0 || loc == null) return null;
        var world = loc.getWorld();
        if (world == null) return null;

        var clazz = type.getEntityType().getEntityClass();
        if (clazz == null) return null;

        var entity = world.spawn(loc, clazz, e -> {
            if (!(e instanceof LivingEntity le)) return;

            double hp   = type.healthAt(level);
            double dmg  = type.damageAt(level);
            double arm  = type.armorAt(level);
            double spd  = type.speedAt(level);
            int xp      = type.xpAt(level);

            // Optional config override per mob id (level 1 base XP is still scaled by the type)
            // config: custom_mobs.xp.<mobId>
            int override = plugin.getConfig().getInt("custom_mobs.xp." + type.getId(), -1);
            if (override >= 0) {
                // scale override similarly (so designers only set a base value)
                xp = (int) Math.round(override * Math.pow(1.0, 0));
                // If you want scaling with level, set custom_mobs.xp_scale_multiplier and we apply it.
                double mult = plugin.getConfig().getDouble("custom_mobs.xp_scale_multiplier", 1.15);
                xp = (int) Math.round(override * Math.pow(mult, Math.max(0, level - 1)));
            }

            setAttribute(le, Attribute.MAX_HEALTH, 20);
            le.setHealth(20);
            setAttribute(le, Attribute.ATTACK_DAMAGE, dmg);
            //setAttribute(le, Attribute.ARMOR, 0.0);
            setAttribute(le, Attribute.MOVEMENT_SPEED, spd);


            // >>> NEU: Scale je nach Typ
            switch (type) {
                case SKELETON_TANK -> setAttribute(le, Attribute.SCALE, 1.3);
                case SKELETON_MINION -> setAttribute(le, Attribute.SCALE, 0.9);
                case SKELETON_WARRIOR -> setAttribute(le, Attribute.SCALE, 1.1);
                case SKELETON_PALADIN -> {
                    setAttribute(le, Attribute.SCALE, 1.8);
                    setAttribute(le, Attribute.KNOCKBACK_RESISTANCE, 0.5);
                }
                case SKELETON_PRINCE -> {
                    setAttribute(le, Attribute.SCALE, 3);
                    setAttribute(le, Attribute.KNOCKBACK_RESISTANCE, 1);
                }
                case Wild_Boar -> {
                    if (e instanceof Pig pig) {
                        pig.setAdult();
                        pig.setAware(true);
                    }
                    setAttribute(le, Attribute.SCALE, 1.2);
                }
                case Baby_Wild_Boar -> {
                    if (e instanceof Pig pig) {
                        pig.setBaby();
                        pig.setAware(true);
                    }
                    setAttribute(le, Attribute.SCALE, 0.7);
                }
                case Zombie_Wild_Boar -> {
                    setAttribute(le, Attribute.SCALE, 1.2);
                }
                // andere Mobs: default 1.0
            }

            PersistentDataContainer pdc = le.getPersistentDataContainer();
            pdc.set(KEY_MOB_ID,    PersistentDataType.STRING,  type.getId());
            pdc.set(KEY_MOB_LEVEL, PersistentDataType.INTEGER, level);
            pdc.set(KEY_MOB_XP,    PersistentDataType.INTEGER, xp);
            pdc.set(KEY_MOB_MAX_HP,   PersistentDataType.DOUBLE,  hp);
            pdc.set(KEY_MOB_CUR_HP,   PersistentDataType.DOUBLE,  hp);
            pdc.set(KEY_MOB_ARMOR,    PersistentDataType.DOUBLE,  arm);
            pdc.set(KEY_MOB_DMG,    PersistentDataType.DOUBLE,  dmg);

            var eq = le.getEquipment();
            if (eq != null) {
                switch (type) {
                    case SKELETON_TANK -> {
                        ItemStack Skeleton_Tank_Spear = plugin.getConfig().getItemStack("saved-items.skeleton_spear");
                        ItemStack Skeleton_Tank_Shield = plugin.getConfig().getItemStack("saved-items.skeleton_shield");
                        // Mainhand:
                        if (Skeleton_Tank_Spear != null) {
                            eq.setItemInMainHand(new ItemStack(Skeleton_Tank_Spear.clone()));
                        }

                        // Offhand:
                        if (Skeleton_Tank_Shield != null) {
                            eq.setItemInOffHand(new ItemStack(Skeleton_Tank_Shield.clone()));
                        }

                        // Armor:
                        eq.setHelmet(new ItemStack(Material.IRON_HELMET));
                        eq.setChestplate(new ItemStack(Material.IRON_CHESTPLATE));
                        eq.setLeggings(new ItemStack(Material.IRON_LEGGINGS));
                        eq.setBoots(new ItemStack(Material.IRON_BOOTS));
                    }
                    case SKELETON_ARCHER -> {
                        ItemStack Skeleton_Archer_Bow = plugin.getConfig().getItemStack("saved-items.skeleton_bow");
                        if (Skeleton_Archer_Bow != null) {
                            eq.setItemInMainHand(new ItemStack(Skeleton_Archer_Bow.clone()));
                        }
                        eq.setItemInOffHand(null);
                    }

                    case SKELETON_PRINCE -> {
                        ItemStack axe = plugin.getConfig().getItemStack("saved-items.skeleton_axe");
                        ItemStack dagger = plugin.getConfig().getItemStack("saved-items.skeleton_dagger");
                        if (dagger != null) {
                            eq.setItemInOffHand(new ItemStack(dagger.clone()));
                        }
                        if (axe != null) {
                            eq.setItemInMainHand(new ItemStack(axe.clone()));
                        }
                        ItemStack crown = plugin.getConfig().getItemStack("saved-items.skeleton_crown");
                        if (crown != null) {
                            eq.setHelmet(new ItemStack(crown.clone()));
                        }
                        eq.setChestplate(new ItemStack(Material.NETHERITE_CHESTPLATE));
                        eq.setLeggings(new ItemStack(Material.NETHERITE_LEGGINGS));
                        eq.setBoots(new ItemStack(Material.NETHERITE_BOOTS));
                    }

                    case SKELETON_NECROMANCER -> {
                        ItemStack wand = plugin.getConfig().getItemStack("saved-items.skeleton_necromancer_wand");
                        if (wand != null) {
                            eq.setItemInMainHand(wand.clone());
                        }
                        eq.setItemInOffHand(null);

                        eq.setHelmet(null);
                        eq.setChestplate(new ItemStack(Material.LEATHER_CHESTPLATE));
                        eq.setLeggings(new ItemStack(Material.LEATHER_LEGGINGS));
                        eq.setBoots(new ItemStack(Material.LEATHER_BOOTS));
                    }

                    case SKELETON_ASSASSIN -> {
                        ItemStack dagger = plugin.getConfig().getItemStack("saved-items.skeleton_dagger");
                        if (dagger != null) {
                            eq.setItemInMainHand(dagger.clone());
                            eq.setItemInOffHand(dagger.clone());
                        }

                        eq.setHelmet(null);
                        eq.setChestplate(new ItemStack(Material.CHAINMAIL_CHESTPLATE));
                        eq.setLeggings(new ItemStack(Material.CHAINMAIL_LEGGINGS));
                        eq.setBoots(new ItemStack(Material.CHAINMAIL_BOOTS));
                    }

                    case SKELETON_WARRIOR -> {
                        ItemStack sword = plugin.getConfig().getItemStack("saved-items.skeleton_sword");
                        if (sword != null) {
                            eq.setItemInMainHand(sword.clone());
                        }

                        eq.setHelmet(null);
                        eq.setChestplate(new ItemStack(Material.GOLDEN_CHESTPLATE));
                        eq.setLeggings(new ItemStack(Material.GOLDEN_LEGGINGS));
                        eq.setBoots(new ItemStack(Material.GOLDEN_BOOTS));
                    }

                    case SKELETON_MAGE -> {
                        ItemStack wand = plugin.getConfig().getItemStack("saved-items.skeleton_wand");
                        if (wand != null) {
                            eq.setItemInMainHand(wand.clone());
                        }

                        eq.setHelmet(null);
                        eq.setChestplate(new ItemStack(Material.LEATHER_CHESTPLATE));
                        eq.setLeggings(new ItemStack(Material.LEATHER_LEGGINGS));
                        eq.setBoots(new ItemStack(Material.LEATHER_BOOTS));
                    }

                    case SKELETON_PALADIN -> {
                        ItemStack longsword = plugin.getConfig().getItemStack("saved-items.skeleton_longsword");
                        ItemStack shield = plugin.getConfig().getItemStack("saved-items.skeleton_paladin_shield");
                        if (longsword != null) {
                            eq.setItemInMainHand(longsword.clone());
                        }
                        if (shield != null) {
                            eq.setItemInOffHand(shield.clone());
                        }

                        eq.setHelmet(null);
                        eq.setChestplate(new ItemStack(Material.DIAMOND_CHESTPLATE));
                        eq.setLeggings(new ItemStack(Material.DIAMOND_LEGGINGS));
                        eq.setBoots(new ItemStack(Material.DIAMOND_BOOTS));
                    }

                    case SKELETON_MINION -> {
                        // Thralls: keine Waffen, kaum Rüstung
                        eq.setItemInMainHand(null);
                        eq.setItemInOffHand(null);
                        eq.setHelmet(null);
                        eq.setChestplate(null);
                        eq.setLeggings(null);
                        eq.setBoots(null);
                    }

                    default -> {
                        // andere Mobs wie gehabt
                    }
                }
            }



            updateHpName(le);

        });

        if (entity instanceof LivingEntity le) {
            return le;
        }
        return null;
    }

    private void setAttribute(LivingEntity le, Attribute attr, double value) {
        AttributeInstance inst = le.getAttribute(attr);
        if (inst != null) inst.setBaseValue(value);
    }

    public CustomMobType getType(LivingEntity le) {
        if (le == null) return null;
        String id = le.getPersistentDataContainer().get(KEY_MOB_ID, PersistentDataType.STRING);
        return CustomMobType.byId(id);
    }

    public int getLevel(LivingEntity le) {
        if (le == null) return 0;
        Integer lvl = le.getPersistentDataContainer().get(KEY_MOB_LEVEL, PersistentDataType.INTEGER);
        return lvl == null ? 0 : lvl;
    }

    public int getXp(LivingEntity le) {
        if (le == null) return 0;
        Integer xp = le.getPersistentDataContainer().get(KEY_MOB_XP, PersistentDataType.INTEGER);
        return xp == null ? 0 : xp;
    }

    public double getMaxHp(LivingEntity le) {
        Double v = le.getPersistentDataContainer().get(KEY_MOB_MAX_HP, PersistentDataType.DOUBLE);
        return v == null ? le.getAttribute(Attribute.MAX_HEALTH).getValue() : v;
    }

    public double getCurrentHp(LivingEntity le) {
        Double v = le.getPersistentDataContainer().get(KEY_MOB_CUR_HP, PersistentDataType.DOUBLE);
        if (v == null) return getMaxHp(le);
        return v;
    }

    public void setCurrentHp(LivingEntity le, double value) {
        double max = getMaxHp(le);
        double clamped = Math.max(0.0, Math.min(max, value));
        le.getPersistentDataContainer().set(KEY_MOB_CUR_HP, PersistentDataType.DOUBLE, clamped);
    }

    public double getArmor(LivingEntity le) {
        Double v = le.getPersistentDataContainer().get(KEY_MOB_ARMOR, PersistentDataType.DOUBLE);
        return v == null ? 0.0 : v;
    }

    public double getDamage(LivingEntity le) {
        Double v = le.getPersistentDataContainer().get(KEY_MOB_DMG, PersistentDataType.DOUBLE);
        return v == null ? 0.0 : v;
    }


    public void updateHpName(LivingEntity mob) {
        PersistentDataContainer pdc = mob.getPersistentDataContainer();

        String id   = pdc.get(KEY_MOB_ID, PersistentDataType.STRING);
        Integer lvl = pdc.get(KEY_MOB_LEVEL, PersistentDataType.INTEGER);

        if (id == null || lvl == null) return;

        CustomMobType type = getType(mob);
        if (type == null) return;

        double maxHp = getMaxHp(mob);
        double hp    = getCurrentHp(mob);

        int hpNow = (int) Math.ceil(hp);
        int hpMax = (int) Math.ceil(maxHp);

        String name =
                "§7[§eLv. " + lvl + "§7] §r" +
                        type.getDisplayName() +
                        " §c" + hpNow + "§7/§c" + hpMax;

        mob.setCustomName(name);
        mob.setCustomNameVisible(true);
    }
}
