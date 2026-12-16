package com.atakmap.android.icu.serve;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

/**
 * Server side of RTSP Digest authentication (RFC 2617, MD5), for the optional viewer
 * login on the on-device {@link RtspServer}.
 *
 * <p>Digest rather than Basic because the LAN stream is plain RTSP over TCP: Basic would
 * put the password on the wire in base64. One instance per client connection; the nonce
 * lives as long as the connection. Both the plain and the {@code qop=auth} response forms
 * are accepted, since players differ in which they send.</p>
 *
 * <p>Pure Java (no Android imports) so it is unit-tested on the JVM.</p>
 */
final class RtspDigestAuth {

    static final String REALM = "ATAK-ICU";

    private static final SecureRandom RNG = new SecureRandom();

    private final String user;
    private final String pass;
    private final String nonce;

    RtspDigestAuth(String user, String pass) {
        this(user, pass, newNonce());
    }

    /** Fixed nonce, for tests. */
    RtspDigestAuth(String user, String pass, String nonce) {
        this.user = user == null ? "" : user;
        this.pass = pass == null ? "" : pass;
        this.nonce = nonce;
    }

    /** The {@code WWW-Authenticate} header line (with CRLF) for a 401 response. */
    String challengeHeader() {
        return "WWW-Authenticate: Digest realm=\"" + REALM + "\", nonce=\"" + nonce + "\"\r\n";
    }

    /** True if {@code authorization} (the header value) is a valid Digest answer to this
     *  connection's challenge for {@code method}. */
    boolean verify(String method, String authorization) {
        if (authorization == null || method == null) return false;
        String a = authorization.trim();
        if (a.length() < 7 || !a.substring(0, 7).equalsIgnoreCase("Digest ")) return false;
        Map<String, String> p = parseParams(a.substring(7));

        String username = p.get("username");
        String realm    = p.get("realm");
        String nonceIn  = p.get("nonce");
        String uri      = p.get("uri");
        String response = p.get("response");
        if (username == null || realm == null || nonceIn == null || uri == null || response == null)
            return false;
        if (!REALM.equals(realm) || !nonce.equals(nonceIn)) return false;

        String ha1 = md5(user + ":" + REALM + ":" + pass);
        String ha2 = md5(method + ":" + uri);
        String qop = p.get("qop");
        String expected;
        if (qop == null) {
            expected = md5(ha1 + ":" + nonce + ":" + ha2);
        } else if ("auth".equalsIgnoreCase(qop)) {
            String nc = p.get("nc"), cnonce = p.get("cnonce");
            if (nc == null || cnonce == null) return false;
            expected = md5(ha1 + ":" + nonce + ":" + nc + ":" + cnonce + ":" + qop + ":" + ha2);
        } else {
            return false;
        }
        // Constant-time compares: the username check too, so timing can't confirm it.
        boolean userOk = MessageDigest.isEqual(
                username.getBytes(StandardCharsets.UTF_8), user.getBytes(StandardCharsets.UTF_8));
        boolean respOk = MessageDigest.isEqual(
                response.toLowerCase(Locale.US).getBytes(StandardCharsets.US_ASCII),
                expected.getBytes(StandardCharsets.US_ASCII));
        return userOk & respOk;
    }

    /** {@code k="v", k2=v2} → map with lower-case keys and unquoted values. */
    static Map<String, String> parseParams(String s) {
        Map<String, String> out = new HashMap<>();
        int i = 0, n = s.length();
        while (i < n) {
            while (i < n && (s.charAt(i) == ' ' || s.charAt(i) == ',')) i++;
            int eq = s.indexOf('=', i);
            if (eq < 0) break;
            String key = s.substring(i, eq).trim().toLowerCase(Locale.US);
            i = eq + 1;
            String val;
            if (i < n && s.charAt(i) == '"') {
                int end = s.indexOf('"', i + 1);
                if (end < 0) break;
                val = s.substring(i + 1, end);
                i = end + 1;
            } else {
                int end = s.indexOf(',', i);
                if (end < 0) end = n;
                val = s.substring(i, end).trim();
                i = end;
            }
            if (!key.isEmpty() && !out.containsKey(key)) out.put(key, val);
        }
        return out;
    }

    static String md5(String s) {
        try {
            byte[] d = MessageDigest.getInstance("MD5").digest(s.getBytes(StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder(32);
            for (byte b : d) sb.append(String.format(Locale.US, "%02x", b & 0xFF));
            return sb.toString();
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);   // MD5 is mandatory on every JVM/Android
        }
    }

    private static String newNonce() {
        byte[] b = new byte[16];
        RNG.nextBytes(b);
        StringBuilder sb = new StringBuilder(32);
        for (byte x : b) sb.append(String.format(Locale.US, "%02x", x & 0xFF));
        return sb.toString();
    }
}
