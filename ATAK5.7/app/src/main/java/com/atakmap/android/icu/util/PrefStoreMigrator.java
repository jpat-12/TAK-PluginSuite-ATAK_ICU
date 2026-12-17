package com.atakmap.android.icu.util;

import android.content.SharedPreferences;

import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/**
 * Moves settings from the pre-3.3.0 store ({@link PrefKeys#LEGACY_FILE}) into the
 * current one ({@link PrefKeys#FILE}).
 *
 * <p>Runs on every access, not once: besides upgrading an old install, ATAK's
 * importer still writes a {@code .pref} file's {@code icu_video_prefs} block into the
 * legacy store, and those values must reach the plugin too. A value found in the
 * legacy store is therefore always the newer one and overwrites the current store.
 * The legacy store is emptied afterwards, so the normal case costs one read of an
 * empty map.</p>
 */
final class PrefStoreMigrator {

    private PrefStoreMigrator() {}

    /** Move every legacy entry into {@code current}, keeping its stored type. */
    static void absorb(SharedPreferences legacy, SharedPreferences current) {
        Map<String, ?> old = legacy.getAll();
        if (old == null || old.isEmpty()) return;

        SharedPreferences.Editor e = current.edit();
        for (Map.Entry<String, ?> entry : old.entrySet()) {
            put(e, entry.getKey(), entry.getValue());
        }
        // commit(), not apply(): the caller reads the current store straight after.
        e.commit();
        legacy.edit().clear().commit();
    }

    @SuppressWarnings("unchecked")
    private static void put(SharedPreferences.Editor e, String key, Object v) {
        if (v instanceof String)       e.putString(key, (String) v);
        else if (v instanceof Integer) e.putInt(key, (Integer) v);
        else if (v instanceof Boolean) e.putBoolean(key, (Boolean) v);
        else if (v instanceof Long)    e.putLong(key, (Long) v);
        else if (v instanceof Float)   e.putFloat(key, (Float) v);
        else if (v instanceof Set)     e.putStringSet(key, new HashSet<>((Set<String>) v));
    }
}
