package de.deinname.statsplugin.mobs;

import de.deinname.statsplugin.combat.AggroManager;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.World;
import org.bukkit.attribute.Attribute;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.Listener;
import org.bukkit.metadata.FixedMetadataValue;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

public class SkeletonPaladinLogic implements Listener {

    private static final String META_PALADIN_DEBUFF = "paladin_damage_debuff_until";

    private final JavaPlugin plugin;
    private final CustomMobManager mobManager;
    private final AggroManager aggroManager;

    private final Map<UUID, Long> lastShockwave = new HashMap<>();
    private static final long SHOCKWAVE_CD_MS = 10_000L;
    private static final double SHOCKWAVE_RADIUS = 3.0;

    public SkeletonPaladinLogic(JavaPlugin plugin,
                                CustomMobManager mobManager,
                                AggroManager aggroManager) {
        this.plugin = plugin;
        this.mobManager = mobManager;
        this.aggroManager = aggroManager;

        new BukkitRunnable() {
            @Override
            public void run() {
                tickPaladins();
            }
        }.runTaskTimer(plugin, 40L, 20L); // alle 1s
    }

    private void tickPaladins() {
        long now = System.currentTimeMillis();

        for (World w : Bukkit.getWorlds()) {
            for (LivingEntity le : w.getLivingEntities()) {
                if (mobManager.getType(le) != CustomMobType.SKELETON_PALADIN) continue;
                if (!le.isValid() || le.isDead()) continue;

                UUID id = le.getUniqueId();
                long last = lastShockwave.getOrDefault(id, 0L);
                if (now - last < SHOCKWAVE_CD_MS) continue;

                // nur wenn in der Nähe jemand kämpft
                Player target = aggroManager.getTopTarget(le, 12.0);
                if (target == null) continue;

                lastShockwave.put(id, now);
                doShockwave(le);
            }
        }
    }

    private void doShockwave(LivingEntity paladin) {
        Location center = paladin.getLocation().add(0, 0.1, 0);
        World w = paladin.getWorld();

        // goldener Partikelkreis
        int points = 30;
        double r = SHOCKWAVE_RADIUS;
        for (int i = 0; i < points; i++) {
            double angle = 2 * Math.PI * i / points;
            double dx = Math.cos(angle) * r;
            double dz = Math.sin(angle) * r;
            Location pLoc = center.clone().add(dx, 0, dz);
            w.spawnParticle(Particle.TOTEM_OF_UNDYING, pLoc, 1, 0, 0.05, 0, 0);
        }

        w.spawnParticle(Particle.END_ROD, center, 30, r, 0.2, r, 0.05);
        w.playSound(center, org.bukkit.Sound.BLOCK_BEACON_POWER_SELECT, 0.4f, 1.6f);


// Heal für ihn + alle Custom-Mobs im Radius – über unser Custom-HP-System
        for (LivingEntity le : w.getLivingEntities()) {
            if (le.getLocation().distanceSquared(center) > r * r) continue;

            CustomMobType type = mobManager.getType(le);
            if (type == null) continue;

            // Custom HP aus dem MobManager
            double maxHp = mobManager.getMaxHp(le);
            double curHp = mobManager.getCurrentHp(le);

            // 10% Heal (kannst du natürlich anpassen)
            double heal = maxHp * 0.10;
            double newHp = Math.min(curHp + heal, maxHp);

            mobManager.setCurrentHp(le, newHp);
            mobManager.updateHpName(le); // damit die HP-Anzeige im Namen stimmt
        }



        // Spieler debuff: 50% weniger Damage für 5s
        long debuffUntil = System.currentTimeMillis() + 5000L;

        for (Player p : w.getPlayers()) {
            if (p.getGameMode() != GameMode.SURVIVAL) continue;
            if (p.getLocation().distanceSquared(center) > r * r) continue;

            p.addPotionEffect(new PotionEffect(PotionEffectType.GLOWING, 60, 0, false, false, true));
            p.setMetadata(META_PALADIN_DEBUFF,
                    new FixedMetadataValue(plugin, debuffUntil));
        }
    }

    public static boolean hasPaladinDebuff(Player p) {
        if (!p.hasMetadata(META_PALADIN_DEBUFF)) return false;
        long until = p.getMetadata(META_PALADIN_DEBUFF).get(0).asLong();
        if (System.currentTimeMillis() > until) {
            p.removeMetadata(META_PALADIN_DEBUFF, (JavaPlugin) p.getServer().getPluginManager().getPlugin("StatsPlugin"));
            return false;
        }
        return true;
    }
}
