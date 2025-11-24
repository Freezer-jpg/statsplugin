package de.deinname.statsplugin.mobs.boar;

import java.util.HashMap;
import java.util.Map;
import java.util.NavigableMap;
import java.util.TreeMap;

public final class BoarAnimationSet {

    public static final class Track3 {
        // time (0..length) -> vec3
        public final NavigableMap<Float, float[]> keys = new TreeMap<>();
    }

    public static final class BoneTracks {
        public Track3 rotationDeg;  // [x,y,z] in degrees from JSON
        public Track3 position;     // [x,y,z] in blocks (as exported)
        public Track3 scale;        // [x,y,z]
    }

    public static final class Clip {
        public boolean loop;
        public float length; // seconds
        public final Map<String, BoneTracks> bones = new HashMap<>();
    }

    public final Map<String, Clip> clips = new HashMap<>();

    public Clip get(String name) {
        return clips.get(name);
    }
}
