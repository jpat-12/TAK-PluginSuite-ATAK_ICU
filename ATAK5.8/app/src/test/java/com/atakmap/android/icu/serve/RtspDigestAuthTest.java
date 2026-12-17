package com.atakmap.android.icu.serve;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/** Credentials below are made up. */
public class RtspDigestAuthTest {

    private static final String NONCE = "0123456789abcdef0123456789abcdef";
    private final RtspDigestAuth auth = new RtspDigestAuth("viewer", "s3cret", NONCE);

    private static String answer(String user, String pass, String method, String uri) {
        String ha1 = RtspDigestAuth.md5(user + ":" + RtspDigestAuth.REALM + ":" + pass);
        String ha2 = RtspDigestAuth.md5(method + ":" + uri);
        String resp = RtspDigestAuth.md5(ha1 + ":" + NONCE + ":" + ha2);
        return "Digest username=\"" + user + "\", realm=\"" + RtspDigestAuth.REALM
                + "\", nonce=\"" + NONCE + "\", uri=\"" + uri + "\", response=\"" + resp + "\"";
    }

    @Test public void md5KnownValue() {
        assertEquals("5d41402abc4b2a76b9719d911017c592", RtspDigestAuth.md5("hello"));
    }

    @Test public void acceptsCorrectAnswer() {
        assertTrue(auth.verify("DESCRIBE",
                answer("viewer", "s3cret", "DESCRIBE", "rtsp://10.0.0.5:8554/live")));
    }

    @Test public void acceptsQopAuthAnswer() {
        String uri = "rtsp://10.0.0.5:8554/live";
        String ha1 = RtspDigestAuth.md5("viewer:" + RtspDigestAuth.REALM + ":s3cret");
        String ha2 = RtspDigestAuth.md5("DESCRIBE:" + uri);
        String resp = RtspDigestAuth.md5(ha1 + ":" + NONCE + ":00000001:abc:auth:" + ha2);
        assertTrue(auth.verify("DESCRIBE", "Digest username=\"viewer\", realm=\"ATAK-ICU\", nonce=\""
                + NONCE + "\", uri=\"" + uri + "\", qop=auth, nc=00000001, cnonce=\"abc\", response=\""
                + resp + "\""));
    }

    @Test public void rejectsWrongPasswordUserNonceOrScheme() {
        String uri = "rtsp://h/live";
        assertFalse(auth.verify("DESCRIBE", answer("viewer", "wrong", "DESCRIBE", uri)));
        assertFalse(auth.verify("DESCRIBE", answer("other", "s3cret", "DESCRIBE", uri)));
        assertFalse(auth.verify("PLAY", answer("viewer", "s3cret", "DESCRIBE", uri)));
        assertFalse(new RtspDigestAuth("viewer", "s3cret", "ffff").verify("DESCRIBE",
                answer("viewer", "s3cret", "DESCRIBE", uri)));
        assertFalse(auth.verify("DESCRIBE", "Basic dmlld2VyOnMzY3JldA=="));
        assertFalse(auth.verify("DESCRIBE", null));
        assertFalse(auth.verify("DESCRIBE", "Digest garbage"));
        assertFalse(auth.verify("DESCRIBE", "Digest username=\"viewer\", realm=\"ATAK-ICU"));
    }

    @Test public void challengeCarriesNonce() {
        assertEquals("WWW-Authenticate: Digest realm=\"ATAK-ICU\", nonce=\"" + NONCE + "\"\r\n",
                auth.challengeHeader());
    }
}
