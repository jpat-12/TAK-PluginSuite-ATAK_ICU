package com.atakmap.android.icu.armed;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import com.atakmap.android.icu.capture.EncoderConfig;
import com.atakmap.android.icu.serve.MediaServerConfig;
import com.atakmap.android.icu.util.Prefs;

import org.junit.Test;

/** The parts of power-button streaming that decide things. Synthetic values throughout. */
public class ArmedTest {

    @Test public void settingsSurviveTheTripToTheService() {
        MediaServerConfig s = new MediaServerConfig();
        s.destination = MediaServerConfig.Destination.SERVER;
        s.pushProtocol = MediaServerConfig.PushProtocol.RTMP;
        s.alias = "Tëst = 1:#!\n two";
        s.host = "media.example.org";
        s.streamPath = "test1";
        s.username = "user";
        s.password = "a\\b= c";
        s.serverPort = 1935;
        s.srtPassphrase = "";
        EncoderConfig e = new EncoderConfig();
        e.resolution = EncoderConfig.Resolution.P1080;
        e.bitrateKbps = 4321;
        e.fps = 24;
        e.gopSeconds = 3;
        e.useFrontCamera = true;
        e.cameraId = "2";
        e.networkCameraUrl = "rtsp://camera.example.org/one";
        e.rotationDegrees = -1;
        e.streamAudio = false;
        e.lanViewerUser = "viewer";
        e.lanViewerPass = "example";
        e.lanAllowCellular = true;
        e.powerDoublePress = true;

        MediaServerConfig s2 = new MediaServerConfig();
        EncoderConfig e2 = new EncoderConfig();
        ConfigCodec.decode(ConfigCodec.encode(s, e), s2, e2);
        assertEquals(Prefs.snapshot(s, e), Prefs.snapshot(s2, e2));
    }

    @Test public void incompleteSettingsAreRefused() {
        String good = ConfigCodec.encode(new MediaServerConfig(), new EncoderConfig());
        for (String bad : new String[] { null, "", "host=x", good.replace("fps=", "fsp=") }) {
            try {
                ConfigCodec.decode(bad, new MediaServerConfig(), new EncoderConfig());
                fail("accepted: " + bad);
            } catch (IllegalArgumentException expected) { }
        }
    }

    @Test public void onlyAtakMayTalkToTheService() {
        assertNull(CallerPolicy.atakPackage(null));
        assertNull(CallerPolicy.atakPackage(new String[] { "com.example.other", "com.atakmap.app.civ.fake" }));
        assertEquals("com.atakmap.app.civ",
                CallerPolicy.atakPackage(new String[] { "com.example.other", "com.atakmap.app.civ" }));
        assertEquals(CallerPolicy.Verdict.REFUSED, CallerPolicy.judge(null, ""));
        assertEquals(CallerPolicy.Verdict.NEW, CallerPolicy.judge("com.atakmap.app.civ/aa", ""));
        assertEquals(CallerPolicy.Verdict.TRUSTED,
                CallerPolicy.judge("com.atakmap.app.civ/aa", "com.atakmap.app.civ/aa"));
        // same name, different signer
        assertEquals(CallerPolicy.Verdict.NEW,
                CallerPolicy.judge("com.atakmap.app.civ/bb", "com.atakmap.app.civ/aa"));
    }

    @Test public void screenOffHandsThePhoneCameraToTheArmedService() {
        assertTrue(ScreenOffPolicy.handOver(true, true, true));
        assertFalse("not armed", ScreenOffPolicy.handOver(true, true, false));
        assertFalse("USB or network camera", ScreenOffPolicy.handOver(true, false, true));
        assertFalse("not allowed", ScreenOffPolicy.handOver(false, true, true));
    }

    @Test public void screenStaysOnWhenNothingCouldKeepStreaming() {
        assertTrue("not armed", ScreenOffPolicy.keepScreenOn(true, true, false));
        assertFalse(ScreenOffPolicy.keepScreenOn(true, true, true));
        assertFalse("USB or network camera", ScreenOffPolicy.keepScreenOn(true, false, false));
        assertTrue("not allowed", ScreenOffPolicy.keepScreenOn(false, true, true));
    }

    @Test public void turningSoundOnNeedsArmingAgain() {
        assertTrue(ArmedState.needsArm(false, false, false, false));
        assertFalse(ArmedState.needsArm(true, false, false, false));
        assertTrue(ArmedState.needsArm(true, true, false, false));
        assertFalse(ArmedState.needsArm(true, true, true, false));
        assertFalse("the user said no to the microphone", ArmedState.needsArm(true, true, false, true));
    }
}
