package cz.mipit.sscc.ssc.compiler.data.tmpl;

import java.util.HashMap;
import java.util.Map;

public class ReplacementsFrame {
    private final Map<String, String> replacements = new HashMap<>();

    public boolean containsKey(String key) {
        return replacements.containsKey(key);
    }

    public String get(String key) {
        return replacements.get(key);
    }

    public void put(String key, String value) {
        replacements.put(key, value);
    }

    public void putAll(Map<String, String> map) {
        replacements.putAll(map);
    }


    @Override
    public String toString() {
        return "ReplacementsFrame{" + replacements + '}';
    }
}
