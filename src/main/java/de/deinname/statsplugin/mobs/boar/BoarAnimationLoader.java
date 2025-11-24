package de.deinname.statsplugin.mobs.boar;

import com.google.gson.*;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.Map;

public final class BoarAnimationLoader {

    private BoarAnimationLoader() {}

    public static BoarAnimationSet loadFromDataFolder(JavaPlugin plugin, String filename) {
        File f = new File(plugin.getDataFolder(), filename);

        if (!f.exists()) {
            plugin.getLogger().warning("[BoarAnim] Missing " + f.getAbsolutePath() + " (place your exported model.animation.json there)");
            return new BoarAnimationSet();
        }

        try (Reader r = new InputStreamReader(new FileInputStream(f), StandardCharsets.UTF_8)) {
            JsonObject root = JsonParser.parseReader(r).getAsJsonObject();
            return parse(root);
        } catch (Exception e) {
            plugin.getLogger().severe("[BoarAnim] Failed to load " + f.getName() + ": " + e.getMessage());
            e.printStackTrace();
            return new BoarAnimationSet();
        }
    }

    private static BoarAnimationSet parse(JsonObject root) {
        BoarAnimationSet set = new BoarAnimationSet();

        JsonObject animations = root.getAsJsonObject("animations");
        if (animations == null) return set;

        for (Map.Entry<String, JsonElement> animEntry : animations.entrySet()) {
            String clipName = animEntry.getKey();
            JsonObject clipObj = animEntry.getValue().getAsJsonObject();

            BoarAnimationSet.Clip clip = new BoarAnimationSet.Clip();
            clip.loop = clipObj.has("loop") && clipObj.get("loop").getAsBoolean();
            clip.length = clipObj.has("animation_length") ? clipObj.get("animation_length").getAsFloat() : 1f;

            JsonObject bones = clipObj.getAsJsonObject("bones");
            if (bones != null) {
                for (Map.Entry<String, JsonElement> boneEntry : bones.entrySet()) {
                    String boneName = boneEntry.getKey();
                    JsonObject boneObj = boneEntry.getValue().getAsJsonObject();

                    BoarAnimationSet.BoneTracks bt = new BoarAnimationSet.BoneTracks();

                    if (boneObj.has("rotation")) {
                        bt.rotationDeg = parseTrack3(boneObj.getAsJsonObject("rotation"));
                    }
                    if (boneObj.has("position")) {
                        bt.position = parseTrack3(boneObj.getAsJsonObject("position"));
                    }
                    if (boneObj.has("scale")) {
                        bt.scale = parseTrack3(boneObj.getAsJsonObject("scale"));
                    }

                    clip.bones.put(boneName, bt);
                }
            }

            set.clips.put(clipName, clip);
        }

        return set;
    }

    private static BoarAnimationSet.Track3 parseTrack3(JsonObject trackObj) {
        BoarAnimationSet.Track3 t = new BoarAnimationSet.Track3();

        for (Map.Entry<String, JsonElement> e : trackObj.entrySet()) {
            float time = Float.parseFloat(e.getKey()); // "0.25" -> 0.25
            JsonArray arr = e.getValue().getAsJsonArray();
            float[] v = new float[] {
                    arr.get(0).getAsFloat(),
                    arr.get(1).getAsFloat(),
                    arr.get(2).getAsFloat()
            };
            t.keys.put(time, v);
        }
        return t;
    }
}
