package com.atakmap.android.icu.armed;

import com.atakmap.android.icu.capture.EncoderConfig;
import com.atakmap.android.icu.serve.MediaServerConfig;

import java.io.IOException;
import java.io.StringReader;
import java.io.StringWriter;
import java.util.Properties;

/**
 * Carries the broadcast settings from ATAK to the armed service as one string. The two
 * run as different apps, so neither can read the other's saved settings. The string holds
 * the stream password: it only ever travels over the binder and is never logged.
 */
final class ConfigCodec {

    private ConfigCodec() {}

    static String encode(MediaServerConfig s, EncoderConfig e) {
        Properties p = new Properties();
        put(p, "destination", s.destination.name());
        put(p, "protocol", s.pushProtocol.name());
        put(p, "alias", s.alias);
        put(p, "host", s.host);
        put(p, "path", s.streamPath);
        put(p, "user", s.username);
        put(p, "pass", s.password);
        put(p, "port", s.serverPort);
        put(p, "srtPass", s.srtPassphrase);
        put(p, "resolution", e.resolution.name());
        put(p, "bitrate", e.bitrateKbps);
        put(p, "fps", e.fps);
        put(p, "gop", e.gopSeconds);
        put(p, "front", e.useFrontCamera);
        put(p, "camera", e.cameraId);
        put(p, "netCamera", e.networkCameraUrl);
        put(p, "rotation", e.rotationDegrees);
        put(p, "audio", e.streamAudio);
        put(p, "lanUser", e.lanViewerUser);
        put(p, "lanPass", e.lanViewerPass);
        put(p, "lanCellular", e.lanAllowCellular);
        StringWriter w = new StringWriter();
        try {
            p.store(w, null);
        } catch (IOException impossible) {
            throw new IllegalStateException(impossible);
        }
        return w.toString();
    }

    /** @throws IllegalArgumentException if the text is not a complete, valid config */
    static void decode(String text, MediaServerConfig s, EncoderConfig e) {
        Properties p = new Properties();
        try {
            p.load(new StringReader(text == null ? "" : text));
        } catch (IOException impossible) {
            throw new IllegalStateException(impossible);
        }
        s.destination = MediaServerConfig.Destination.valueOf(get(p, "destination"));
        s.pushProtocol = MediaServerConfig.PushProtocol.valueOf(get(p, "protocol"));
        s.alias = get(p, "alias");
        s.host = get(p, "host");
        s.streamPath = get(p, "path");
        s.username = get(p, "user");
        s.password = get(p, "pass");
        s.serverPort = num(p, "port");
        s.srtPassphrase = get(p, "srtPass");
        e.resolution = EncoderConfig.Resolution.valueOf(get(p, "resolution"));
        e.bitrateKbps = num(p, "bitrate");
        e.fps = num(p, "fps");
        e.gopSeconds = num(p, "gop");
        e.useFrontCamera = bool(p, "front");
        e.cameraId = get(p, "camera");
        e.networkCameraUrl = get(p, "netCamera");
        e.rotationDegrees = num(p, "rotation");
        e.streamAudio = bool(p, "audio");
        e.lanViewerUser = get(p, "lanUser");
        e.lanViewerPass = get(p, "lanPass");
        e.lanAllowCellular = bool(p, "lanCellular");
        // Recording at a different quality is a panel feature; the service never records.
        e.recordHeight = 0;
        e.recordFps = 0;
        e.powerDoublePress = true;
    }

    private static void put(Properties p, String k, Object v) {
        p.setProperty(k, v == null ? "" : v.toString());
    }

    private static String get(Properties p, String k) {
        String v = p.getProperty(k);
        if (v == null) throw new IllegalArgumentException("missing " + k);
        return v;
    }

    private static int num(Properties p, String k) { return Integer.parseInt(get(p, k)); }

    private static boolean bool(Properties p, String k) { return Boolean.parseBoolean(get(p, k)); }
}
