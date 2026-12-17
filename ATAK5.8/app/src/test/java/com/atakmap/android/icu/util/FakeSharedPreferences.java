package com.atakmap.android.icu.util;

import android.content.SharedPreferences;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/** In-memory {@link SharedPreferences} for JVM tests. Values keep whatever type was put. */
public class FakeSharedPreferences implements SharedPreferences {

    final Map<String, Object> values = new HashMap<>();

    public FakeSharedPreferences put(String key, Object value) {
        values.put(key, value);
        return this;
    }

    @Override public Map<String, ?> getAll() { return new HashMap<>(values); }
    @Override public String getString(String k, String d) { Object v = values.get(k); return v == null ? d : (String) v; }
    @SuppressWarnings("unchecked")
    @Override public Set<String> getStringSet(String k, Set<String> d) { Object v = values.get(k); return v == null ? d : (Set<String>) v; }
    @Override public int getInt(String k, int d) { Object v = values.get(k); return v == null ? d : (Integer) v; }
    @Override public long getLong(String k, long d) { Object v = values.get(k); return v == null ? d : (Long) v; }
    @Override public float getFloat(String k, float d) { Object v = values.get(k); return v == null ? d : (Float) v; }
    @Override public boolean getBoolean(String k, boolean d) { Object v = values.get(k); return v == null ? d : (Boolean) v; }
    @Override public boolean contains(String k) { return values.containsKey(k); }
    @Override public Editor edit() { return new FakeEditor(); }
    @Override public void registerOnSharedPreferenceChangeListener(OnSharedPreferenceChangeListener l) {}
    @Override public void unregisterOnSharedPreferenceChangeListener(OnSharedPreferenceChangeListener l) {}

    private final class FakeEditor implements Editor {
        private final Map<String, Object> pending = new HashMap<>();
        private final Set<String> removed = new HashSet<>();
        private boolean clear;

        @Override public Editor putString(String k, String v) { pending.put(k, v); return this; }
        @Override public Editor putStringSet(String k, Set<String> v) { pending.put(k, v); return this; }
        @Override public Editor putInt(String k, int v) { pending.put(k, v); return this; }
        @Override public Editor putLong(String k, long v) { pending.put(k, v); return this; }
        @Override public Editor putFloat(String k, float v) { pending.put(k, v); return this; }
        @Override public Editor putBoolean(String k, boolean v) { pending.put(k, v); return this; }
        @Override public Editor remove(String k) { removed.add(k); return this; }
        @Override public Editor clear() { clear = true; return this; }
        @Override public boolean commit() {
            if (clear) values.clear();
            for (String k : removed) values.remove(k);
            values.putAll(pending);
            return true;
        }
        @Override public void apply() { commit(); }
    }
}
