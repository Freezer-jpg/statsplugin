package de.deinname.statsplugin.items;

import java.util.LinkedHashMap;
import java.util.Map;

public final class ItemStatRangeUtil {
    private ItemStatRangeUtil(){}

    // Format: "damage=3-6;health=10-20;critdamage=20-50"
    public static Map<String, double[]> parse(String s) {
        Map<String, double[]> out = new LinkedHashMap<>();
        if (s == null || s.isBlank()) return out;

        String[] parts = s.split(";");
        for (String part : parts) {
            part = part.trim();
            if (part.isEmpty()) continue;

            String[] kv = part.split("=", 2);
            if (kv.length != 2) continue;

            String key = kv[0].trim().toLowerCase().replace("_", "");
            String[] mm = kv[1].trim().split("-", 2);
            if (mm.length != 2) continue;

            try {
                double min = Double.parseDouble(mm[0].trim());
                double max = Double.parseDouble(mm[1].trim());
                if (max < min) { double t = min; min = max; max = t; }
                out.put(key, new double[]{min, max});
            } catch (NumberFormatException ignored) {}
        }

        return out;
    }

    public static String putOrReplace(String current, String key, double min, double max) {
        Map<String, double[]> m = parse(current);
        m.put(key.toLowerCase(), new double[]{Math.min(min, max), Math.max(min, max)});
        return toString(m);
    }

    public static String remove(String current, String key) {
        Map<String, double[]> m = parse(current);
        m.remove(key.toLowerCase());
        return toString(m);
    }

    public static String toString(Map<String, double[]> m) {
        StringBuilder sb = new StringBuilder();
        for (var e : m.entrySet()) {
            if (sb.length() > 0) sb.append(";");
            sb.append(e.getKey()).append("=")
                    .append(stripZeros(e.getValue()[0]))
                    .append("-")
                    .append(stripZeros(e.getValue()[1]));
        }
        return sb.toString();
    }

    private static String stripZeros(double v) {
        if (Math.abs(v - Math.rint(v)) < 1e-9) return String.valueOf((int)Math.rint(v));
        return String.valueOf(v);
    }
}
