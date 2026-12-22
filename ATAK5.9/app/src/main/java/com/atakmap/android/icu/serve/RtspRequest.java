package com.atakmap.android.icu.serve;

import java.io.IOException;
import java.io.InputStream;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Defensive parsing for requests arriving at the on-device {@link RtspServer}.
 *
 * <p>Everything here treats the peer as untrusted: lines and header blocks are size
 * capped, numbers are range checked, and nothing throws an unchecked exception on bad
 * input. A malformed request must cost one connection, never the ATAK process.</p>
 *
 * <p>Pure Java (no Android imports) so it is unit-tested on the JVM.</p>
 */
final class RtspRequest {

    /** Longest single request or header line accepted. */
    static final int MAX_LINE = 4096;
    /** Most header lines accepted in one request. */
    static final int MAX_HEADERS = 64;

    private static final Pattern CLIENT_PORT = Pattern.compile("client_port=(\\d{1,5})");
    private static final Pattern TRACK_ID    = Pattern.compile("trackID=(\\d{1,5})");

    final String method;
    final String uri;
    final String[] lines;

    private RtspRequest(String method, String uri, String[] lines) {
        this.method = method;
        this.uri = uri;
        this.lines = lines;
    }

    /**
     * Read one request header block (request line + headers, up to the blank line).
     *
     * @return the request, or {@code null} at end of stream
     * @throws IOException on an oversized line or header block, or a read error
     */
    static RtspRequest read(InputStream in) throws IOException {
        String first;
        do {                                       // tolerate stray CRLFs between requests
            first = readLine(in, MAX_LINE);
            if (first == null) return null;
        } while (first.isEmpty());

        String[] lines = new String[MAX_HEADERS + 1];
        lines[0] = first;
        int n = 1;
        while (true) {
            String line = readLine(in, MAX_LINE);
            if (line == null) return null;
            if (line.isEmpty()) break;
            if (n > MAX_HEADERS) throw new IOException("too many header lines");
            lines[n++] = line;
        }
        String[] trimmed = new String[n];
        System.arraycopy(lines, 0, trimmed, 0, n);

        String[] parts = first.split(" ");
        String method = parts.length > 0 ? parts[0] : "";
        String uri = parts.length > 1 ? parts[1] : "";
        return new RtspRequest(method, uri, trimmed);
    }

    /** Value of the first header named {@code name} (case-insensitive), or null. */
    String header(String name) {
        String prefix = name.toLowerCase(Locale.US) + ":";
        for (int i = 1; i < lines.length; i++) {
            String l = lines[i];
            if (l.length() >= prefix.length()
                    && l.substring(0, prefix.length()).toLowerCase(Locale.US).equals(prefix))
                return l.substring(prefix.length()).trim();
        }
        return null;
    }

    /** CSeq echoed back in the response; "0" if absent. Digits only, so a hostile value
     *  can't inject extra response headers. */
    String cseq() {
        String v = header("CSeq");
        if (v == null) return "0";
        String digits = v.replaceAll("[^0-9]", "");
        if (digits.isEmpty()) return "0";
        return digits.length() > 9 ? digits.substring(0, 9) : digits;
    }

    /**
     * The client's RTP port from a {@code Transport:} header, or -1 if absent or unusable.
     * RTP takes the even port and RTCP the next one, so 1..65534 is the valid range.
     */
    static int parseClientPort(String transport) {
        if (transport == null) return -1;
        Matcher m = CLIENT_PORT.matcher(transport);
        if (!m.find()) return -1;
        int p = Integer.parseInt(m.group(1));     // at most 5 digits: cannot overflow
        return (p >= 1 && p <= 65534) ? p : -1;
    }

    /**
     * The trackID in a SETUP URI. A bare URI (no trackID) means 0, the video track.
     * Returns -1 for a trackID out of range.
     */
    static int parseTrackId(String uri) {
        if (uri == null) return 0;
        Matcher m = TRACK_ID.matcher(uri);
        if (!m.find()) {
            return uri.contains("trackID=") ? -1 : 0;
        }
        int t = Integer.parseInt(m.group(1));
        return (t >= 0 && t <= 2) ? t : -1;
    }

    /**
     * Read one CRLF- (or LF-) terminated line as ISO-8859-1.
     *
     * @return the line without its terminator, or {@code null} at end of stream
     * @throws IOException if the line is longer than {@code max}
     */
    static String readLine(InputStream in, int max) throws IOException {
        StringBuilder sb = new StringBuilder(64);
        while (true) {
            int b = in.read();
            if (b < 0) return sb.length() == 0 ? null : sb.toString();
            if (b == '\n') {
                int len = sb.length();
                if (len > 0 && sb.charAt(len - 1) == '\r') sb.setLength(len - 1);
                return sb.toString();
            }
            if (sb.length() >= max) throw new IOException("request line too long");
            sb.append((char) b);
        }
    }
}
