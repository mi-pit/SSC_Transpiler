package cz.mipit.sscc.ssc.compiler.data.tmpl;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.stream.Stream;

public class ReplacementsFrame implements Iterable<Map.Entry<String, String>> {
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

    @Override
    public Iterator<Map.Entry<String, String>> iterator() {
        return replacements.entrySet().iterator();
    }

    public Stream<Map.Entry<String, String>> stream() {
        return replacements.entrySet().stream();
    }
}
