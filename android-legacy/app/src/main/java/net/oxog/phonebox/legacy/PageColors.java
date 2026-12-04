package net.oxog.phonebox.legacy;

import android.graphics.Color;
import org.json.JSONObject;
import java.util.HashMap;
import java.util.Iterator;

/** Page colors are optional; invalid and absent values keep the current theme. */
final class PageColors {
    private final HashMap<String, Integer> values = new HashMap<String, Integer>();
    PageColors(JSONObject object) {
        if (object == null) return;
        Iterator<String> keys = object.keys();
        while (keys.hasNext()) {
            String key = keys.next(), value = object.optString(key, "");
            if (value.matches("#[0-9a-fA-F]{6}")) try { values.put(key, Color.parseColor(value)); } catch (IllegalArgumentException ignored) { }
        }
    }
    boolean has(String name) { return values.containsKey(name); }
    int get(String name, int fallback) { Integer value = values.get(name); return value == null ? fallback : value; }
}
