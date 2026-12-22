package com.atakmap.android.icu.armed;

import android.content.Context;
import android.content.SharedPreferences;

import com.atakmap.android.icu.capture.EncoderConfig;
import com.atakmap.android.icu.serve.MediaServerConfig;
import com.atakmap.android.icu.util.Prefs;

/** What the armed service remembers, in the plugin's own app storage (not ATAK's). */
final class ArmedStore {

    private static final String FILE = "icu_armed";
    private static final String APPROVED = "approved";
    private static final String CALLER = "caller";
    private static final String CONFIGURED = "configured";
    private static final String MIC_DECLINED = "mic_declined";

    private final Context ctx;
    private final SharedPreferences sp;

    ArmedStore(Context ctx) {
        this.ctx = ctx.getApplicationContext();
        this.sp = this.ctx.getSharedPreferences(FILE, Context.MODE_PRIVATE);
    }

    /** The user pressed Arm on the arm screen for the current ATAK. */
    boolean approved() { return sp.getBoolean(APPROVED, false); }
    void setApproved(boolean v) { sp.edit().putBoolean(APPROVED, v).commit(); }

    String caller() { return sp.getString(CALLER, ""); }
    /** Remember a new ATAK identity. Approval never carries over to it. */
    void setCaller(String identity) {
        sp.edit().putString(CALLER, identity).putBoolean(APPROVED, false).commit();
    }

    boolean configured() { return sp.getBoolean(CONFIGURED, false); }

    boolean micDeclined() { return sp.getBoolean(MIC_DECLINED, false); }
    void setMicDeclined(boolean v) { sp.edit().putBoolean(MIC_DECLINED, v).commit(); }

    void saveConfig(MediaServerConfig srv, EncoderConfig enc) {
        Prefs.save(ctx, srv, enc);          // encrypts the secrets with this app's own key
        sp.edit().putBoolean(CONFIGURED, true).commit();
    }

    void loadConfig(MediaServerConfig srv, EncoderConfig enc) { Prefs.load(ctx, srv, enc); }
}
