package de.deinname.statsplugin.mobs;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Mob;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.world.ChunkUnloadEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.util.Transformation;
import org.bukkit.util.Vector;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.io.File;
import java.io.FileReader;
import java.nio.charset.StandardCharsets;
import java.util.EnumMap;
import java.util.Map;
import java.util.NavigableMap;
import java.util.TreeMap;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Boar Rig (ItemDisplay-based) with Idle+Walk blending from Animated Java 2 exported animation JSON.
 *
 * Put the exported file here (plugin data folder):
 *   plugins/StatsPlugin/boar_animations.json
 *
 * Expected animations in JSON:
 *   animation.model.idle
 *   animation.model.walk
 *
 * Your bone mapping (confirmed):
 *   group  = all together (ignored)
 *   group1 = body
 *   group2 = tail
 *   group3 = head (we do NOT use it for look; look is from entity head rotation)
 *   group4 = leg front left (FL)
 *   group5 = leg front right (FR)
 *   group6 = leg back right (BR)
 *   group7 = leg back left (BL)
 */
public final class BoarRigService implements Listener {

    // CMDs from your resource pack
    public static final int CMD_BODY = 10000;
    public static final int CMD_HEAD = 10100;
    public static final int CMD_LEG_FL = 10200;
    public static final int CMD_LEG_FR = 10300;
    public static final int CMD_LEG_BR = 10400;
    public static final int CMD_LEG_BL = 10500;
    public static final int CMD_TAIL = 10600;

    // Rig offsets (LOCAL to body yaw!)
    private static final double MODEL_OFFSET_Y = 2.50;
    private static final double MODEL_OFFSET_RIGHT = 0.00;   // + = right
    private static final double MODEL_OFFSET_FORWARD = -0.60; // + = forward

    private static final float VIEW_RANGE = 64.0f;

    // Smoothing
    private static final float BODY_YAW_SMOOTH = 0.25f;     // 0..1
    private static final float HEAD_YAW_SMOOTH = 0.18f;     // 0..1
    private static final float HEAD_YAW_CLAMP_DEG = 30.0f;  // limit head turn

    private static final Vector3f ZERO = new Vector3f(0f, 0f, 0f);

    private final JavaPlugin plugin;

    private final NamespacedKey KEY_RIG;          // on carrier
    private final NamespacedKey KEY_RIG_CARRIER;  // on display

    private final Map<UUID, BoarRig> rigs = new ConcurrentHashMap<>();
    private BukkitTask task;

    private AnimSet animSet = new AnimSet(); // empty fallback

    public BoarRigService(JavaPlugin plugin) {
        this.plugin = plugin;
        this.KEY_RIG = new NamespacedKey(plugin, "boar_rig");
        this.KEY_RIG_CARRIER = new NamespacedKey(plugin, "boar_rig_carrier");
    }

    public void start() {
        if (task != null) return;

        // Load animations once
        this.animSet = AnimSet.load(plugin, "boar_animations.json");

        task = plugin.getServer().getScheduler().runTaskTimer(plugin, () -> {
            rigs.forEach((carrierId, rig) -> {
                LivingEntity carrier = rig.getCarrier();
                if (carrier == null || carrier.isDead() || !carrier.isValid()) {
                    rig.destroy();
                    rigs.remove(carrierId);
                    return;
                }

                if (!rig.hasNearbyPlayers(48.0)) {
                    rig.followCarrierNoAnim();
                    return;
                }

                rig.tick();
            });
        }, 1L, 1L);
    }

    public void stop() {
        if (task != null) {
            task.cancel();
            task = null;
        }
        rigs.values().forEach(BoarRig::destroy);
        rigs.clear();
    }

    /**
     * Attach rig to carrier.
     * IMPORTANT: call this 1 tick AFTER spawn to avoid registry null edge cases.
     */
    public void attach(LivingEntity carrier, float scale) {
        if (carrier == null || carrier.isDead()) return;

        detach(carrier);

        BoarRig rig = new BoarRig(plugin, carrier, scale, animSet);
        rigs.put(carrier.getUniqueId(), rig);

        carrier.getPersistentDataContainer().set(KEY_RIG, PersistentDataType.BYTE, (byte) 1);
        carrier.setInvisible(true);
    }

    public void detach(LivingEntity carrier) {
        if (carrier == null) return;

        BoarRig rig = rigs.remove(carrier.getUniqueId());
        if (rig != null) rig.destroy();

        carrier.getPersistentDataContainer().remove(KEY_RIG);
        carrier.setInvisible(false);
    }

    @EventHandler
    public void onDeath(EntityDeathEvent e) {
        if (!(e.getEntity() instanceof LivingEntity le)) return;
        Byte b = le.getPersistentDataContainer().get(KEY_RIG, PersistentDataType.BYTE);
        if (b == null || b != (byte) 1) return;
        detach(le);
    }

    @EventHandler
    public void onChunkUnload(ChunkUnloadEvent e) {
        for (var ent : e.getChunk().getEntities()) {
            if (ent instanceof ItemDisplay id) {
                String carrierStr = id.getPersistentDataContainer().get(KEY_RIG_CARRIER, PersistentDataType.STRING);
                if (carrierStr != null) id.remove();
            }
        }
    }

    // -----------------------------------------------------------------------
    // Rig intern
    // -----------------------------------------------------------------------

    private enum Bone {
        BODY, HEAD, LEG_FL, LEG_FR, LEG_BL, LEG_BR, TAIL
    }

    private final class BoarRig {
        private final JavaPlugin plugin;
        private final UUID carrierId;
        private final float scale;
        private final AnimSet anims;

        private final EnumMap<Bone, ItemDisplay> displays = new EnumMap<>(Bone.class);

        // time for idle/walk clips
        private float idleTime = 0f;
        private float walkTime = 0f;

        // yaw smoothing
        private float bodyYawSmoothed = Float.NaN;

        // head look smoothing (delta vs body)
        private float headYawDeltaSmoothed = 0f;

        BoarRig(JavaPlugin plugin, LivingEntity carrier, float scale, AnimSet anims) {
            this.plugin = plugin;
            this.carrierId = carrier.getUniqueId();
            this.scale = scale;
            this.anims = (anims == null) ? new AnimSet() : anims;

            // init smoothing
            this.bodyYawSmoothed = carrier.getBodyYaw();

            spawnDisplays(carrier.getWorld(), carrier.getLocation());
        }

        LivingEntity getCarrier() {
            var e = plugin.getServer().getEntity(carrierId);
            return (e instanceof LivingEntity le) ? le : null;
        }

        boolean hasNearbyPlayers(double radius) {
            LivingEntity c = getCarrier();
            if (c == null) return false;
            Location l = c.getLocation();
            double r2 = radius * radius;
            for (var p : c.getWorld().getPlayers()) {
                if (!p.isValid() || p.isDead()) continue;
                if (p.getLocation().distanceSquared(l) <= r2) return true;
            }
            return false;
        }

        void spawnDisplays(World w, Location base) {
            displays.put(Bone.BODY, spawnPart(w, base, CMD_BODY));
            displays.put(Bone.HEAD, spawnPart(w, base, CMD_HEAD));
            displays.put(Bone.LEG_FL, spawnPart(w, base, CMD_LEG_FL));
            displays.put(Bone.LEG_FR, spawnPart(w, base, CMD_LEG_FR));
            displays.put(Bone.LEG_BL, spawnPart(w, base, CMD_LEG_BL));
            displays.put(Bone.LEG_BR, spawnPart(w, base, CMD_LEG_BR));
            displays.put(Bone.TAIL, spawnPart(w, base, CMD_TAIL));
        }

        ItemDisplay spawnPart(World w, Location base, int cmd) {
            ItemStack item = new ItemStack(Material.CARROT_ON_A_STICK);
            ItemMeta meta = item.getItemMeta();
            if (meta != null) {
                meta.setCustomModelData(cmd);
                item.setItemMeta(meta);
            }

            return w.spawn(base, ItemDisplay.class, d -> {
                d.setItemStack(item);

                d.setViewRange(VIEW_RANGE);

                // Hard lock: no smoothing (prevents drift/lag)
                d.setTeleportDuration(0);
                d.setInterpolationDelay(0);
                d.setInterpolationDuration(0);

                d.setShadowRadius(0.0f);
                d.setShadowStrength(0.0f);

                d.getPersistentDataContainer().set(KEY_RIG_CARRIER, PersistentDataType.STRING, carrierId.toString());
            });
        }

        void destroy() {
            for (var d : displays.values()) {
                if (d != null && d.isValid()) d.remove();
            }
            displays.clear();
        }

        void followCarrierNoAnim() {
            LivingEntity c = getCarrier();
            if (c == null) return;

            float dt = 1f / 20f;
            idleTime += dt;

            smoothBodyYaw(c);

            Location base = carrierBaseLocation(c);
            Quaternionf rootYaw = rootYawQuat();
            Quaternionf headLook = headLookDeltaQuatSmoothed(c);

            // only idle body bob + idle tail
            float walk01 = 0f;

            float bodyBobY = anims.sampleBlendedPosY("group1", idleTime, walkTime, walk01);
            float[] tailRot = anims.sampleBlendedRotRad("group2", idleTime, walkTime, walk01);

            applyPose(base, rootYaw, headLook, bodyBobY, tailRot,
                    0f, 0f, 0f, 0f
            );
        }

        void tick() {
            LivingEntity c = getCarrier();
            if (c == null) return;

            // Speed -> walk factor
            Vector v = c.getVelocity();
            double speed = Math.sqrt(v.getX() * v.getX() + v.getZ() * v.getZ());
            float walk01 = (float) Math.min(1.0, speed * 7.0);

            float dt = 1f / 20f;
            idleTime += dt * 1.0f;
            walkTime += dt * (0.6f + 1.4f * walk01);

            smoothBodyYaw(c);

            Location base = carrierBaseLocation(c);

            Quaternionf rootYaw = rootYawQuat();
            Quaternionf headLook = headLookDeltaQuatSmoothed(c);

            // --- sample animations (idle/walk blend) ---
            // body bob from group1 position Y
            float bodyBobY = anims.sampleBlendedPosY("group1", idleTime, walkTime, walk01);

            // tail rotation from group2
            float[] tailRot = anims.sampleBlendedRotRad("group2", idleTime, walkTime, walk01);

            // legs from group4..7 (X rotation)
            float legFL = anims.sampleBlendedRotXRad("group4", idleTime, walkTime, walk01);
            float legFR = anims.sampleBlendedRotXRad("group5", idleTime, walkTime, walk01);
            float legBR = anims.sampleBlendedRotXRad("group6", idleTime, walkTime, walk01);
            float legBL = anims.sampleBlendedRotXRad("group7", idleTime, walkTime, walk01);

            applyPose(base, rootYaw, headLook, bodyBobY, tailRot,
                    legFL, legFR, legBL, legBR
            );
        }

        private void smoothBodyYaw(LivingEntity c) {
            float bodyYaw = c.getBodyYaw();
            if (Float.isNaN(bodyYawSmoothed)) {
                bodyYawSmoothed = bodyYaw;
                return;
            }
            float delta = wrapDegrees(bodyYaw - bodyYawSmoothed);
            bodyYawSmoothed += delta * BODY_YAW_SMOOTH;
        }

        private Quaternionf rootYawQuat() {
            float yawRad = (float) Math.toRadians(-bodyYawSmoothed);
            return new Quaternionf().rotationY(yawRad);
        }

        /**
         * Head look delta relative to body yaw.
         * Uses Mob#getHeadRotation if available (stable), otherwise Location yaw.
         * Smoothed + clamped to prevent flips.
         */
        private Quaternionf headLookDeltaQuatSmoothed(LivingEntity c) {
            float bodyYaw = bodyYawSmoothed;

            float headYaw;
            if (c instanceof Mob m) {
                headYaw = m.getYaw();
            } else {
                headYaw = c.getLocation().getYaw();
            }

            float deltaYaw = wrapDegrees(headYaw - bodyYaw);
            deltaYaw = clamp(deltaYaw, -HEAD_YAW_CLAMP_DEG, HEAD_YAW_CLAMP_DEG);

            headYawDeltaSmoothed = lerp(headYawDeltaSmoothed, deltaYaw, HEAD_YAW_SMOOTH);

            float yawRad = (float) Math.toRadians(-headYawDeltaSmoothed);
            return new Quaternionf().rotationY(yawRad); // no pitch for now
        }

        /**
         * IMPORTANT: X/Z offsets must rotate with BODY yaw (otherwise it only fits in one direction).
         */
        private Location carrierBaseLocation(LivingEntity c) {
            Location l = c.getLocation();

            // rotate offsets with smoothed body yaw
            double yawRad = Math.toRadians(-bodyYawSmoothed);
            double cos = Math.cos(yawRad);
            double sin = Math.sin(yawRad);

            double right = MODEL_OFFSET_RIGHT;
            double forward = MODEL_OFFSET_FORWARD;

            double offX = (right * cos) - (forward * sin);
            double offZ = (right * sin) + (forward * cos);

            return l.clone().add(offX, MODEL_OFFSET_Y, offZ);
        }

        private void teleportAll(Location base) {
            // Do NOT rotate via entity yaw. We rotate purely via transformation.
            Location t = base.clone();
            t.setYaw(0f);
            t.setPitch(0f);

            for (var d : displays.values()) {
                if (d == null || !d.isValid()) continue;
                d.teleport(t);
            }
        }

        /**
         * Pose:
         * - BODY gets translation (bob) + rootYaw
         * - HEAD gets ZERO translation (prevents "moving head"), rotation = rootYaw * headLook
         * - LEGS rotate around X (you confirmed rotX works)
         * - TAIL uses XYZ rotation from clip (rootYaw * RotY * RotX * RotZ)
         */
        private void applyPose(
                Location base,
                Quaternionf rootYaw,
                Quaternionf headLook,
                float bodyBobY,
                float[] tailRotRadXYZ,
                float legFLx,
                float legFRx,
                float legBLx,
                float legBRx
        ) {
            teleportAll(base);

            Vector3f sc = new Vector3f(scale, scale, scale);
            Vector3f bodyTr = new Vector3f(0f, bodyBobY, 0f);

            // BODY
            setTransform(displays.get(Bone.BODY),
                    bodyTr,
                    new Quaternionf(rootYaw),
                    sc);

            // HEAD (NO translation!)
            setTransform(displays.get(Bone.HEAD),
                    ZERO,
                    new Quaternionf(rootYaw).mul(headLook),
                    sc);

            // TAIL
            Quaternionf tailRot = new Quaternionf(rootYaw);
            if (tailRotRadXYZ != null && tailRotRadXYZ.length == 3) {
                tailRot.mul(rotY(tailRotRadXYZ[1]));
                tailRot.mul(rotX(tailRotRadXYZ[0]));
                tailRot.mul(rotZ(tailRotRadXYZ[2]));
            }
            setTransform(displays.get(Bone.TAIL),
                    ZERO,
                    tailRot,
                    sc);

            // LEGS
            setTransform(displays.get(Bone.LEG_FL),
                    ZERO,
                    new Quaternionf(rootYaw).mul(rotX(legFLx)),
                    sc);

            setTransform(displays.get(Bone.LEG_FR),
                    ZERO,
                    new Quaternionf(rootYaw).mul(rotX(legFRx)),
                    sc);

            setTransform(displays.get(Bone.LEG_BL),
                    ZERO,
                    new Quaternionf(rootYaw).mul(rotX(legBLx)),
                    sc);

            setTransform(displays.get(Bone.LEG_BR),
                    ZERO,
                    new Quaternionf(rootYaw).mul(rotX(legBRx)),
                    sc);
        }

        private void setTransform(ItemDisplay d, Vector3f translation, Quaternionf rotation, Vector3f scale) {
            if (d == null || !d.isValid()) return;

            Transformation tr = new Transformation(
                    translation,
                    rotation,
                    scale,
                    new Quaternionf()
            );
            d.setTransformation(tr);
        }

        private Quaternionf rotX(float radians) { return new Quaternionf().rotationX(radians); }
        private Quaternionf rotY(float radians) { return new Quaternionf().rotationY(radians); }
        private Quaternionf rotZ(float radians) { return new Quaternionf().rotationZ(radians); }

        private float wrapDegrees(float deg) {
            deg = deg % 360.0f;
            if (deg >= 180.0f) deg -= 360.0f;
            if (deg < -180.0f) deg += 360.0f;
            return deg;
        }

        private float clamp(float v, float min, float max) {
            return Math.max(min, Math.min(max, v));
        }

        private float lerp(float a, float b, float t) {
            return a + (b - a) * t;
        }
    }

    // -----------------------------------------------------------------------
    // Minimal JSON animation loader + sampler (idle/walk)
    // -----------------------------------------------------------------------

    private static final class AnimSet {
        private final Clip idle = new Clip(1f);
        private final Clip walk = new Clip(1f);

        static AnimSet load(JavaPlugin plugin, String filename) {
            AnimSet set = new AnimSet();

            try {
                File f = new File(plugin.getDataFolder(), filename);
                if (!f.exists()) {
                    plugin.getLogger().warning("[BoarRig] Missing " + f.getAbsolutePath()
                            + " (place your exported model.animation.json there as boar_animations.json)");
                    return set;
                }

                try (FileReader fr = new FileReader(f, StandardCharsets.UTF_8)) {
                    JsonObject root = JsonParser.parseReader(fr).getAsJsonObject();
                    JsonObject animations = root.getAsJsonObject("animations");
                    if (animations == null) return set;

                    JsonObject idleObj = animations.getAsJsonObject("animation.model.idle");
                    if (idleObj != null) set.idle.readFrom(idleObj);

                    JsonObject walkObj = animations.getAsJsonObject("animation.model.walk");
                    if (walkObj != null) set.walk.readFrom(walkObj);
                }

                plugin.getLogger().info("[BoarRig] Loaded boar animations: idle len=" + set.idle.length + "s, walk len=" + set.walk.length + "s");
            } catch (Exception e) {
                plugin.getLogger().severe("[BoarRig] Failed to load boar animations: " + e.getMessage());
                e.printStackTrace();
            }

            return set;
        }

        float sampleBlendedPosY(String bone, float idleTime, float walkTime, float walk01) {
            float iy = idle.samplePosY(bone, idleTime);
            float wy = walk.samplePosY(bone, walkTime);
            return lerp(iy, wy, clamp01(walk01));
        }

        float sampleBlendedRotXRad(String bone, float idleTime, float walkTime, float walk01) {
            float ix = idle.sampleRotXRad(bone, idleTime);
            float wx = walk.sampleRotXRad(bone, walkTime);
            return lerp(ix, wx, clamp01(walk01));
        }

        float[] sampleBlendedRotRad(String bone, float idleTime, float walkTime, float walk01) {
            float[] i = idle.sampleRotRadXYZ(bone, idleTime);
            float[] w = walk.sampleRotRadXYZ(bone, walkTime);

            float t = clamp01(walk01);

            return new float[]{
                    lerp(i[0], w[0], t),
                    lerp(i[1], w[1], t),
                    lerp(i[2], w[2], t)
            };
        }

        private static float clamp01(float v) {
            if (v < 0f) return 0f;
            if (v > 1f) return 1f;
            return v;
        }

        private static float lerp(float a, float b, float t) {
            return a + (b - a) * t;
        }
    }

    private static final class Clip {
        float length;
        final Map<String, Track3> rotDeg = new ConcurrentHashMap<>();
        final Map<String, Track3> pos = new ConcurrentHashMap<>();

        Clip(float length) {
            this.length = (length <= 0f) ? 1f : length;
        }

        void readFrom(JsonObject clipObj) {
            if (clipObj.has("animation_length")) {
                this.length = clipObj.get("animation_length").getAsFloat();
                if (this.length <= 0f) this.length = 1f;
            }

            JsonObject bones = clipObj.getAsJsonObject("bones");
            if (bones == null) return;

            for (Map.Entry<String, JsonElement> be : bones.entrySet()) {
                String bone = be.getKey();
                JsonObject boneObj = be.getValue().getAsJsonObject();

                if (boneObj.has("rotation")) {
                    rotDeg.put(bone, Track3.from(boneObj.getAsJsonObject("rotation")));
                }
                if (boneObj.has("position")) {
                    pos.put(bone, Track3.from(boneObj.getAsJsonObject("position")));
                }
            }
        }

        float samplePosY(String bone, float timeSec) {
            Track3 t = pos.get(bone);
            if (t == null) return 0f;
            float[] v = t.sample(timeSec, length);
            return v[1];
        }

        float sampleRotXRad(String bone, float timeSec) {
            Track3 t = rotDeg.get(bone);
            if (t == null) return 0f;
            float[] v = t.sample(timeSec, length);
            return (float) Math.toRadians(v[0]);
        }

        float[] sampleRotRadXYZ(String bone, float timeSec) {
            Track3 t = rotDeg.get(bone);
            if (t == null) return new float[]{0f, 0f, 0f};
            float[] v = t.sample(timeSec, length);
            return new float[]{
                    (float) Math.toRadians(v[0]),
                    (float) Math.toRadians(v[1]),
                    (float) Math.toRadians(v[2])
            };
        }
    }

    private static final class Track3 {
        final NavigableMap<Float, float[]> keys = new TreeMap<>();

        static Track3 from(JsonObject obj) {
            Track3 t = new Track3();
            for (Map.Entry<String, JsonElement> e : obj.entrySet()) {
                float time = Float.parseFloat(e.getKey()); // e.g. "0.25"
                JsonArray arr = e.getValue().getAsJsonArray();
                float[] v = new float[]{
                        arr.get(0).getAsFloat(),
                        arr.get(1).getAsFloat(),
                        arr.get(2).getAsFloat()
                };
                t.keys.put(time, v);
            }
            return t;
        }

        float[] sample(float timeSec, float length) {
            if (keys.isEmpty()) return new float[]{0f, 0f, 0f};
            if (length <= 0f) length = 1f;

            float t = timeSec % length;
            if (t < 0) t += length;

            Map.Entry<Float, float[]> a = keys.floorEntry(t);
            Map.Entry<Float, float[]> b = keys.ceilingEntry(t);

            if (a == null) a = keys.firstEntry();
            if (b == null) b = a;

            if (a.getKey().equals(b.getKey())) return a.getValue();

            float alpha = (t - a.getKey()) / (b.getKey() - a.getKey());

            float[] av = a.getValue();
            float[] bv = b.getValue();

            return new float[]{
                    lerp(av[0], bv[0], alpha),
                    lerp(av[1], bv[1], alpha),
                    lerp(av[2], bv[2], alpha)
            };
        }

        private float lerp(float x, float y, float t) {
            return x + (y - x) * t;
        }
    }
}
