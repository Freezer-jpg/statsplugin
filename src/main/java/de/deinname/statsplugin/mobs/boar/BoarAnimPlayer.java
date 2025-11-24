package de.deinname.statsplugin.mobs.boar;

import java.util.Map;

public final class BoarAnimPlayer {

    private final BoarAnimationSet set;

    private float timeIdle = 0f;
    private float timeWalk = 0f;

    public BoarAnimPlayer(BoarAnimationSet set) {
        this.set = set;
    }

    public void tick(float dt, float walk01) {
        // Idle läuft immer langsam, Walk läuft je nach speed
        timeIdle += dt * 1.0f;
        timeWalk += dt * (0.6f + 1.4f * walk01);
    }

    /** sample blended rotation (radians) for a bone from idle+walk */
    public float[] sampleRotationRad(String boneName, float walk01) {
        // clamp
        if (walk01 < 0f) walk01 = 0f;
        if (walk01 > 1f) walk01 = 1f;

        float[] idle = sampleClipRotationDeg("animation.model.idle", boneName, timeIdle);
        float[] walk = sampleClipRotationDeg("animation.model.walk", boneName, timeWalk);

        // if missing, treat as 0
        if (idle == null) idle = new float[]{0,0,0};
        if (walk == null) walk = new float[]{0,0,0};

        // blend
        float[] blendedDeg = new float[] {
                lerp(idle[0], walk[0], walk01),
                lerp(idle[1], walk[1], walk01),
                lerp(idle[2], walk[2], walk01)
        };

        // deg -> rad
        return new float[] {
                (float) Math.toRadians(blendedDeg[0]),
                (float) Math.toRadians(blendedDeg[1]),
                (float) Math.toRadians(blendedDeg[2])
        };
    }

    /** sample blended position (blocks) for a bone from idle+walk */
    public float[] samplePosition(String boneName, float walk01) {
        if (walk01 < 0f) walk01 = 0f;
        if (walk01 > 1f) walk01 = 1f;

        float[] idle = sampleClipPosition("animation.model.idle", boneName, timeIdle);
        float[] walk = sampleClipPosition("animation.model.walk", boneName, timeWalk);

        if (idle == null) idle = new float[]{0,0,0};
        if (walk == null) walk = new float[]{0,0,0};

        return new float[] {
                lerp(idle[0], walk[0], walk01),
                lerp(idle[1], walk[1], walk01),
                lerp(idle[2], walk[2], walk01)
        };
    }

    private float[] sampleClipRotationDeg(String clipName, String boneName, float timeSec) {
        BoarAnimationSet.Clip clip = set.get(clipName);
        if (clip == null) return null;
        BoarAnimationSet.BoneTracks bt = clip.bones.get(boneName);
        if (bt == null || bt.rotationDeg == null) return null;
        return sampleTrack(clip.length, bt.rotationDeg.keys, timeSec);
    }

    private float[] sampleClipPosition(String clipName, String boneName, float timeSec) {
        BoarAnimationSet.Clip clip = set.get(clipName);
        if (clip == null) return null;
        BoarAnimationSet.BoneTracks bt = clip.bones.get(boneName);
        if (bt == null || bt.position == null) return null;
        return sampleTrack(clip.length, bt.position.keys, timeSec);
    }

    private static float[] sampleTrack(float length, Map<Float, float[]> keys, float timeSec) {
        if (keys.isEmpty()) return null;

        float t = timeSec;
        if (length <= 0f) length = 1f;
        t = t % length;
        if (t < 0) t += length;

        // find surrounding keys
        Float floorK = null;
        Float ceilK = null;
        for (Float k : keys.keySet()) {
            if (k <= t) floorK = k;
            if (k >= t) { ceilK = k; break; }
        }

        if (floorK == null) floorK = keys.keySet().iterator().next();
        if (ceilK == null) ceilK = floorK;

        float[] a = keys.get(floorK);
        float[] b = keys.get(ceilK);

        if (a == null) return null;
        if (b == null) b = a;

        if (ceilK.equals(floorK)) return a;

        float alpha = (t - floorK) / (ceilK - floorK);
        return new float[] {
                lerp(a[0], b[0], alpha),
                lerp(a[1], b[1], alpha),
                lerp(a[2], b[2], alpha)
        };
    }

    private static float lerp(float a, float b, float t) {
        return a + (b - a) * t;
    }
}
