package de.deinname.statsplugin.listeners;

import de.deinname.statsplugin.PlayerStats;
import de.deinname.statsplugin.StatsManager;
import de.deinname.statsplugin.items.ItemStatKeys;
import de.deinname.statsplugin.items.ItemStatUtils;
import de.deinname.statsplugin.abilities.DamageBoostState;
import de.deinname.statsplugin.combat.AggroManager;
import de.deinname.statsplugin.combat.CustomReach;
import de.deinname.statsplugin.mobs.*;
import de.deinname.statsplugin.util.DamageNumbers;
import de.deinname.statsplugin.util.ChatStacker;
import io.papermc.paper.event.entity.EntityKnockbackEvent;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.command.PluginCommandYamlParser;
import org.bukkit.entity.*;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.NamespacedKey;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.util.Vector;
import org.bukkit.metadata.FixedMetadataValue;
import org.bukkit.event.entity.EntityDamageByEntityEvent;


import java.util.Random;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import java.util.Map;
import java.util.HashMap;

public class DamageListener implements Listener {

    private final StatsManager statsManager;
    private final DamageNumbers numbers;
    private final CustomMobManager customMobManager;
    private final Map<UUID, UUID> lastHit = new HashMap<>();
    private final JavaPlugin plugin;

    // eigener Cooldown pro Spieler (Zeit in Nanosekunden)
    private final Map<UUID, Long> lastAttackTimeNs = new HashMap<>();
    private final NamespacedKey KEY_BOW_FORCE;
    private final NamespacedKey KEY_QUEST_NPC_ID;

    // NEU: Archer-Teleport-Cooldown pro Mob
    private final Map<UUID, Long> archerTeleportCdMs = new HashMap<>();

    // Tank-Redirect-Settings
    private static final double TANK_REDIRECT_RADIUS = 10.0;
    private static final double TANK_REDIRECT_PERCENT = 0.5;
    // NEU: Shield-Bash-Cooldown pro Tank
    private final Map<UUID, Long> tankShieldBashCdMs = new HashMap<>();
    private static final long TANK_BASH_CD_MS = 8000; // 8 Sekunden
    private static final String META_NECRO_RANGED = "necro_ranged";
    private final AggroManager aggroManager;
    private static final String META_MAGE_SPELL = "mage_spell_hit";

    private final Random random = new Random();
    private final ItemStatKeys itemKeys;
    private final ChatStacker chat;



    public DamageListener(StatsManager statsManager,
                          DamageNumbers numbers,
                          CustomMobManager customMobManager, AggroManager aggroManager, JavaPlugin plugin) {
        this.statsManager = statsManager;
        this.numbers = numbers;
        this.customMobManager = customMobManager;
        this.aggroManager = aggroManager;
        this.plugin = plugin;
        this.KEY_BOW_FORCE = new NamespacedKey(plugin, "bow_force");
        this.KEY_QUEST_NPC_ID = new NamespacedKey(plugin, "quest_npc_id");
        this.itemKeys = new ItemStatKeys(plugin);
        this.chat = new ChatStacker();
    }

    public DamageListener(StatsManager statsManager,
                          DamageNumbers numbers,
                          CustomMobManager customMobManager,
                          AggroManager aggroManager,
                          JavaPlugin plugin,
                          ChatStacker chat) {
        this.statsManager = statsManager;
        this.numbers = numbers;
        this.customMobManager = customMobManager;
        this.aggroManager = aggroManager;
        this.plugin = plugin;
        this.KEY_BOW_FORCE = new NamespacedKey(plugin, "bow_force");
        this.KEY_QUEST_NPC_ID = new NamespacedKey(plugin, "quest_npc_id");
        this.itemKeys = new ItemStatKeys(plugin);
        this.chat = chat;
    }


    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onDamage(EntityDamageByEntityEvent e) {
        Entity damager = e.getDamager();
        Entity entity = e.getEntity();
        String questNpcId = entity.getPersistentDataContainer().get(KEY_QUEST_NPC_ID, PersistentDataType.STRING);
        if (questNpcId != null && !questNpcId.isBlank()) {
            e.setCancelled(true);
            e.setDamage(0.0);
            return;
        }

        if (entity instanceof Player && damager instanceof Player) {
            e.setCancelled(true);
            return;}

        if (!(entity instanceof LivingEntity victim)) {
            return;
        }

        Entity realDamager = damager;
        if (damager instanceof Projectile proj && proj.getShooter() instanceof Entity shooter) {
            realDamager = shooter;
        }

// Wenn sowohl Angreifer als auch Opfer Custom-Mobs sind → kein Schaden
        if (realDamager instanceof LivingEntity dLe && victim instanceof LivingEntity vLe) {
            CustomMobType dType = customMobManager.getType(dLe);
            CustomMobType vType = customMobManager.getType(vLe);

            if (dType != null && vType != null) {
                e.setCancelled(true);
                return;
            }
        }

        if (realDamager instanceof Player && victim instanceof Player) {
            e.setCancelled(true);
            return;
        }





        // Wenn Damager Spieler ist und Mage-Waffe in der Hand hat → Melee ignorieren,
// denn der Schaden kommt vom Beam im AttackListener.
        Player attacker = null;
        boolean isProjectileAttack = false;

        if (damager instanceof Player p) {
            attacker = p;
        } else if (damager instanceof Projectile proj && proj.getShooter() instanceof Player p) {
            attacker = p;
            isProjectileAttack = true;
        }

// Melee mit Mage-Waffe komplett canceln
        if (attacker != null && !isProjectileAttack) {
            ItemStack hand = attacker.getInventory().getItemInMainHand();
            if (isMageWeapon(hand)) {
                Integer req = ItemStatUtils.readRequiredLevel(hand, itemKeys);
                boolean under = req != null && req > 0 && statsManager.getLevel(attacker).getLevel() < req;
                if (!under) {
                    e.setCancelled(true);
                    return;
                }
            }
        }


        if (attacker != null && !isProjectileAttack) {
            ItemStack hand = attacker.getInventory().getItemInMainHand();
            if (isBowWeapon(hand)) {
                Integer req = ItemStatUtils.readRequiredLevel(hand, itemKeys);
                boolean under = req != null && req > 0 && statsManager.getLevel(attacker).getLevel() < req;
                if (!under) {
                    e.setCancelled(true);
                    return;
                }
            }
        }


        // Explosive-Arrow-Pfeile NICHT nochmal normal verarbeiten
        if (damager instanceof Projectile proj &&
                proj.getScoreboardTags().contains("ability_explosive_arrow")) {
            e.setCancelled(true);
            return;
        }


        // Herausfinden, ob es ein Spieler-Angriff ist (Melee oder Projektil)
        attacker = null;
        isProjectileAttack = false;

        if (damager instanceof Player p) {

            attacker = p;
        } else if (damager instanceof Projectile proj && proj.getShooter() instanceof Player p) {
            attacker = p;
            isProjectileAttack = true;
        }

        double damage;
        boolean crit = false;


        // Royal Shield + Phase-Swap Unverwundbarkeit
        if (victim instanceof LivingEntity vLe && customMobManager.getType(vLe) == CustomMobType.SKELETON_PRINCE) {

            // Unverwundbar beim Phasenwechsel (per Metadata)
            if (vLe.hasMetadata("RICHARD_INVULN_UNTIL")) {
                long until = vLe.getMetadata("RICHARD_INVULN_UNTIL").get(0).asLong();
                if (System.currentTimeMillis() <= until) {
                    e.setCancelled(true);
                    return;
                } else {
                    vLe.removeMetadata("RICHARD_INVULN_UNTIL", plugin);
                }
            }


            // Royal Shield: 10% Chance, 30% weniger Damage
            if (random.nextDouble() < 0.10) {
                double d = e.getDamage();
                d *= 0.7;
                e.setDamage(d);
                damage = d;
            }
        }



        // --- 1) Spieler-Angriff (Melee oder Projektil) ---
        if (attacker != null) {
            lastHit.put(victim.getUniqueId(), attacker.getUniqueId());
            PlayerStats atk = statsManager.getStats(attacker);
            if (atk == null) return;

            ItemStack hand = attacker.getInventory().getItemInMainHand();
            boolean underLevel = false;
            Integer req = ItemStatUtils.readRequiredLevel(hand, itemKeys);
            if (req != null && req > 0) {
                int lvl = statsManager.getLevel(attacker).getLevel();
                underLevel = lvl < req;
            }

            // If the player does not meet the required level: no weapon damage, no abilities.
            // Melee behaves like a fist; projectiles deal no damage.
            if (underLevel && isProjectileAttack) {
                e.setDamage(0.0);
                return;
            }

            // Attack-Speed-Cooldown NUR für Melee
            if (!isProjectileAttack) {
                if (!canAttackNow(attacker, atk)) {
                    e.setCancelled(true);
                    return;
                }
            }

            // Extended-Reach/Range NUR für Melee
            if (!isProjectileAttack) {
                boolean allowExtended = CustomReach.consumeIfMatches(attacker.getUniqueId(), victim);

                if (!allowExtended) {
                    double dist = attacker.getEyeLocation().distance(
                            victim.getLocation().add(0, victim.getHeight() * 0.5, 0)
                    );
                    // If weapon is under-leveled, do NOT grant extended reach.
                    double allowedRange = underLevel ? 4.5 : atk.getRange();
                    if (dist > allowedRange) {
                        e.setCancelled(true);
                        return;
                    }
                }
            }

            if (underLevel) {
                // fist-like
                crit = false;
                damage = 1.0;
            } else {
                // Basis-Schaden + Crit (Weapon Scaling)
                crit = rollCrit(atk.getCritChance());
                // Waffen-Damage mit Attribut-Scaling berechnen
                String weaponScaling = ItemStatUtils.readWeaponScaling(hand, itemKeys);
                if (weaponScaling != null && !weaponScaling.isBlank()) {
                    // Weapon-basierter Schaden + Attribut-Scaling
                    damage = ItemStatUtils.getEffectiveWeaponDamage(hand, itemKeys, atk);
                } else {
                    // Fallback: normaler getDamage() (Basis + Item-Schaden)
                    damage = atk.getDamage();
                }
                if (crit) {
                    damage *= (atk.getCritDamage() / 100.0);
                }

                // Damage-Boost
                UUID aid = attacker.getUniqueId();
                if (DamageBoostState.isActive(aid)) {
                    damage *= DamageBoostState.getMultiplier(aid);
                }
            }

            // ---- Bogen-Schaden nach Aufladung skalieren ----
            if (isProjectileAttack && e.getDamager() instanceof Arrow arrow) {
                PersistentDataContainer pdc = arrow.getPersistentDataContainer();
                Float forceObj = pdc.get(KEY_BOW_FORCE, PersistentDataType.FLOAT);

                if (forceObj != null) {
                    double force = forceObj; // 0.0–1.0

                    // Nur bei voll aufgeladenem Schuss 100% Schaden,
                    // sonst linear weniger:
                    // force = 1.0 → 100%
                    // force = 0.5 → 50% usw.
                    damage *= force;

                    // Optional: minimaler Schaden, falls du kein 0-Damage willst:
                    // double scaled = 0.2 + 0.8 * force; // 20–100%
                    // damage *= scaled;
                }
            }


        } else {
            // --- 2) Damager ist KEIN Spieler (Zombie, Skeleton, Custom-Mob, etc.) ---
            damage = computeMobDamage(e);
        }


// Spieler -> CustomMob: globalen Threat aufbauen
        if (realDamager instanceof Player player && victim instanceof LivingEntity vLe) {
            CustomMobType vType = customMobManager.getType(vLe);
            if (vType != null) {
                double threat = e.getDamage(); // oder getFinalDamage(), wenn du willst
                if (threat < 0.1) threat = 0.1;
                aggroManager.addThreat(player, threat);
            }
            // Paladin-Debuff: 50% weniger Damage
            if (SkeletonPaladinLogic.hasPaladinDebuff(player)) {
                damage *= 0.5;
            }
        }



// CustomMob -> Spieler: auch etwas Threat für den Spieler
        if (victim instanceof Player player && realDamager instanceof LivingEntity mobLe) {
            CustomMobType mType = customMobManager.getType(mobLe);
            if (mType != null) {
                double threat = e.getDamage() * 0.5; // nur halber Wert z.B.
                if (threat > 0.0) {
                    aggroManager.addThreat(player, threat);
                }
            }
        }



        // --- Tank-Redirect: Teil des Schadens auf nahen Skeleton Tank umlenken ---
        if (customMobManager != null && victim instanceof LivingEntity leVictim) {
            CustomMobType vType = customMobManager.getType(leVictim);
            if (vType != null && vType != CustomMobType.SKELETON_TANK) {
                damage = redirectPartToNearbyTank(leVictim, damage);
            }
        }



        // --- 3) Schaden anwenden je nach Ziel-Typ ---
        if (victim instanceof Player def) {
            // Custom-HP für Spieler
            PlayerStats defStats = statsManager.getStats(def);
            if (defStats == null) return;

            // Block Chance: chance to completely block the hit
            double blockChance = defStats.getBlockChance();
            if (blockChance > 0 && ThreadLocalRandom.current().nextDouble(0.0, 100.0) < blockChance) {
                e.setCancelled(true);
                // Visual feedback
                def.getWorld().playSound(def.getLocation(), org.bukkit.Sound.ITEM_SHIELD_BLOCK, 0.8f, 1.0f);
                def.getWorld().spawnParticle(Particle.SWEEP_ATTACK,
                        def.getLocation().add(0, def.getHeight() * 0.5, 0),
                        6, 0.3, 0.3, 0.3, 0.0);
                return;
            }

            double maxHp = defStats.getHealth();          // Max-HP (Base + Items)
            if (maxHp <= 0) maxHp = 1.0;

            double curHp = defStats.getCurrentHealth();   // aktuelle HP
            if (curHp <= 0 || curHp > maxHp) {
                curHp = maxHp;
            }


            if (customMobManager != null && damager instanceof LivingEntity mobLe) {
                CustomMobType mobType = customMobManager.getType(mobLe);

                if (mobType == CustomMobType.SKELETON_TANK) {

                    damage = applyTankShieldBash(mobLe, def, damage);

                } else if (mobType == CustomMobType.SKELETON_ASSASSIN) {

                    double mult = SkeletonAssassinState.consumeDamageMultiplier(mobLe.getUniqueId());
                    damage *= mult;

                } else if (mobType == CustomMobType.SKELETON_NECROMANCER) {

                    boolean isRangedHit = false;

                    if (mobLe.hasMetadata(META_NECRO_RANGED)) {
                        isRangedHit = true;
                        mobLe.removeMetadata(META_NECRO_RANGED, plugin); // Flag verbrauchen
                    }

                    if (!isRangedHit) {
                        // Das ist ein "normaler" Melee-Hit → komplett unterdrücken
                        e.setCancelled(true);
                        return;
                    }

                    // RANGED-Hit → Damage normal über unser System
                    damage = applyNecromancerDamage(mobLe, def, damage);
                }
                else if (mobType == CustomMobType.SKELETON_MAGE) {

                    boolean isSpellHit = false;

                    if (mobLe.hasMetadata(META_MAGE_SPELL)) {
                        isSpellHit = true;
                        mobLe.removeMetadata(META_MAGE_SPELL, plugin);
                    }

                    if (!isSpellHit) {
                        // Melee-Hit -> komplett unterdrücken
                        e.setCancelled(true);
                        return;
                    }

                    // Spell-Hit: Schaden über unser Mage-System, Knockback 0
                    damage = applyMageDamage(mobLe, damage);

                    // Knockback verhindern
                    def.setMetadata("NO_KB", new FixedMetadataValue(plugin, true));
                }
                else if (mobType == CustomMobType.SKELETON_PRINCE) {

                    // Attack-Type aus Metadata lesen (EXECUTION, DASH, SHARD, DAGGER, PHASE_EXPLOSION, null = Melee)
                    String mode = null;
                    if (mobLe.hasMetadata("richard_attack_type")) {
                        mode = mobLe.getMetadata("richard_attack_type").get(0).asString();
                        mobLe.removeMetadata("richard_attack_type", plugin);
                    }

                    double base = customMobManager.getDamage(mobLe); // eigene Methode, z.B. level-basiert (oder fester Wert)

                    if ("EXECUTION".equals(mode)) {
                        base *= 5.0;          // 500%
                    } else if ("DASH".equals(mode)) {
                        base *= 2.0;          // 200%
                    } else if ("SHARD".equals(mode)) {
                        base *= 1.0;          // 100%
                    } else if ("DAGGER".equals(mode)) {
                        base *= 1.5;          // 150%
                    } else if ("PHASE_EXPLOSION".equals(mode)) {
                        base *= 2.0;          // z.B. 200% beim Phasenwechsel
                    } else {
                        // normaler Melee
                        // Bloodied Combo: extra Damage auf nächste n Hits
                        int comboBoost = RichardBossState.consumeComboBonus(mobLe.getUniqueId());
                        if (comboBoost > 0) {
                            base *= 1.5; // +50% auf Combo-Hits
                        }
                    }

                    // Phase 2: +50% Damage
                    if (RichardBossState.isPhase2(mobLe.getUniqueId())) {
                        base *= 1.5;
                    }

                    damage = base;

                    // Lifesteal bei Execution: 20%
                    if ("EXECUTION".equals(mode) && damage > 0) {
                        double maxHp1 = customMobManager.getMaxHp(mobLe);
                        double curHp1 = customMobManager.getCurrentHp(mobLe);
                        double heal = damage * 0.2;
                        double newHp = Math.min(curHp1 + heal, maxHp1);
                        customMobManager.setCurrentHp(mobLe, newHp);
                        customMobManager.updateHpName(mobLe);
                    }
                }


            }




            double armor = defStats.getArmor();
            double finalDmg = applyArmor(damage, armor);
            damage = finalDmg;


            double newHp = curHp - damage;

            if (newHp <= 0) {
                // Spieler stirbt in unserem System
                defStats.setCurrentHealth(0.0);

                // Vanilla-Tod auslösen (Death-Screen, Respawn, etc.)
                e.setDamage(1000.0); // genug, um sicher zu töten
            } else {
                // Spieler überlebt
                defStats.setCurrentHealth(newHp);
                e.setDamage(0.0); // KEIN Vanilla-Schaden mehr auf Herzen
            }

            } else {
                if (customMobManager != null
                    && victim instanceof LivingEntity le
                    && customMobManager.getType(le) != null) {

                    // ---- Custom-Mob-HP/Damage-System ----
                    double maxHp = customMobManager.getMaxHp(le);
                    if (maxHp <= 0) maxHp = 1.0;

                    double curHp = customMobManager.getCurrentHp(le);
                    if (curHp <= 0 || curHp > maxHp) {
                        curHp = maxHp;
                    }

                    // Armor anwenden (einfaches Beispiel)
                    double armor = customMobManager.getArmor(le);
                    double finalDmg = applyArmor(damage, armor);
                    damage = finalDmg;

                    double newHp = curHp - finalDmg;

                    if (newHp <= 0) {
                       customMobManager.setCurrentHp(le, 0.0);
                       // Vanilla-Tod auslösen, damit XP/Loot-Listener sauber greifen
                       e.setDamage(1000.0);
                    } else {
                       customMobManager.setCurrentHp(le, newHp);
                       e.setDamage(0.0); // keine Vanilla-HP runter

                        // kleine Hurt-Animation
                     le.playHurtAnimation(1.0f);
                    }
                        customMobManager.updateHpName(le);
                } else {
                    // ---- normale Vanilla-Mobs wie bisher ----
                    double before = victim.getHealth();
                    double after = Math.max(0.0, before - damage);

                    e.setDamage(0.0);
                    victim.setHealth(after);
                }
            }


        // --- Spezialfähigkeit: Skeleton Archer teleportiert sich beim Treffer ---
        if (customMobManager != null &&
                attacker != null &&                       // nur bei Spieler-Hits
                victim instanceof LivingEntity leVictim) {

            CustomMobType vType = customMobManager.getType(leVictim);
            if (vType == CustomMobType.SKELETON_ARCHER) {
                handleArcherHitTeleport(leVictim, attacker);
            }
        }


        // --- 5) Feedback: Damage-Number & Crit-Partikel ---
        var rand = ThreadLocalRandom.current();
        double xOff = (rand.nextDouble() - 0.5) * 0.6;
        double zOff = (rand.nextDouble() - 0.5) * 0.6;

        var base = victim.getLocation().add(0, victim.getHeight() * 1, 0);
        base.add(xOff, 0, zOff);

        numbers.show(victim.getWorld(), base, damage, crit);

        if (crit) {
            victim.getWorld().spawnParticle(
                    Particle.CRIT,
                    victim.getLocation().add(0, victim.getHeight() + 0.5, 0),
                    25, 0.4, 0.4, 0.4, 0.05
            );
        }
    }

    private boolean rollCrit(double critChancePercent) {
        if (critChancePercent <= 0) return false;
        return ThreadLocalRandom.current().nextDouble(0.0, 100.0) < critChancePercent;
    }

    /**
     * Attack-Speed-Logik:
     * - attackSpeed = Angriffe pro Sekunde
     * - cooldownMillis = 1000 / attackSpeed
     * Wir benutzen Systemzeit, nicht Welt-Ticks → unabhängig von TPS & Welt.
     */
    private boolean canAttackNow(Player p, PlayerStats atk) {
        double aps = atk.getAttackSpeed(); // Angriffe pro Sekunde

        // Sicherheits-Clamp
        if (aps < 0.1) aps = 0.1;     // max 10 Sekunden Cooldown
        if (aps > 20.0) aps = 20.0;   // min 0.05s (1 Tick) Cooldown

        double cooldownSeconds = 1.0 / aps;
        long cooldownNs = (long) (cooldownSeconds * 1_000_000_000L);

        long now = System.nanoTime();
        UUID id = p.getUniqueId();
        Long last = lastAttackTimeNs.get(id);

        if (last != null) {
            long diff = now - last;
            if (diff < cooldownNs) {
                return false;
            }
        }

        lastAttackTimeNs.put(id, now);
        return true;
    }

    /**
     * Bestimmt den Schaden eines NICHT-Spieler-Damagers.
     * - Wenn die Quelle ein Custom-Mob ist (auch als Shooter eines Projektils):
     *      → damageAt(level) aus CustomMobType.
     * - Sonst: Vanilla-FinalDamage.
     */
    private double computeMobDamage(EntityDamageByEntityEvent e) {
        double vanilla = e.getFinalDamage();

        if (customMobManager == null) {
            return vanilla;
        }

        Entity damager = e.getDamager();
        LivingEntity src = null;

        // Projektile (z.B. Skeleton-Pfeile)
        if (damager instanceof Projectile proj && proj.getShooter() instanceof LivingEntity shooter) {
            src = shooter;
        }
        // Direkter Melee-Hit von einem Mob
        else if (damager instanceof LivingEntity le && !(damager instanceof Player)) {
            src = le;
        }

        if (src == null) {
            return vanilla;
        }

        CustomMobType type = customMobManager.getType(src);
        if (type == null) {
            return vanilla; // normaler Vanilla-Mob
        }

        int lvl = customMobManager.getLevel(src);
        if (lvl <= 0) lvl = 1;

        double dmg = type.damageAt(lvl);
        return dmg > 0 ? dmg : vanilla;
    }

    /**
     * Allgemeiner Handler für NICHT-Entity-Schaden (Fall, Feuer, Lava, Explosion, etc.)
     * Alles, was nicht über EntityDamageByEntityEvent kommt, landet hier.
     */
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onGenericDamage(EntityDamageEvent e) {
        // EntityDamageByEntityEvents werden bereits oben in onDamage behandelt
        if (e instanceof EntityDamageByEntityEvent) return;

        if (!(e.getEntity() instanceof Player p)) return;

        PlayerStats ps = statsManager.getStats(p);
        if (ps == null) return;

        double maxHp = ps.getHealth();          // dein MaxHP (Base + Items)
        if (maxHp <= 0) maxHp = 1.0;

        double curHp = ps.getCurrentHealth();   // dein aktuelles HP
        if (curHp <= 0 || curHp > maxHp) {
            curHp = maxHp;                      // initialisieren/clampen
        }

        // --- Basis-Schaden von Vanilla holen ---
        double base = e.getFinalDamage();
        if (base <= 0.0) {
            e.setDamage(0.0);
            return;
        }

        // --- Skalierung je nach Ursache ---
        double dmg = base;
        double scale = 1.0;
        double maxFraction = 0.0; // 0 = kein Cap

        switch (e.getCause()) {
            case LAVA, FIRE, FIRE_TICK -> {
                scale = 0.25;          // 1/4 des Vanilla-Schadens
                maxFraction = 0.10;   // pro Tick max 10% MaxHP
            }
            case HOT_FLOOR -> { // Magma-Block
                scale = 0.25;
                maxFraction = 0.05;   // max 5% MaxHP pro Tick
            }
            case CONTACT -> { // Kaktus
                scale = 0.25;
                maxFraction = 0.03;   // 3% HP max pro Tick
            }
            case POISON -> {
                scale = 0.3;
                maxFraction = 0.05;
            }
            // andere Ursachen behalten erstmal 1:1 Schaden
            default -> {
                scale = 1.0;
                maxFraction = 0.0;
            }
        }

        dmg = base * scale;
        if (maxFraction > 0.0) {
            dmg = Math.min(dmg, maxHp * maxFraction);
        }

        if (dmg <= 0.0) {
            e.setDamage(0.0);
            return;
        }
        double playerArmor = ps.getArmor();
        double SipDamage = applyArmor(dmg, playerArmor);
        dmg = SipDamage;
        double newHp = curHp - dmg;

        if (newHp <= 0) {
            // Im eigenen System tot
            ps.setCurrentHealth(0.0);

            // Bukkit wirklich töten lassen (Death-Screen / Respawn)
            e.setDamage(1000.0); // genug, um den Spieler sicher zu killen
        } else {
            // Spieler überlebt: nur Custom-HP runter, Vanilla-Schaden unterdrücken
            ps.setCurrentHealth(newHp);
            e.setDamage(0.0); // keine Vanilla-Herzen verlieren
        }
    }

    private static final int MAGE_MODEL_ID = 2001;

    private boolean isMageWeapon(ItemStack item) {
        if (item == null || !item.hasItemMeta()) return false;
        ItemMeta meta = item.getItemMeta();
        return meta.hasCustomModelData() && meta.getCustomModelData() == MAGE_MODEL_ID;
    }

    private static final int BOW_MODEL_ID = 3001;

    private boolean isBowWeapon(ItemStack item) {
        if (item == null || !item.hasItemMeta()) return false;
        ItemMeta meta = item.getItemMeta();
        return meta.hasCustomModelData() && meta.getCustomModelData() == BOW_MODEL_ID;
    }


    private double applyArmor(double damage, double armor) {
        if (armor <= 0) return damage;
        // Beispiel-Formel: je mehr Armor, desto weniger Damage, aber mit abnehmendem Nutzen
        double reduction = armor / (armor + 1000.0); // 1000 = "Skalierungs-Konstante"
        double finalDmg = damage * (1.0 - reduction);
        return Math.max(0.0, finalDmg);
    }

    /**
     * Leitet einen Teil des Schadens von victim auf einen nahen SKELETON_TANK um.
     * Gibt den verbleibenden Schaden für das eigentliche Opfer zurück.
     */
    private double redirectPartToNearbyTank(LivingEntity victim, double damage) {
        if (damage <= 0 || customMobManager == null) return damage;

        var world = victim.getWorld();
        var center = victim.getLocation();

        LivingEntity foundTank = null;

        for (Entity e : world.getNearbyEntities(center, TANK_REDIRECT_RADIUS, TANK_REDIRECT_RADIUS, TANK_REDIRECT_RADIUS)) {
            if (!(e instanceof LivingEntity le)) continue;
            if (le.isDead() || !le.isValid()) continue;

            CustomMobType type = customMobManager.getType(le);
            if (type == CustomMobType.SKELETON_TANK) {
                foundTank = le;
                break; // ersten Tank nehmen
            }
        }

        if (foundTank == null) {
            return damage; // kein Tank in Reichweite
        }

        double redirect = damage * TANK_REDIRECT_PERCENT;
        double remain   = damage - redirect;
        if (redirect <= 0) return damage;

        applyRedirectDamageToTank(foundTank, redirect);

        // optional: kleines Partikel- oder ActionBar-Feedback
        victim.getWorld().spawnParticle(
                Particle.SMOKE,
                foundTank.getLocation().add(0, foundTank.getHeight() * 0.8, 0),
                10, 0.3, 0.3, 0.3, 0.0
        );

        return remain;
    }

    private void applyRedirectDamageToTank(LivingEntity tank, double redirectedDamage) {
        if (customMobManager == null || redirectedDamage <= 0) return;

        // nur Custom-Mob-Tank benutzen
        CustomMobType t = customMobManager.getType(tank);
        if (t != CustomMobType.SKELETON_TANK) return;

        double maxHp = customMobManager.getMaxHp(tank);
        if (maxHp <= 0) maxHp = 1.0;

        double curHp = customMobManager.getCurrentHp(tank);
        if (curHp <= 0 || curHp > maxHp) {
            curHp = maxHp;
        }

        double armor = customMobManager.getArmor(tank);
        double finalDmg = applyArmor(redirectedDamage, armor);

        double newHp = curHp - finalDmg;

        // kleine Damage-Number am Tank (optional)
        var base = tank.getLocation().add(0, tank.getHeight() * 0.8, 0);
        numbers.show(tank.getWorld(), base, finalDmg, false);

        if (newHp <= 0) {
            customMobManager.setCurrentHp(tank, 0.0);
            // Vanilla-Tod auslösen -> Loot/XP etc.
            tank.setHealth(0.0);
        } else {
            customMobManager.setCurrentHp(tank, newHp);
            tank.playHurtAnimation(1.0f);
            customMobManager.updateHpName(tank);
        }
    }

    private void handleArcherHitTeleport(LivingEntity archer, Player attacker) {
        UUID id = archer.getUniqueId();
        long now = System.currentTimeMillis();
        long last = archerTeleportCdMs.getOrDefault(id, 0L);

        long cdMs = 3000; // 3 Sekunden Cooldown
        if (now - last < cdMs) {
            return;
        }

        archerTeleportCdMs.put(id, now);

        var from = archer.getLocation();
        var toPlayer = attacker.getLocation();

        // Richtung: weg vom Spieler
        Vector dirBack = from.toVector().subtract(toPlayer.toVector());
        dirBack.setY(0);

        if (dirBack.lengthSquared() < 0.0001) {
            dirBack = from.getDirection().multiply(-1);
        }

        double distance = 3.5;

        // 1) Versuch: nach hinten (vom Spieler weg)
        if (tryTeleportRelative(archer, dirBack, distance)) {
            return;
        }

        // 2) Versuch: nach links drehen
        Vector left = new Vector(-dirBack.getZ(), 0, dirBack.getX()); // 90° links
        if (tryTeleportRelative(archer, left, distance)) {
            return;
        }

        // 3) Versuch: nach rechts drehen
        Vector right = new Vector(dirBack.getZ(), 0, -dirBack.getX()); // 90° rechts
        tryTeleportRelative(archer, right, distance);
    }

    private boolean tryTeleportRelative(LivingEntity archer, Vector dir, double distance) {
        var world = archer.getWorld();
        var from = archer.getLocation().clone();

        dir = dir.clone();
        dir.setY(0);
        if (dir.lengthSquared() < 0.0001) return false;
        dir.normalize();

        var targetVec = from.toVector().add(dir.multiply(distance));
        var target = new org.bukkit.Location(world, targetVec.getX(), from.getY(), targetVec.getZ());

        // 1) Linien-Sicht prüfen (keine Wand dazwischen)
        var ray = world.rayTraceBlocks(
                from.clone().add(0, archer.getHeight() * 0.5, 0),
                dir,
                distance
        );
        if (ray != null) {
            // Es wurde ein Block zwischen from und target getroffen → Wand
            return false;
        }

        // 2) Platz am Ziel prüfen (Fuß + Kopf frei)
        var feet = world.getBlockAt(target.getBlockX(), target.getBlockY(), target.getBlockZ());
        var head = world.getBlockAt(target.getBlockX(), target.getBlockY() + 1, target.getBlockZ());
        if (feet.getType().isSolid() || head.getType().isSolid()) {
            return false;
        }

        // Teleport + Effekte
        world.spawnParticle(Particle.SMOKE, from.add(0, archer.getHeight() * 0.5, 0), 20, 0.2, 0.4, 0.2, 0.01);
        world.playSound(from, org.bukkit.Sound.ENTITY_ENDERMAN_TELEPORT, 0.3f, 1.2f);

        archer.teleport(target);

        world.spawnParticle(Particle.SMOKE, target.add(0, archer.getHeight() * 0.5, 0), 20, 0.2, 0.4, 0.2, 0.01);

        return true;
    }



    private double applyTankShieldBash(LivingEntity tank, Player target, double baseDamage) {
        UUID id = tank.getUniqueId();
        long now = System.currentTimeMillis();
        long last = tankShieldBashCdMs.getOrDefault(id, 0L);

        // nur alle X ms Bash
        if (now - last < TANK_BASH_CD_MS) {
            return baseDamage;
        }
        tankShieldBashCdMs.put(id, now);

        double bashMult = 1.5; // 150% Schaden
        double finalDmg = baseDamage * bashMult;

        // Knockback-Richtung: Spieler weg vom Tank
        var from = tank.getLocation();
        var to   = target.getLocation();

        Vector kbDir = to.toVector().subtract(from.toVector());
        if (kbDir.lengthSquared() > 0.0001) {
            kbDir.normalize();              // nur Richtung (horizontal)
            double horizontal = 0.7;        // wegschubsen
            double vertical   = 1;        // hochschubsen

            kbDir.multiply(horizontal);
            kbDir.setY(vertical);

            Vector finalKb = kbDir.clone();

            // WICHTIG: 1 Tick später anwenden
            tank.getServer().getScheduler().runTask(plugin, () -> {
                if (!target.isDead() && target.isValid()) {
                    target.setVelocity(finalKb);
                }
            });
        }



        // kurzer Slow
        target.addPotionEffect(new org.bukkit.potion.PotionEffect(
                PotionEffectType.SLOWNESS,
                60,  // 2 Sekunden
                1,   // Stufe 2
                false, false, true
        ));

        // Effekte
        var world = tank.getWorld();
        world.spawnParticle(
                Particle.SWEEP_ATTACK,
                tank.getLocation().add(0, tank.getHeight() * 0.5, 0),
                10, 0.3, 0.3, 0.3, 0.0
        );
        world.playSound(
                tank.getLocation(),
                org.bukkit.Sound.ITEM_SHIELD_BLOCK,
                0.3f, 0.8f
        );

        return finalDmg;
    }

    private double applyNecromancerDamage(LivingEntity necro, LivingEntity target, double currentDamage) {
        int level = customMobManager.getLevel(necro);
        if (level <= 0) level = 1;

        // Basisspell-Damage – hier kannst du feinjustieren
        double base = 4.0 + (level - 1) * 0.75;

        // Falls du noch globale Modifier/Armor-Skalierung hast, kannst du die hier einbauen,
        // ansonsten einfach:
        return base;
    }

    private double applyMageDamage(LivingEntity mage, double baseDamage) {
        int level = customMobManager.getLevel(mage);
        if (level <= 0) level = 1;

        // Einheitlicher Spell-Damage für Flame Circle & Fire-Beam
        double damage = 6.0 + (level - 1) * 0.7;
        return damage;
    }

    @EventHandler
    public void onKnockback(EntityKnockbackEvent e) {
        Entity victim = e.getEntity();

        if (victim.hasMetadata("NO_KB")) {
            e.setCancelled(true); // Knockback vollständig blockieren
            victim.removeMetadata("NO_KB", plugin);
        }
    }



}
