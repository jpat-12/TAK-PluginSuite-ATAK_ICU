package com.atakmap.android.icu.util;

import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Removes credentials from stream URLs before they leave the device or reach a log.
 *
 * <p>Two jobs, kept apart on purpose:</p>
 * <ul>
 *   <li>{@link #stripCredentials} returns a URL with no userinfo and no secret query
 *       parameters. Use it for anything shared: CoT {@code <__video>} details, the TAK
 *       Server feed list, a clipboard copy.</li>
 *   <li>{@link #redact} masks credentials inside arbitrary text (log lines, exception
 *       messages) while keeping the rest readable.</li>
 * </ul>
 *
 * <p>Pure Java (no Android imports) so it is unit-tested on the JVM.</p>
 */
public final class UrlRedactor {

    /** Query parameters that carry a secret in the URL formats this plugin handles
     *  (MediaMTX {@code ?user=&pass=}, SRT {@code passphrase}, camera vendors). */
    private static final String[] SECRET_PARAMS = {
            "user", "username", "pass", "password", "passwd", "pwd",
            "passphrase", "token", "key", "auth", "secret"
    };

    /** {@code scheme://userinfo@} — the userinfo is everything up to the last '@' before
     *  the first '/', '?' or '#' after the scheme. */
    private static final Pattern USERINFO =
            Pattern.compile("([A-Za-z][A-Za-z0-9+.-]*://)([^/?#\\s\"'<>]*)@");

    private static final Pattern SECRET_QUERY;
    static {
        StringBuilder alt = new StringBuilder();
        for (String p : SECRET_PARAMS) {
            if (alt.length() > 0) alt.append('|');
            alt.append(Pattern.quote(p));
        }
        SECRET_QUERY = Pattern.compile("([?&](?:" + alt + ")=)([^&#\\s\"'<>]*)",
                Pattern.CASE_INSENSITIVE);
    }

    private UrlRedactor() {}

    /**
     * The URL with its userinfo and any secret query parameter removed, e.g.
     * {@code rtsp://u:p@host:8554/live?tcp} → {@code rtsp://host:8554/live?tcp} and
     * {@code rtmp://host/app?user=u&pass=p} → {@code rtmp://host/app}. Null-safe.
     */
    public static String stripCredentials(String url) {
        if (url == null) return null;
        String out = url;

        // Userinfo: keep the scheme, drop everything up to the last '@' of the authority
        // (the pattern is greedy, so a raw '@' inside a password is covered too).
        Matcher m = USERINFO.matcher(out);
        if (m.find()) out = out.substring(0, m.start(2)) + out.substring(m.end());

        // Secret query parameters: remove the whole name=value pair.
        int q = out.indexOf('?');
        if (q >= 0) {
            int hash = out.indexOf('#', q);
            String base = out.substring(0, q);
            String query = hash >= 0 ? out.substring(q + 1, hash) : out.substring(q + 1);
            String frag = hash >= 0 ? out.substring(hash) : "";
            StringBuilder kept = new StringBuilder();
            for (String pair : query.split("&", -1)) {
                if (pair.isEmpty()) continue;
                int eq = pair.indexOf('=');
                String name = (eq >= 0 ? pair.substring(0, eq) : pair).toLowerCase(Locale.US);
                if (isSecretParam(name)) continue;
                if (name.equals("streamid") && eq >= 0) pair = stripStreamIdCredentials(pair, eq);
                if (kept.length() > 0) kept.append('&');
                kept.append(pair);
            }
            out = kept.length() > 0 ? base + "?" + kept + frag : base + frag;
        }
        return out;
    }

    /**
     * Masks credentials anywhere in {@code text}: URL userinfo becomes {@code ***@} and
     * secret query values become {@code ***}. Suitable for log lines. Null-safe.
     */
    public static String redact(String text) {
        if (text == null || text.isEmpty()) return text;
        String out = USERINFO.matcher(text).replaceAll("$1***@");
        out = SECRET_QUERY.matcher(out).replaceAll("$1***");
        out = STREAMID_CREDS.matcher(out).replaceAll("$1:***");
        return out;
    }

    /** MediaMTX SRT stream ids may carry credentials: {@code action:path:user:pass}. */
    private static final Pattern STREAMID_CREDS = Pattern.compile(
            "((?i:streamid)=(?:publish|read):[^:&#\\s\"'<>]*):[^&#\\s\"'<>]*");

    /** {@code streamid=publish:path:user:pass} → {@code streamid=publish:path}. */
    private static String stripStreamIdCredentials(String pair, int eq) {
        String value = pair.substring(eq + 1);
        String[] parts = value.split(":", -1);
        if (parts.length <= 2) return pair;
        String action = parts[0].toLowerCase(Locale.US);
        if (!action.equals("publish") && !action.equals("read")) return pair;
        return pair.substring(0, eq + 1) + parts[0] + ":" + parts[1];
    }

    /** True if the URL carries userinfo or a secret query parameter. */
    public static boolean hasCredentials(String url) {
        if (url == null) return false;
        return !url.equals(stripCredentials(url));
    }

    private static boolean isSecretParam(String name) {
        for (String p : SECRET_PARAMS) if (p.equals(name)) return true;
        return false;
    }
}
