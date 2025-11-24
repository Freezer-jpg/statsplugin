package de.deinname.statsplugin.mobs;

import org.bukkit.entity.Arrow;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Skeleton;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityShootBowEvent;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.util.Vector;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

public class SkeletonArcherShootListener implements Listener {

    private final CustomMobManager customMobManager;
    private final JavaPlugin plugin;

    // Cooldown für Rapid Shot
    private final Map<UUID, Long> archerRapidShotCd = new HashMap<>();
    private static final long RAPID_SHOT_CD_MS = 8000; // 8 Sekunden

    public SkeletonArcherShootListener(JavaPlugin plugin, CustomMobManager customMobManager) {
        this.plugin = plugin;
        this.customMobManager = customMobManager;
    }

    @EventHandler(priority = EventPriority.NORMAL, ignoreCancelled = true)
    public void onShoot(EntityShootBowEvent e) {
        if (!(e.getEntity() instanceof Skeleton sk)) return;
        if (!(e.getProjectile() instanceof Arrow mainArrow)) return;

        // Nur custom Archer
        if (customMobManager.getType(sk) != CustomMobType.SKELETON_ARCHER) return;

        // --- Cooldown prüfen ---
        UUID id = sk.getUniqueId();
        long now = System.currentTimeMillis();
        long last = archerRapidShotCd.getOrDefault(id, 0L);

        if (now - last < RAPID_SHOT_CD_MS) {
            return; // Cooldown nicht fertig → normaler Schuss
        }

        // Cooldown setzen
        archerRapidShotCd.put(id, now);

        // Rapid Shot aktiv!
        Vector baseVel = mainArrow.getVelocity();

        for (int i = 0; i < 2; i++) {
            Arrow extra = sk.getWorld().spawn(mainArrow.getLocation(), Arrow.class, a -> {
                a.setShooter(sk);
                Vector v = baseVel.clone();

                // leichte Streuung
                v.setX(v.getX() + (Math.random() - 0.5) * 0.25);
                v.setY(v.getY() + (Math.random() - 0.5) * 0.10);
                v.setZ(v.getZ() + (Math.random() - 0.5) * 0.25);

                a.setVelocity(v);
                a.setCritical(mainArrow.isCritical());
            });
        }

        // Optionales Feedback (Sound)
        sk.getWorld().playSound(
                sk.getLocation(),
                org.bukkit.Sound.ITEM_CROSSBOW_SHOOT, 1.0f, 1.4f
        );
    }
}
