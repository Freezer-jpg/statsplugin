package de.deinname.statsplugin.combat;

import de.deinname.statsplugin.mobs.CustomMobManager;
import de.deinname.statsplugin.mobs.CustomMobType;
import org.bukkit.entity.*;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.ProjectileHitEvent;
import org.bukkit.metadata.FixedMetadataValue;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.projectiles.ProjectileSource;
import org.bukkit.util.Vector;

public class ProjectilePierceListener implements Listener {

    private static final String META_PIERCE_COUNT = "mmo_pierce_count";
    private static final int MAX_PIERCE = 3; // wie oft ein Pfeil „durchgehen“ darf

    private final JavaPlugin plugin;
    private final CustomMobManager mobManager;

    public ProjectilePierceListener(JavaPlugin plugin, CustomMobManager mobManager) {
        this.plugin = plugin;
        this.mobManager = mobManager;
    }

    @EventHandler
    public void onProjectileHit(ProjectileHitEvent e) {
        Projectile proj = e.getEntity();

        // nur für Pfeile / Trident etc.
        if (!(proj instanceof Arrow) && !(proj instanceof Trident)) {
            return;
        }

        ProjectileSource shooterSource = proj.getShooter();
        if (!(shooterSource instanceof Entity shooterEntity)) {
            // kein Entity als Schütze (z.B. Dispenser) → ignorieren
            return;
        }

        Entity hit = e.getHitEntity();
        if (!(hit instanceof LivingEntity hitLe)) {
            return; // nur Entity-Hits relevant, Block-Hits normal lassen
        }

        // nur wenn Shooter und Getroffener Allies sind → durchschießen
        if (!isAlly(shooterEntity, hitLe)) {
            return;
        }

        // Pierce-Limit
        int pierceCount = 0;
        if (proj.hasMetadata(META_PIERCE_COUNT)) {
            pierceCount = proj.getMetadata(META_PIERCE_COUNT).get(0).asInt();
        }
        if (pierceCount >= MAX_PIERCE) {
            return;
        }

        Vector vel = proj.getVelocity();
        if (vel.lengthSquared() < 0.0001) {
            return;
        }

        Vector dir = vel.clone().normalize();

        // neue Spawn-Position etwas „hinter“ dem Ziel
        var spawnLoc = proj.getLocation().clone().add(dir.multiply(0.75));
        spawnLoc.setPitch(proj.getLocation().getPitch());
        spawnLoc.setYaw(proj.getLocation().getYaw());

        // richtige Bukkit-Klasse bestimmen
        Class<? extends Projectile> projClass;
        if (proj instanceof Arrow) {
            projClass = Arrow.class;
        } else if (proj instanceof Trident) {
            projClass = Trident.class;
        } else {
            return;
        }

        // neuen Projectile spawnen
        Projectile newProj = proj.getWorld().spawn(spawnLoc, projClass);
        newProj.setVelocity(vel);
        newProj.setShooter(shooterSource);

        if (proj instanceof Arrow oldArrow && newProj instanceof Arrow newArrow) {
            newArrow.setCritical(oldArrow.isCritical());
            newArrow.setDamage(oldArrow.getDamage());
            newArrow.setPickupStatus(oldArrow.getPickupStatus());
        }
        if (proj instanceof Trident oldTri && newProj instanceof Trident newTri) {
            newTri.setDamage(oldTri.getDamage());
            newTri.setPickupStatus(oldTri.getPickupStatus());
        }

        newProj.setMetadata(META_PIERCE_COUNT, new FixedMetadataValue(plugin, pierceCount + 1));

        proj.remove();
    }


    /**
     * Very simple Ally-Logik:
     * - alle Spieler sind untereinander Allies
     * - alle Custom-Mobs sind untereinander Allies
     */
    private boolean isAlly(Entity a, Entity b) {
        // Spieler <-> Spieler
        if (a instanceof Player && b instanceof Player) {
            return true;
        }

        // CustomMob <-> CustomMob
        CustomMobType ta = (a instanceof LivingEntity la) ? mobManager.getType(la) : null;
        CustomMobType tb = (b instanceof LivingEntity lb) ? mobManager.getType(lb) : null;

        if (ta != null && tb != null) {
            return true;
        }

        return false;
    }
}
