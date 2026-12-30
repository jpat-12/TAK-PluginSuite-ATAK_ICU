package com.atakmap.android.icu.util;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertTrue;
import static org.junit.Assume.assumeTrue;

import com.atakmap.android.icu.capture.EncoderConfig;
import com.atakmap.android.icu.serve.MediaServerConfig;

import org.junit.Test;

import java.io.File;

/**
 * What a {@code .pref} import provisions: entries typed by their declared class (see
 * {@link PrefFile}) and read back through {@link Prefs#load(PrefReader, String,
 * MediaServerConfig, EncoderConfig)}. All values are made up.
 */
public class PrefImportTest {

    private static String pref(String entries) {
        return "<?xml version='1.0' standalone='yes'?>\n<preferences>\n"
                + "<preference version=\"1\" name=\"" + PrefKeys.FILE + "\">\n" + entries
                + "</preference>\n"
                + "<preference version=\"1\" name=\"com.atakmap.app.civ_preferences\">\n"
                + "<entry key=\"server_host\" class=\"class java.lang.String\">other.block.invalid</entry>\n"
                + "</preference>\n</preferences>\n";
    }

    private static String entry(String key, String cls, String value) {
        return "<entry key=\"" + key + "\" class=\"class java.lang." + cls + "\">" + value + "</entry>\n";
    }

    private static MediaServerConfig srv;
    private static EncoderConfig enc;

    private static void load(FakeSharedPreferences sp, String callsign) {
        srv = new MediaServerConfig();
        enc = new EncoderConfig();
        Prefs.load(new PrefReader(sp), callsign, srv, enc);
    }

    @Test public void shippedTemplateLoads() throws Exception {
        File template = new File("../docs/icu-settings-template.pref");
        assumeTrue("run from the app/ module directory", template.isFile());
        load(PrefFile.load(template), "ALPHA-1");

        assertEquals(MediaServerConfig.Destination.SERVER, srv.destination);
        assertEquals(MediaServerConfig.PushProtocol.RTSP, srv.pushProtocol);
        assertEquals("mediamtx.example.net", srv.host);
        assertEquals(8554, srv.serverPort);
        assertEquals("", srv.username);
        assertEquals("", srv.password);
        // alias/stream_path are commented out in the template: per-device callsign defaults.
        assertEquals("ALPHA-1", srv.alias);
        assertEquals("ALPHA-1", srv.streamPath);
        assertEquals(EncoderConfig.Resolution.P720, enc.resolution);
        assertEquals(30, enc.fps);
        assertEquals(2500, enc.bitrateKbps);
        assertEquals(-1, enc.rotationDegrees);
        assertEquals("rtsp://172.20.1.1:554/stream1", enc.networkCameraUrl);
        assertFalse(enc.lanAllowCellular);
        assertFalse(enc.recordToGallery);
        assertTrue(enc.showStatusWidget);
        assertFalse(enc.classicMapButton);
    }

    @Test public void valuesInThePre330StoreAreMovedAcross() {
        FakeSharedPreferences legacy = new FakeSharedPreferences()
                .put("server_host", "media.example.invalid").put("power_double_press", true);
        FakeSharedPreferences current = new FakeSharedPreferences().put("server_host", "old.invalid");
        PrefStoreMigrator.absorb(legacy, current);
        load(current, null);
        assertEquals("media.example.invalid", srv.host);
        assertTrue(enc.powerDoublePress);
        assertTrue(legacy.getAll().isEmpty());
    }

    @Test public void theOldMapButtonCanBeChosen() {
        load(new FakeSharedPreferences(), null);
        String before = Prefs.snapshot(srv, enc);
        load(new FakeSharedPreferences().put("classic_map_button", true), null);
        assertTrue(enc.classicMapButton);
        assertTrue(enc.copy().classicMapButton);
        assertFalse("an import must notice the change", before.equals(Prefs.snapshot(srv, enc)));
    }

    @Test public void onlyTheIcuBlockIsRead() throws Exception {
        load(PrefFile.load(pref(entry("server_host", "String", "media.example.invalid"))), null);
        assertEquals("media.example.invalid", srv.host);
    }

    @Test public void passwordWithXmlAndUrlSpecialCharactersArrivesIntact() throws Exception {
        load(PrefFile.load(pref(
                entry("username", "String", "pub")
                + entry("password", "String", "p#&amp;s&lt;s&gt;:/?@%+\"x")
                + entry("srt_passphrase", "String", "long#phrase&amp;1")
                + entry("net_camera_url", "String", "rtsp://admin:c%23m@10.1.1.2:554/s1"))), null);
        assertEquals("pub", srv.username);
        assertEquals("p#&s<s>:/?@%+\"x", srv.password);
        assertEquals("long#phrase&1", srv.srtPassphrase);
        assertEquals("rtsp://admin:c%23m@10.1.1.2:554/s1", enc.networkCameraUrl);
        // A credentialed camera URL never leaves the device as-is.
        assertEquals("rtsp://10.1.1.2:554/s1", UrlRedactor.stripCredentials(enc.networkCameraUrl));
    }

    @Test public void wrongDeclaredTypesFallBackPerSetting() throws Exception {
        load(PrefFile.load(pref(
                entry("server_host", "String", "  media.example.invalid  ")
                + entry("server_port", "String", "1935")
                + entry("push_protocol", "String", "rtmp")
                + entry("fps.SERVER", "String", "twenty")
                + entry("bitrate.SERVER", "Integer", "lots")
                + entry("lan_allow_cellular", "String", "yes")
                + entry("fov_refresh_sec", "Integer", "0")
                + entry("fov_range_m", "Integer", "-5")
                + entry("destination", "String", "MOON"))), null);
        assertEquals("media.example.invalid", srv.host);
        assertEquals(1935, srv.serverPort);
        assertEquals(MediaServerConfig.PushProtocol.RTMP, srv.pushProtocol);
        assertEquals(MediaServerConfig.Destination.SERVER, srv.destination);
        assertEquals(30, enc.fps);
        assertEquals(2500, enc.bitrateKbps);
        assertTrue(enc.lanAllowCellular);
        assertEquals(1, enc.fovRefreshSec);
        assertEquals(1, enc.fovRangeM);
    }

    @Test public void protocolWithoutPortGetsThatProtocolsDefault() throws Exception {
        load(PrefFile.load(pref(entry("push_protocol", "String", "SRT"))), null);
        assertEquals(8890, srv.serverPort);
        load(PrefFile.load(pref(entry("push_protocol", "String", "RTMP"))), null);
        assertEquals(1935, srv.serverPort);
    }

    @Test public void profilesAreSeparatePerDestinationWithLegacyFallback() throws Exception {
        FakeSharedPreferences sp = PrefFile.load(pref(
                entry("destination", "String", "LAN")
                + entry("fps", "Integer", "24")
                + entry("fps.SERVER", "Integer", "15")
                + entry("resolution.LAN", "String", "1080p")));
        load(sp, null);
        assertEquals(MediaServerConfig.Destination.LAN, srv.destination);
        assertEquals(24, enc.fps);                       // .LAN unset: legacy key
        assertEquals(EncoderConfig.Resolution.P1080, enc.resolution);

        sp.put("destination", "SERVER");
        load(sp, null);
        assertEquals(15, enc.fps);
        assertEquals(EncoderConfig.Resolution.P720, enc.resolution);
    }

    @Test public void callsignDefaultsAndMigration() throws Exception {
        load(new FakeSharedPreferences(), "Bravo 2/x");
        assertEquals("Bravo 2/x", srv.alias);
        assertEquals("Bravo2x", srv.streamPath);

        load(PrefFile.load(pref(entry("alias", "String", "VIDEO_1") + entry("stream_path", "String", "icu"))), "C3");
        assertEquals("C3", srv.alias);                    // old shared defaults migrate
        assertEquals("C3", srv.streamPath);

        load(PrefFile.load(pref(entry("alias", "String", "Truck") + entry("stream_path", "String", "truck"))), "C3");
        assertEquals("Truck", srv.alias);                 // custom values are kept
        assertEquals("truck", srv.streamPath);

        load(new FakeSharedPreferences(), null);
        assertEquals("VIDEO_1", srv.alias);
        assertEquals("icu", srv.streamPath);
    }

    @Test public void resolutionSpellings() {
        assertEquals(EncoderConfig.Resolution.P720, Prefs.parseResolution("P720"));
        assertEquals(EncoderConfig.Resolution.P1080, Prefs.parseResolution("1080p"));
        assertEquals(EncoderConfig.Resolution.P480, Prefs.parseResolution(" 480 "));
        assertEquals(EncoderConfig.Resolution.P720, Prefs.parseResolution("4K"));
        assertEquals(EncoderConfig.Resolution.P720, Prefs.parseResolution(null));
    }

    @Test public void targetSnapshotChangesOnlyForWhereTheBroadcastGoes() throws Exception {
        FakeSharedPreferences sp = PrefFile.load(pref(entry("server_host", "String", "a.invalid")));
        load(sp, null);
        String target = Prefs.targetSnapshot(srv, enc);
        String all = Prefs.snapshot(srv, enc);

        sp.put("bitrate.SERVER", 4000);                  // encoding-only change
        load(sp, null);
        assertEquals(target, Prefs.targetSnapshot(srv, enc));
        assertNotEquals(all, Prefs.snapshot(srv, enc));

        sp.put("password", "new#secret");                // who can reach it
        load(sp, null);
        assertNotEquals(target, Prefs.targetSnapshot(srv, enc));

        load(sp, null);
        String t2 = Prefs.targetSnapshot(srv, enc);
        sp.put("server_host", "b.invalid");             // where it goes
        load(sp, null);
        assertNotEquals(t2, Prefs.targetSnapshot(srv, enc));
    }
}
