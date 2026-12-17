package com.atakmap.android.icu.util;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Percent-encoding for the {@code user:password@} part of a stream URL (RFC 3986 §3.2.1).
 *
 * <p>Media-server passwords routinely contain {@code # @ : / ? % +}. Put into a URL raw,
 * {@code #} starts a fragment, {@code /} or {@code ?} ends the authority, and {@code @}
 * moves the host; {@code java.net.URI} then reports the wrong host or none. Each piece of
 * userinfo is therefore encoded on the way into a URL and decoded on the way out, with
 * {@code +} kept literal ({@link java.net.URLDecoder} would turn it into a space, which is
 * form encoding, not URL encoding).</p>
 *
 * <p>{@link #normalize} also accepts a URL that someone typed or pasted with a raw
 * password in it, and re-encodes just the userinfo so it parses.</p>
 */
public final class UrlUserInfo {

    private UrlUserInfo() {}

    private static final String HEX = "0123456789ABCDEF";

    /** {@code host[:port]}, then the end, a path, query or fragment (or whitespace in log text). */
    private static final Pattern HOST_PORT = Pattern.compile(
            "(?:\\[[0-9A-Fa-f:.]+\\]|[A-Za-z0-9._~%-]+)(?::\\d{1,5})?(?=$|[/?#\\s\"'<>])");

    /**
     * Encodes one userinfo component (a user name or a password). Everything except the
     * RFC 3986 unreserved characters is percent-encoded as UTF-8, so the result never
     * contains a {@code :} or {@code @} that could be mistaken for a separator.
     */
    public static String encode(String component) {
        if (component == null) return null;
        StringBuilder sb = new StringBuilder(component.length() + 8);
        for (byte b : component.getBytes(StandardCharsets.UTF_8)) {
            int c = b & 0xff;
            if ((c >= 'A' && c <= 'Z') || (c >= 'a' && c <= 'z') || (c >= '0' && c <= '9')
                    || c == '-' || c == '.' || c == '_' || c == '~') {
                sb.append((char) c);
            } else {
                sb.append('%').append(HEX.charAt(c >> 4)).append(HEX.charAt(c & 0xf));
            }
        }
        return sb.toString();
    }

    /**
     * Decodes {@code %XX} escapes as UTF-8. {@code +} stays {@code +}. A {@code %} that is
     * not followed by two hex digits is kept as-is rather than rejected.
     */
    public static String decode(String component) {
        if (component == null || component.indexOf('%') < 0) return component;
        ByteArrayOutputStream out = new ByteArrayOutputStream(component.length());
        int i = 0;
        while (i < component.length()) {
            char c = component.charAt(i);
            if (c == '%' && i + 2 < component.length()
                    && hex(component.charAt(i + 1)) >= 0 && hex(component.charAt(i + 2)) >= 0) {
                out.write((hex(component.charAt(i + 1)) << 4) | hex(component.charAt(i + 2)));
                i += 3;
            } else {
                byte[] bytes = String.valueOf(c).getBytes(StandardCharsets.UTF_8);
                if (Character.isHighSurrogate(c) && i + 1 < component.length()) {
                    bytes = component.substring(i, i + 2).getBytes(StandardCharsets.UTF_8);
                    i++;
                }
                out.write(bytes, 0, bytes.length);
                i++;
            }
        }
        return new String(out.toByteArray(), StandardCharsets.UTF_8);
    }

    /** {@code user[:password]}, each part encoded; null when there is no user name. */
    public static String build(String user, String password) {
        if (user == null || user.isEmpty()) return null;
        return encode(user) + (password == null || password.isEmpty() ? "" : ":" + encode(password));
    }

    /**
     * Where the userinfo of {@code url} is: {@code {start, end}} with {@code end} the index
     * of the separating {@code @}, or null if there is none. Tolerates raw reserved
     * characters inside the password ({@code rtsp://u:p#1/x@host/path}).
     *
     * <ol>
     *   <li>If the authority (up to the first {@code / ? #}) contains {@code @}, the
     *       userinfo ends at its last {@code @}, as in RFC 3986.</li>
     *   <li>Otherwise, if that authority is itself a plain {@code host[:port]}, there is
     *       no userinfo (an {@code @} further on belongs to the path or query).</li>
     *   <li>Otherwise the userinfo runs to the last {@code @} that is followed by a
     *       {@code host[:port]}.</li>
     * </ol>
     */
    public static int[] locate(String url) {
        if (url == null) return null;
        int scheme = url.indexOf("://");
        return scheme <= 0 ? null : locate(url, scheme, false);
    }

    /**
     * Same as {@link #locate(String)} for the URL whose {@code ://} is at {@code schemeSep}.
     * With {@code inText} the URL ends at the first whitespace or quote, for URLs embedded
     * in a log line.
     */
    static int[] locate(String s, int schemeSep, boolean inText) {
        int start = schemeSep + 3;
        int end = inText ? tokenEnd(s, start) : s.length();

        int authEnd = start;
        while (authEnd < end && "/?#".indexOf(s.charAt(authEnd)) < 0) authEnd++;
        int at = authEnd > start ? s.lastIndexOf('@', authEnd - 1) : -1;
        if (at >= start) return new int[] { start, at };

        Matcher plain = HOST_PORT.matcher(s).region(start, end);
        plain.useTransparentBounds(true);
        if (plain.lookingAt() && plain.end() == authEnd) return null;

        for (int i = end > start ? s.lastIndexOf('@', end - 1) : -1; i >= start;
                i = s.lastIndexOf('@', i - 1)) {
            Matcher m = HOST_PORT.matcher(s).region(i + 1, end);
            m.useTransparentBounds(true);
            if (m.lookingAt()) return new int[] { start, i };
        }
        return null;
    }

    /** The raw (still encoded) userinfo of {@code url}, or null. */
    public static String rawUserInfo(String url) {
        int[] loc = locate(url);
        return loc == null ? null : url.substring(loc[0], loc[1]);
    }

    /**
     * {@code url} with its userinfo re-encoded so {@link java.net.URI} parses it. Escapes
     * already present ({@code %23}) are kept; raw reserved characters are encoded. The first
     * {@code :} stays the user/password separator. Everything outside the userinfo is
     * untouched, and a URL with no userinfo is returned as-is.
     */
    public static String normalize(String url) {
        int[] loc = locate(url);
        if (loc == null) return url;
        String info = url.substring(loc[0], loc[1]);
        int colon = info.indexOf(':');
        String user = colon >= 0 ? info.substring(0, colon) : info;
        String pass = colon >= 0 ? info.substring(colon + 1) : null;
        String fixed = reencode(user) + (pass == null ? "" : ":" + reencode(pass));
        return url.substring(0, loc[0]) + fixed + url.substring(loc[1]);
    }

    /** Encode a component that may already contain valid {@code %XX} escapes. */
    private static String reencode(String raw) {
        return encode(decode(raw));
    }

    private static int tokenEnd(String s, int from) {
        int i = from;
        while (i < s.length()) {
            char c = s.charAt(i);
            if (Character.isWhitespace(c) || c == '"' || c == '\'' || c == '<' || c == '>') break;
            i++;
        }
        return i;
    }

    private static int hex(char c) {
        if (c >= '0' && c <= '9') return c - '0';
        if (c >= 'a' && c <= 'f') return c - 'a' + 10;
        if (c >= 'A' && c <= 'F') return c - 'A' + 10;
        return -1;
    }
}
