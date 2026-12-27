package com.atakmap.android.icu.util;

import android.content.Context;
import android.content.SharedPreferences;

import com.atakmap.android.icu.capture.EncoderConfig;
import com.atakmap.android.icu.serve.MediaServerConfig;
import com.atakmap.android.maps.MapView;

import java.util.Locale;

import static com.atakmap.android.icu.util.PrefKeys.*;

/**
 * Persistence for ICU broadcast settings (destination, server, credentials, encoding).
 *
 * <p>IMPORTANT: pass the <b>host ATAK context</b> ({@code getMapView().getContext()}),
 * NOT the plugin context. A plugin context's SharedPreferences are not backed by
 * ATAK's persistent data directory, so they do not survive an ATAK restart — the
 * values only live in the in-memory cache for the current session. Using the host
 * context writes to ATAK's own {@code shared_prefs} dir, which persists — and is also
 * where ATAK's {@code .pref} importer writes, so a {@code .pref} file can provision
 * every key in {@link PrefKeys}.</p>
 *
 * <p>The capture/encode settings (resolution, fps, bitrate, camera, rotation,
 * keyframe interval, audio) are kept as <b>one profile per destination</b> — a
 * "{@code .LAN}"/"{@code .SERVER}"-suffixed copy of each key — because a LAN
 * broadcast and a media-server push typically want different tunings. A profile
 * key that has never been written falls back to the legacy unsuffixed key, so an
 * upgrade seeds both profiles with whatever was saved before the split. Everything
 * else (server identity, FOV, display/power) stays destination-independent.</p>
 *
 * <p>All reads are type-tolerant (see {@link PrefReader}) because imported values
 * carry whatever type the {@code .pref} file declared.</p>
 *
 * <p>Secrets ({@link #SECRET_KEYS}) are stored encrypted with a device-bound key (see
 * {@link SecretStore}). A plaintext value — as a {@code .pref} import writes it — is
 * accepted on load and re-saved encrypted.</p>
 */
public final class Prefs {

    static final String DEFAULT_NET_CAMERA_URL = "rtsp://172.20.1.1:554/stream1";

    /** Keys whose values are secrets, or may embed one (a camera URL with a login). */
    static final String[] SECRET_KEYS = {
            PASSWORD, SRT_PASSPHRASE, NET_CAMERA_URL, LAN_VIEWER_PASS
    };

    private Prefs() {}

    public static void load(Context ctx, MediaServerConfig srv, EncoderConfig enc) {
        load(reader(ctx), deviceCallsign(), srv, enc);
        encryptPlaintextSecrets(ctx);
    }

    /**
     * Fills {@code srv}/{@code enc} from stored values. Split from {@link #load(Context,
     * MediaServerConfig, EncoderConfig)} so what a {@code .pref} import provisions can be
     * checked on the JVM without a Context.
     *
     * @param callsign the operator's callsign, or null if unknown
     */
    static void load(PrefReader r, String callsign, MediaServerConfig srv, EncoderConfig enc) {
        // Default the alias + stream path to the operator's callsign so two operators on
        // default settings don't collide on the same server path (e.g. both "icu").
        String defAlias = (callsign != null) ? callsign : "VIDEO_1";
        String defPath  = (callsign != null) ? pathSafe(callsign) : "icu";

        srv.destination = r.getEnum(DESTINATION, MediaServerConfig.Destination.class,
                MediaServerConfig.Destination.SERVER);
        // An empty alias or path means "not set" — what an admin form (ATLAS) sends for
        // a field left blank. Taken literally it would broadcast with no name and a
        // server URL ending in "/", so it falls back to the callsign default instead.
        srv.alias      = nz(r.getString(ALIAS, defAlias), defAlias);
        srv.host       = r.getString(SERVER_HOST, "").trim();
        srv.streamPath = nz(r.getString(STREAM_PATH, defPath), defPath);
        // Migrate the old shared defaults to the callsign so existing testers stop
        // colliding; custom values are left untouched.
        if (callsign != null) {
            if ("VIDEO_1".equals(srv.alias)) srv.alias = defAlias;
            if ("icu".equals(srv.streamPath)) srv.streamPath = defPath;
        }
        srv.username   = r.getString(USERNAME, "");
        srv.password   = SecretStore.decrypt(r.getString(PASSWORD, ""));
        srv.pushProtocol = r.getEnum(PUSH_PROTOCOL, MediaServerConfig.PushProtocol.class,
                MediaServerConfig.PushProtocol.RTSP);
        // A provisioned protocol without a port gets that protocol's default port.
        srv.serverPort = r.getInt(SERVER_PORT, srv.pushProtocol.defaultPort);
        srv.srtPassphrase = SecretStore.decrypt(r.getString(SRT_PASSPHRASE, ""));
        srv.feedUuid   = r.getString(FEED_UUID, "");

        enc.showStatusWidget = r.getBoolean(SHOW_STATUS_WIDGET, true);
        enc.classicMapButton = r.getBoolean(CLASSIC_MAP_BUTTON, false);
        enc.streamWithScreenOff = r.getBoolean(STREAM_SCREEN_OFF, false);
        enc.powerDoublePress = r.getBoolean(POWER_DOUBLE_PRESS, false);
        enc.fovRefreshSec  = Math.max(1, r.getInt(FOV_REFRESH_SEC, 3));
        enc.fovRangeM      = Math.max(1, r.getInt(FOV_RANGE_M, 100));
        enc.recordHeight   = r.getInt(RECORD_HEIGHT, 0);
        enc.recordFps      = r.getInt(RECORD_FPS, 0);
        enc.networkCameraUrl = SecretStore.decrypt(
                r.getString(NET_CAMERA_URL, DEFAULT_NET_CAMERA_URL)).trim();
        enc.recordToGallery = r.getBoolean(RECORD_TO_GALLERY, false);
        enc.lanViewerUser  = r.getString(LAN_VIEWER_USERNAME, "").trim();
        enc.lanViewerPass  = SecretStore.decrypt(r.getString(LAN_VIEWER_PASS, ""));
        enc.lanAllowCellular = r.getBoolean(LAN_ALLOW_CELLULAR, false);

        loadProfileInto(r, srv.destination, enc);
    }

    /** Re-save any secret that is still plaintext (e.g. just provisioned by a .pref). */
    private static void encryptPlaintextSecrets(Context ctx) {
        SharedPreferences sp = prefs(ctx);
        SharedPreferences.Editor e = null;
        for (String k : SECRET_KEYS) {
            Object v;
            try { v = sp.getAll().get(k); } catch (RuntimeException ex) { continue; }
            if (!(v instanceof String)) continue;
            String plain = (String) v;
            if (plain.isEmpty() || SecretStore.isEncrypted(plain)) continue;
            String enc = SecretStore.encrypt(plain);
            if (enc.equals(plain)) continue;     // keystore unavailable: leave as is
            if (e == null) e = sp.edit();
            e.putString(k, enc);
        }
        if (e != null) e.commit();
    }

    /** The capture/encode profile saved for {@code dest} (globals left at defaults). */
    public static EncoderConfig loadProfile(Context ctx, MediaServerConfig.Destination dest) {
        EncoderConfig enc = new EncoderConfig();
        loadProfileInto(reader(ctx), dest, enc);
        return enc;
    }

    private static void loadProfileInto(PrefReader r,
                                        MediaServerConfig.Destination dest,
                                        EncoderConfig enc) {
        String d = dest.name();
        enc.resolution = parseResolution(
                r.getString(profile(RESOLUTION, d), r.getString(RESOLUTION, "P720")));
        enc.fps             = r.getInt(profile(FPS, d), r.getInt(FPS, 30));
        enc.bitrateKbps     = r.getInt(profile(BITRATE, d), r.getInt(BITRATE, 2500));
        enc.useFrontCamera  = r.getBoolean(profile(FRONT_CAMERA, d), r.getBoolean(FRONT_CAMERA, false));
        enc.cameraId        = r.getString(profile(CAMERA_ID, d), r.getString(CAMERA_ID, ""));
        // "auto" is the settings declaration's name for "built-in camera, chosen by
        // front_camera" — a dropdown value can't usefully be empty. Internally that's "".
        if (CAMERA_AUTO.equalsIgnoreCase(enc.cameraId.trim())) enc.cameraId = "";
        // Fresh installs default to Auto (-1, follow ATAK's orientation); an existing
        // save keeps whatever manual rotation was already chosen.
        enc.rotationDegrees = validRotation(r.getInt(profile(ROTATION, d), r.getInt(ROTATION, -1)));
        enc.gopSeconds      = r.getInt(profile(KEYFRAME_SEC, d), r.getInt(KEYFRAME_SEC, 2));
        enc.streamAudio     = r.getBoolean(profile(STREAM_AUDIO, d), r.getBoolean(STREAM_AUDIO, true));
    }

    public static void save(Context ctx, MediaServerConfig srv, EncoderConfig enc) {
        // commit() (not apply()) so the write is on disk before this call returns —
        // apply()'s write-behind can otherwise be lost if ATAK is force-stopped/killed
        // shortly after Save, which is exactly what "restart ATAK" testing does.
        SharedPreferences.Editor e = prefs(ctx).edit();
        e.putString(DESTINATION, srv.destination.name())
                .putString(ALIAS, nz(srv.alias, "VIDEO_1"))
                .putString(SERVER_HOST, srv.host == null ? "" : srv.host.trim())
                .putString(STREAM_PATH, nz(srv.streamPath, "icu"))
                .putString(USERNAME, srv.username == null ? "" : srv.username)
                .putString(PASSWORD, SecretStore.encrypt(srv.password))
                .putInt(SERVER_PORT, srv.serverPort)
                .putString(SRT_PASSPHRASE, SecretStore.encrypt(srv.srtPassphrase))
                .putString(FEED_UUID, srv.feedUuid == null ? "" : srv.feedUuid)
                .putString(PUSH_PROTOCOL, srv.pushProtocol.name())
                .putBoolean(SHOW_STATUS_WIDGET, enc.showStatusWidget)
                .putBoolean(CLASSIC_MAP_BUTTON, enc.classicMapButton)
                .putBoolean(STREAM_SCREEN_OFF, enc.streamWithScreenOff)
                .putBoolean(POWER_DOUBLE_PRESS, enc.powerDoublePress)
                .putInt(FOV_REFRESH_SEC, enc.fovRefreshSec)
                .putInt(FOV_RANGE_M, enc.fovRangeM)
                .putInt(RECORD_HEIGHT, enc.recordHeight)
                .putInt(RECORD_FPS, enc.recordFps)
                .putString(NET_CAMERA_URL, SecretStore.encrypt(
                        enc.networkCameraUrl == null ? "" : enc.networkCameraUrl.trim()))
                .putBoolean(RECORD_TO_GALLERY, enc.recordToGallery)
                .putString(LAN_VIEWER_USERNAME, enc.lanViewerUser == null ? "" : enc.lanViewerUser.trim())
                .putString(LAN_VIEWER_PASS, SecretStore.encrypt(enc.lanViewerPass))
                .putBoolean(LAN_ALLOW_CELLULAR, enc.lanAllowCellular);
        putProfile(e, srv.destination, enc);
        e.commit();
    }

    /** Persist the capture/encode profile for {@code dest} (globals untouched). */
    public static void saveProfile(Context ctx, MediaServerConfig.Destination dest,
                                   EncoderConfig enc) {
        SharedPreferences.Editor e = prefs(ctx).edit();
        putProfile(e, dest, enc);
        e.commit();
    }

    private static void putProfile(SharedPreferences.Editor e,
                                   MediaServerConfig.Destination dest,
                                   EncoderConfig enc) {
        String d = dest.name();
        e.putString(profile(RESOLUTION, d), enc.resolution.name())
                .putInt(profile(FPS, d), enc.fps)
                .putInt(profile(BITRATE, d), enc.bitrateKbps)
                .putBoolean(profile(FRONT_CAMERA, d), enc.useFrontCamera)
                .putString(profile(CAMERA_ID, d), enc.cameraId == null ? "" : enc.cameraId)
                .putInt(profile(ROTATION, d), enc.rotationDegrees)
                .putInt(profile(KEYFRAME_SEC, d), enc.gopSeconds)
                .putBoolean(profile(STREAM_AUDIO, d), enc.streamAudio);
    }

    /**
     * A string of every value {@link #load} produces, for change detection: two
     * snapshots differ exactly when the live settings would differ. Used to tell
     * whether an ATAK preference import touched ICU's settings.
     */
    public static String snapshot(MediaServerConfig srv, EncoderConfig enc) {
        return srv.destination + "|" + srv.alias + "|" + srv.host + "|" + srv.streamPath
                + "|" + srv.username + "|" + srv.password + "|" + srv.serverPort
                + "|" + srv.srtPassphrase + "|" + srv.feedUuid + "|" + srv.pushProtocol
                + "|" + enc.showStatusWidget + "|" + enc.classicMapButton
                + "|" + enc.streamWithScreenOff
                + "|" + enc.powerDoublePress
                + "|" + enc.fovRefreshSec + "|" + enc.fovRangeM
                + "|" + enc.recordHeight + "|" + enc.recordFps + "|" + enc.networkCameraUrl
                + "|" + enc.resolution + "|" + enc.fps + "|" + enc.bitrateKbps
                + "|" + enc.useFrontCamera + "|" + enc.cameraId + "|" + enc.rotationDegrees
                + "|" + enc.gopSeconds + "|" + enc.streamAudio
                + "|" + enc.recordToGallery + "|" + enc.lanViewerUser + "|" + enc.lanViewerPass
                + "|" + enc.lanAllowCellular;
    }

    /**
     * Everything that decides <b>where</b> a broadcast goes and who can reach it. When a
     * {@code .pref} import changes any of it mid-broadcast, the broadcast stops instead
     * of silently following the file to a new destination.
     */
    public static String targetSnapshot(MediaServerConfig srv, EncoderConfig enc) {
        return srv.destination + "|" + srv.pushProtocol + "|" + srv.host + "|" + srv.serverPort
                + "|" + srv.streamPath + "|" + srv.username + "|" + srv.password
                + "|" + srv.srtPassphrase + "|" + enc.cameraId + "|" + enc.networkCameraUrl
                + "|" + enc.lanViewerUser + "|" + enc.lanViewerPass + "|" + enc.lanAllowCellular;
    }

    /** -1 (Auto) or a right angle; anything else (a typo in a {@code .pref}, or -1 read
     *  back unsigned as 4294967295 by a tool) means Auto. */
    static int validRotation(int deg) {
        return (deg == 0 || deg == 90 || deg == 180 || deg == 270) ? deg : -1;
    }

    /** {@code P720}, {@code 720p} and {@code 720} all mean 720p; unknown → 720p. */
    static EncoderConfig.Resolution parseResolution(String v) {
        String s = v == null ? "" : v.trim().toUpperCase(Locale.US);
        if (s.endsWith("P")) s = s.substring(0, s.length() - 1);
        if (s.startsWith("P")) s = s.substring(1);
        for (EncoderConfig.Resolution res : EncoderConfig.Resolution.values())
            if (Integer.toString(res.h).equals(s)) return res;
        return EncoderConfig.Resolution.P720;
    }

    /** The current store, after pulling in anything left in (or imported into) the
     *  pre-3.3.0 one — see {@link PrefStoreMigrator}. */
    private static SharedPreferences prefs(Context ctx) {
        SharedPreferences current = ctx.getSharedPreferences(FILE, Context.MODE_PRIVATE);
        PrefStoreMigrator.absorb(
                ctx.getSharedPreferences(LEGACY_FILE, Context.MODE_PRIVATE), current);
        return current;
    }

    private static PrefReader reader(Context ctx) { return new PrefReader(prefs(ctx)); }

    private static String nz(String v, String def) {
        return (v == null || v.trim().isEmpty()) ? def : v.trim();
    }

    /** The operator's ATAK callsign, or null if unavailable. */
    private static String deviceCallsign() {
        try {
            MapView mv = MapView.getMapView();
            String cs = (mv != null) ? mv.getDeviceCallsign() : null;
            return (cs == null || cs.trim().isEmpty()) ? null : cs.trim();
        } catch (Throwable t) {
            return null;
        }
    }

    /** Callsign reduced to a URL/stream-path-safe token (letters, digits, - and _). */
    private static String pathSafe(String s) {
        String p = s.replaceAll("[^A-Za-z0-9_-]", "");
        return p.isEmpty() ? "icu" : p;
    }
}
