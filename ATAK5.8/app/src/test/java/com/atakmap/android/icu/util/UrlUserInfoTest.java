package com.atakmap.android.icu.util;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import org.junit.Test;

import java.net.URI;

/** All hosts and credentials below are made up. */
public class UrlUserInfoTest {

    /** Passwords a media server admin might actually pick. */
    private static final String[] AWKWARD = {
            "p#ss", "p@ss", "p:ss", "p/ss", "p?ss", "p%ss", "p%23ss", "p+ss", "p ss",
            "p&ss=1", "p\"ss", "p\\ss", "#!@$%^&*()", "pässwörd", "密码", "😀x", "a:b@c/d?e#f",
    };

    @Test public void encodeLeavesOnlyUnreservedCharacters() {
        assertEquals("abcXYZ019-._~", UrlUserInfo.encode("abcXYZ019-._~"));
        assertEquals("p%23ss", UrlUserInfo.encode("p#ss"));
        assertEquals("p%40ss%3A%2F%3F%25%2B%20", UrlUserInfo.encode("p@ss:/?%+ "));
        assertEquals("p%C3%A4", UrlUserInfo.encode("pä"));
    }

    @Test public void decodeKeepsPlusLiteral() {
        assertEquals("a+b", UrlUserInfo.decode("a+b"));
        assertEquals("a b", UrlUserInfo.decode("a%20b"));
        assertEquals("p#ss", UrlUserInfo.decode("p%23ss"));
        assertEquals("pä", UrlUserInfo.decode("p%c3%a4"));
    }

    @Test public void decodeToleratesStrayPercent() {
        assertEquals("100%", UrlUserInfo.decode("100%"));
        assertEquals("5%zz", UrlUserInfo.decode("5%zz"));
        assertEquals("%2", UrlUserInfo.decode("%2"));
    }

    @Test public void encodeDecodeRoundTripsEveryAwkwardPassword() {
        for (String p : AWKWARD) assertEquals(p, UrlUserInfo.decode(UrlUserInfo.encode(p)));
    }

    @Test public void builtUrlParsesBackToTheSameCredentials() throws Exception {
        for (String p : AWKWARD) {
            String url = "rtsp://" + UrlUserInfo.build("pub:user", p) + "@media.example.invalid:8554/cam";
            URI u = new URI(url);
            assertEquals(p, "media.example.invalid", u.getHost());
            assertEquals(p, 8554, u.getPort());
            assertEquals(p, "/cam", u.getPath());
            String raw = u.getRawUserInfo();
            int colon = raw.indexOf(':');
            assertEquals(p, "pub:user", UrlUserInfo.decode(raw.substring(0, colon)));
            assertEquals(p, p, UrlUserInfo.decode(raw.substring(colon + 1)));
        }
    }

    @Test public void buildWithoutUserIsNullAndWithoutPasswordHasNoColon() {
        assertNull(UrlUserInfo.build(null, "x"));
        assertNull(UrlUserInfo.build("", "x"));
        assertEquals("admin", UrlUserInfo.build("admin", null));
        assertEquals("admin", UrlUserInfo.build("admin", ""));
    }

    @Test public void locateStandardAndRawPasswords() {
        assertArrayEquals(new int[] {7, 17}, UrlUserInfo.locate("rtsp://admin:pass@cam:554/s"));
        // Raw '@' in the password: the last '@' of the authority.
        assertEquals("admin:p@ss", UrlUserInfo.rawUserInfo("rtsp://admin:p@ss@cam.local:554/stream1"));
        // Raw '#', '/', '?' end the authority early; the host after the last '@' decides.
        assertEquals("admin:p#ss", UrlUserInfo.rawUserInfo("rtsp://admin:p#ss@cam.local:554/stream1"));
        assertEquals("admin:a/b", UrlUserInfo.rawUserInfo("rtsp://admin:a/b@cam.local/stream1"));
        assertEquals("admin:a?b", UrlUserInfo.rawUserInfo("rtsp://admin:a?b@10.0.0.9"));
        assertEquals("u:p", UrlUserInfo.rawUserInfo("rtsp://u:p@[fd00::5]:8554/x"));
    }

    @Test public void noUserinfoWhenAuthorityIsAPlainHost() {
        assertNull(UrlUserInfo.locate("rtsp://cam.local:554/stream1"));
        assertNull(UrlUserInfo.locate("rtsp://cam.local:554/path@with/at"));
        assertNull(UrlUserInfo.locate("rtmp://h:1935/app?user=u&pass=p@x"));
        assertNull(UrlUserInfo.locate("not a url"));
        assertNull(UrlUserInfo.locate(null));
    }

    @Test public void normalizeMakesRawPasswordsParseable() throws Exception {
        URI u = new URI(UrlUserInfo.normalize("rtsp://admin:p#ss/1?@cam.local:554/stream1?tcp"));
        assertEquals("cam.local", u.getHost());
        assertEquals("/stream1", u.getPath());
        assertEquals("tcp", u.getQuery());
        assertEquals("admin:p#ss/1?", u.getUserInfo());
    }

    @Test public void normalizeKeepsExistingEscapesAndLeavesPlainUrlsAlone() {
        assertEquals("rtsp://admin:p%23ss@cam:554/s", UrlUserInfo.normalize("rtsp://admin:p%23ss@cam:554/s"));
        assertEquals("rtsp://cam:554/s?tcp", UrlUserInfo.normalize("rtsp://cam:554/s?tcp"));
        // Only the first ':' separates user from password.
        assertEquals("rtsp://u:a%3Ab@h/s", UrlUserInfo.normalize("rtsp://u:a:b@h/s"));
    }
}
