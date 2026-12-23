package com.atakmap.android.icu.serve;

import android.util.Base64;
import android.util.Log;

import java.io.BufferedInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.PrintWriter;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.InetAddress;
import java.net.NetworkInterface;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.SocketException;
import java.util.Arrays;
import java.util.Random;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * PHASE 2 — Minimal RTSP/RTP server that distributes H.264 from the phone camera.
 * Clients connect via RTSP and receive RTP/UDP unicast (RFC 3984 / 6184).
 *
 * <p>Ported from the proven TAK_ICU implementation. Wrapped by
 * {@link OnDeviceRtspTransport} to fit the {@link Transport} abstraction.</p>
 *
 * <p>Every peer is untrusted. Requests are parsed by {@link RtspRequest} (size capped,
 * range checked), each connection catches its own failures, and the number of
 * connections is capped, so one bad client can't take ATAK down. Optionally viewers must
 * log in ({@link RtspDigestAuth}), and by default connections arriving on a cellular
 * interface are refused ({@link LanAccessPolicy}).</p>
 */
public class RtspServer {

    private static final String TAG = "ICU.RtspServer";
    public static final int    PORT        = 8554;
    public static final String STREAM_PATH = "/live";

    private volatile byte[] sps;
    private volatile byte[] pps;

    public void setSps(byte[] sps) { this.sps = sps; }
    public void setPps(byte[] pps) { this.pps = pps; }

    // ── Optional AAC audio track (RFC 3640 mpeg4-generic), trackID=2 ──
    // Advertised in the SDP only once the AudioSpecificConfig is known (i.e. the
    // operator has mic audio on). Mirrors RtspPusher's audio side, but appended
    // AFTER the KLV m-line so the long-established video=0/KLV=1 track ids never
    // move for existing viewers.
    private volatile byte[] audioAsc;
    private volatile int    audioRate = 44100, audioChannels = 1;

    public void setAudioFormat(byte[] asc, int sampleRate, int channels) {
        this.audioAsc = asc;
        this.audioRate = sampleRate;
        this.audioChannels = channels;
    }

    /** Most simultaneous RTSP connections (viewers plus half-open handshakes). */
    static final int MAX_CLIENTS = 16;
    /** A client must finish OPTIONS → PLAY within this; after PLAY it may sit idle. */
    private static final int HANDSHAKE_TIMEOUT_MS = 15_000;

    // Access control, set before start() (see OnDeviceRtspTransport).
    private volatile String  viewerUser = "";
    private volatile String  viewerPass = "";
    private volatile boolean allowCellular;

    /** Require viewers to log in with Digest auth. Empty user = no login (the default). */
    public void setViewerCredentials(String user, String pass) {
        this.viewerUser = user == null ? "" : user.trim();
        this.viewerPass = pass == null ? "" : pass;
    }

    /** Accept viewers arriving over mobile data too (default: LAN/mesh interfaces only). */
    public void setAllowCellular(boolean allow) { this.allowCellular = allow; }

    public boolean requiresLogin() { return !viewerUser.isEmpty(); }

    private ServerSocket serverSocket;
    private Thread       acceptThread;
    private volatile boolean running;
    private final CopyOnWriteArrayList<ClientSession> clients = new CopyOnWriteArrayList<>();
    private final int  ssrc    = new Random().nextInt();
    private volatile int seqNum = 0;

    public interface Listener {
        void onClientConnected();
        void onClientDisconnected();
        void onError(String msg);
    }

    private Listener listener;
    public void setListener(Listener l) { this.listener = l; }

    public void start() throws IOException {
        running      = true;
        serverSocket = new ServerSocket(PORT);
        acceptThread = new Thread(() -> {
            while (running) {
                Socket s = null;
                try {
                    s = serverSocket.accept();
                    if (!admit(s)) { closeQuietly(s); continue; }
                    ClientSession c = new ClientSession(s);
                    clients.add(c);
                    Thread t = new Thread(c, "ICU-RtspClient");
                    t.setDaemon(true);
                    t.start();
                } catch (IOException e) {
                    if (running) Log.e(TAG, "Accept error", e);
                } catch (Throwable t) {
                    // Never let one connection end the accept loop (or, uncaught, ATAK).
                    Log.e(TAG, "Accept failure", t);
                    closeQuietly(s);
                }
            }
        }, "ICU-RtspAccept");
        acceptThread.start();
        Log.d(TAG, "RTSP server listening on :" + PORT);
    }

    /** Connection-level gate: client cap and the cellular-interface policy. */
    private boolean admit(Socket s) {
        if (clients.size() >= MAX_CLIENTS) {
            Log.w(TAG, "refusing RTSP connection: " + MAX_CLIENTS + " already open");
            return false;
        }
        if (!allowCellular && arrivedOnCellular(s)) {
            Log.w(TAG, "refusing RTSP connection on a mobile-data interface");
            return false;
        }
        return true;
    }

    private static boolean arrivedOnCellular(Socket s) {
        try {
            NetworkInterface nif = NetworkInterface.getByInetAddress(s.getLocalAddress());
            return nif != null && LanAccessPolicy.isCellularInterfaceName(nif.getName());
        } catch (SocketException | RuntimeException e) {
            return false;   // unknown interface: fall back to accepting, as before
        }
    }

    private static void closeQuietly(Socket s) {
        if (s == null) return;
        try { s.close(); } catch (IOException ignored) {}
    }

    public void stop() {
        running = false;
        for (ClientSession c : clients) c.close();
        clients.clear();
        try { if (serverSocket != null) serverSocket.close(); } catch (IOException ignored) {}
    }

    public int getClientCount() {
        return (int) clients.stream().filter(c -> c.playing).count();
    }

    public void sendNalUnit(byte[] nal, boolean isKeyFrame, long ptsUs) {
        if (clients.isEmpty()) return;
        long rtpTs = ptsUs * 90L / 1000L;
        int  seq   = seqNum++;
        for (ClientSession c : clients) {
            if (c.playing) c.sendNalUnit(nal, isKeyFrame, rtpTs, seq);
        }
    }

    /** One AAC access unit on the audio track (trackID=2) to every client that SETUP it.
     *  RTP audio clock = the sample rate (not 90kHz), per the SDP rtpmap. */
    public void sendAudioSample(byte[] aac, long ptsUs) {
        if (clients.isEmpty() || aac == null || aac.length == 0) return;
        long rtpTs = ptsUs * audioRate / 1_000_000L;
        for (ClientSession c : clients) {
            if (c.playing) c.sendAudioUnit(aac, rtpTs);
        }
    }

    /** One MISB KLV packet, sent as a single RTP packet on the KLV track (trackID=1) to
     *  every client that SETUP that track — same 90kHz clock convention as the video track,
     *  but its own SSRC/sequence/payload type (97, "smpte336m/90000"). */
    public void sendKlvUnit(byte[] klv, long ptsUs) {
        if (clients.isEmpty()) return;
        long rtpTs = ptsUs * 90L / 1000L;
        for (ClientSession c : clients) {
            if (c.playing) c.sendKlvUnit(klv, rtpTs);
        }
    }

    // ── Client session ────────────────────────────────────────────────────────

    private class ClientSession implements Runnable {

        private final Socket socket;
        private volatile boolean active = true;
        volatile boolean playing = false;

        private DatagramSocket udpSocket;
        private InetAddress    clientAddr;
        private int clientRtpPort;
        private int serverRtpPort;
        private final int sessionId = new Random().nextInt(99999999) + 1;
        /** Non-null when viewers must log in; one nonce per connection. */
        private final RtspDigestAuth auth;
        private boolean authenticated;

        // ── KLV track (trackID=1) — set up only if the client asks for it via SDP's
        // second m-line; players that only SETUP trackID=0 never touch these. ──────
        private DatagramSocket klvUdpSocket;
        private int klvClientRtpPort;
        private int klvServerRtpPort;
        private final int klvSsrc = new Random().nextInt();
        private volatile int klvSeq = 0;

        // ── Audio track (trackID=2) — same opt-in pattern as KLV. ──
        private DatagramSocket audioUdpSocket;
        private int audioClientRtpPort;
        private final int audioSsrc = new Random().nextInt();
        private volatile int audioSeq = 0;

        ClientSession(Socket s) {
            this.socket = s;
            String u = viewerUser;
            this.auth = u.isEmpty() ? null : new RtspDigestAuth(u, viewerPass);
        }

        @Override
        public void run() {
            try {
                clientAddr = socket.getInetAddress();
                socket.setSoTimeout(HANDSHAKE_TIMEOUT_MS);
                InputStream in  = new BufferedInputStream(socket.getInputStream(), 8192);
                PrintWriter out = new PrintWriter(socket.getOutputStream(), true);
                RtspRequest req;
                while (active && (req = RtspRequest.read(in)) != null) {
                    processRequest(req, out);
                }
            } catch (IOException e) {
                if (active) Log.d(TAG, "Client gone: " + e.getMessage());
            } catch (Throwable t) {
                // A malformed request costs this connection only — never the ATAK process.
                Log.w(TAG, "Client dropped after a bad request: " + t);
            } finally {
                cleanup();
            }
        }

        private void processRequest(RtspRequest req, PrintWriter out) {
            String method = req.method;
            String cseq   = req.cseq();
            if (auth != null && !authenticated && !"OPTIONS".equals(method)) {
                if (!auth.verify(method, req.header("Authorization"))) {
                    respond(out, 401, "Unauthorized", cseq, auth.challengeHeader());
                    return;
                }
                authenticated = true;
            }
            switch (method) {
                case "OPTIONS":  handleOptions(out, cseq);  break;
                case "DESCRIBE": handleDescribe(out, cseq); break;
                case "SETUP":
                    handleSetup(out, cseq, RtspRequest.parseTrackId(req.uri),
                            RtspRequest.parseClientPort(req.header("Transport")));
                    break;
                case "PLAY":     handlePlay(out, cseq);     break;
                case "TEARDOWN": handleTeardown(out, cseq); break;
                default:         respond(out, 405, "Method Not Allowed", cseq, ""); break;
            }
        }

        private void handleOptions(PrintWriter out, String cseq) {
            respond(out, 200, "OK", cseq, "Public: OPTIONS, DESCRIBE, SETUP, PLAY, TEARDOWN\r\n");
        }

        private void handleDescribe(PrintWriter out, String cseq) {
            String sdp = buildSdp();
            respond(out, 200, "OK", cseq,
                    "Content-Type: application/sdp\r\n" +
                    "Content-Length: " + sdp.length() + "\r\n", sdp);
        }

        private void handleSetup(PrintWriter out, String cseq, int track, int clientPort) {
            if (track < 0) { respond(out, 404, "Not Found", cseq, ""); return; }
            // Only UDP unicast with a usable client_port is served; anything else (TCP
            // interleaved, a missing or out-of-range port) gets a clean refusal.
            if (clientPort < 0) { respond(out, 461, "Unsupported Transport", cseq, ""); return; }
            int srvPort;
            try {
                // A repeated SETUP replaces the track's socket rather than leaking it.
                if (track == 2) {
                    closeUdp(audioUdpSocket);
                    audioClientRtpPort = clientPort;
                    audioUdpSocket     = new DatagramSocket();
                    srvPort = audioUdpSocket.getLocalPort();
                } else if (track == 1) {
                    closeUdp(klvUdpSocket);
                    klvClientRtpPort = clientPort;
                    klvUdpSocket     = new DatagramSocket();
                    klvServerRtpPort = klvUdpSocket.getLocalPort();
                    srvPort = klvServerRtpPort;
                } else {
                    closeUdp(udpSocket);
                    clientRtpPort = clientPort;
                    udpSocket     = new DatagramSocket();
                    serverRtpPort = udpSocket.getLocalPort();
                    srvPort = serverRtpPort;
                }
            } catch (Exception e) {
                respond(out, 500, "Internal Error", cseq, ""); return;
            }
            respond(out, 200, "OK", cseq,
                    "Transport: RTP/AVP;unicast;client_port=" + clientPort + "-" + (clientPort + 1) +
                    ";server_port=" + srvPort + "-" + (srvPort + 1) + "\r\n" +
                    "Session: " + sessionId + ";timeout=60\r\n");
        }

        private void handlePlay(PrintWriter out, String cseq) {
            if (udpSocket == null) {   // PLAY before a video SETUP: nothing to send to
                respond(out, 455, "Method Not Valid in This State", cseq, "");
                return;
            }
            // Handshake done: a viewer may now sit quietly on the control connection.
            try { socket.setSoTimeout(0); } catch (SocketException ignored) {}
            playing = true;
            if (listener != null) listener.onClientConnected();
            respond(out, 200, "OK", cseq, "Session: " + sessionId + "\r\n");
        }

        private void handleTeardown(PrintWriter out, String cseq) {
            playing = false;
            respond(out, 200, "OK", cseq, "Session: " + sessionId + "\r\n");
            close();
        }

        private void respond(PrintWriter out, int code, String msg, String cseq, String headers) {
            respond(out, code, msg, cseq, headers, "");
        }

        /** {@code headers}: zero or more complete "Name: value\r\n" lines — the blank
         *  line ending the header block is appended HERE, unconditionally. The old
         *  logic skipped it whenever the extra headers already ended in CRLF, so
         *  OPTIONS/SETUP/PLAY responses went out unterminated; ATAK's player happens
         *  to tolerate that, but strict RTSP clients (ffmpeg/ffprobe among them) hang
         *  forever waiting for end-of-headers. */
        private void respond(PrintWriter out, int code, String msg, String cseq,
                             String headers, String body) {
            out.print("RTSP/1.0 " + code + " " + msg + "\r\n" +
                      "CSeq: " + cseq + "\r\n" +
                      "Server: ATAK-ICU/1.0\r\n" +
                      headers +
                      "\r\n" + body);
            out.flush();
        }

        private String buildSdp() {
            String spsB64 = (sps != null) ? Base64.encodeToString(strip(sps), Base64.NO_WRAP) : "";
            String ppsB64 = (pps != null) ? Base64.encodeToString(strip(pps), Base64.NO_WRAP) : "";
            String base =
                   "v=0\r\n" +
                   "o=- 0 0 IN IP4 0.0.0.0\r\n" +
                   "s=ATAK-ICU\r\n" +
                   "c=IN IP4 0.0.0.0\r\n" +
                   "t=0 0\r\n" +
                   "a=control:*\r\n" +
                   "m=video 0 RTP/AVP 96\r\n" +
                   "a=rtpmap:96 H264/90000\r\n" +
                   "a=fmtp:96 profile-level-id=42A01E;packetization-mode=1;" +
                   "sprop-parameter-sets=" + spsB64 + "," + ppsB64 + "\r\n" +
                   "a=control:trackID=0\r\n" +
                   "m=application 0 RTP/AVP 97\r\n" +
                   "a=rtpmap:97 smpte336m/90000\r\n" +
                   "a=control:trackID=1\r\n";
            // AAC audio (RFC 3640 mpeg4-generic), only once the AudioSpecificConfig
            // exists (mic audio on). Appended after KLV so video=0/KLV=1 never move.
            byte[] asc = audioAsc;
            if (asc != null && asc.length > 0) {
                base += "m=audio 0 RTP/AVP 98\r\n" +
                        "a=rtpmap:98 mpeg4-generic/" + audioRate + "/" + audioChannels + "\r\n" +
                        "a=fmtp:98 streamtype=5;profile-level-id=1;mode=AAC-hbr;" +
                        "sizelength=13;indexlength=3;indexdeltalength=3;config=" + hex(asc) + "\r\n" +
                        "a=control:trackID=2\r\n";
            }
            return base;
        }

        private String hex(byte[] d) {
            StringBuilder sb = new StringBuilder(d.length * 2);
            for (byte b : d) sb.append(String.format("%02X", b));
            return sb.toString();
        }

        // ── RTP ───────────────────────────────────────────────────────────────

        void sendNalUnit(byte[] nal, boolean isKeyFrame, long rtpTs, int seq) {
            if (udpSocket == null || !active) return;
            if (isKeyFrame && sps != null) sendRtp(sps, false, rtpTs, seq);
            if (isKeyFrame && pps != null) sendRtp(pps, false, rtpTs, seq);
            sendRtp(nal, true, rtpTs, seq);
        }

        private void sendRtp(byte[] data, boolean marker, long rtpTs, int seq) {
            int off = scLen(data);
            int len = data.length - off;
            if (len <= 0) return;
            if (len <= 1400) {
                sendUdp(buildRtpPacket(data, off, len, seq, rtpTs, marker, (byte) 96, ssrc));
            } else {
                fuA(data, off, len, rtpTs, seq, marker);
            }
        }

        /** One MISB KLV packet on the KLV track — always fits in a single RTP packet
         *  (ST 0601 telemetry sets are well under the ~1400B split threshold), so no
         *  FU-A fragmentation is needed the way large H.264 NALs require. */
        void sendKlvUnit(byte[] klv, long rtpTs) {
            if (klvUdpSocket == null || !active) return;
            int seq = klvSeq++;
            byte[] p = buildRtpPacket(klv, 0, klv.length, seq, rtpTs, true, (byte) 97, klvSsrc);
            try { klvUdpSocket.send(new DatagramPacket(p, p.length, clientAddr, klvClientRtpPort)); }
            catch (IOException | RuntimeException e) { Log.w(TAG, "KLV UDP: " + e.getMessage()); }
        }

        /** One AAC access unit as an RFC 3640 (AAC-hbr) RTP packet on the audio track —
         *  AU-headers-length (16 bits) + one AU-header (13-bit size, 3-bit index=0),
         *  mirroring RtspPusher.sendAudioSample. An AAC frame always fits one packet. */
        void sendAudioUnit(byte[] aac, long rtpTs) {
            if (audioUdpSocket == null || !active) return;
            byte[] payload = new byte[4 + aac.length];
            payload[0] = 0x00; payload[1] = 0x10;               // AU-headers-length = 16 bits
            int hdr = (aac.length & 0x1FFF) << 3;               // size<<3 | index(0)
            payload[2] = (byte) (hdr >> 8); payload[3] = (byte) hdr;
            System.arraycopy(aac, 0, payload, 4, aac.length);
            int seq = audioSeq++;
            byte[] p = buildRtpPacket(payload, 0, payload.length, seq, rtpTs, true, (byte) 98, audioSsrc);
            try { audioUdpSocket.send(new DatagramPacket(p, p.length, clientAddr, audioClientRtpPort)); }
            catch (IOException | RuntimeException e) { Log.w(TAG, "audio UDP: " + e.getMessage()); }
        }

        private void fuA(byte[] d, int off, int len, long ts, int seq, boolean lastMark) {
            byte nalType = (byte) (d[off] & 0x1F);
            byte fuInd   = (byte) ((d[off] & 0xE0) | 28);
            int  pos     = off + 1;
            boolean first = true;
            while (pos < off + len) {
                int  chunk = Math.min(off + len - pos, 1398);
                boolean last = (pos + chunk >= off + len);
                byte fuHdr = nalType;
                if (first) fuHdr |= 0x80;
                if (last)  fuHdr |= 0x40;
                byte[] payload = new byte[2 + chunk];
                payload[0] = fuInd; payload[1] = fuHdr;
                System.arraycopy(d, pos, payload, 2, chunk);
                sendUdp(buildRtpPacket(payload, 0, payload.length, seq, ts, last && lastMark, (byte) 96, ssrc));
                first = false; pos += chunk;
            }
        }

        private byte[] buildRtpPacket(byte[] d, int off, int len, int seq, long ts, boolean marker,
                byte payloadType, int packetSsrc) {
            byte[] p = new byte[12 + len];
            p[0]  = (byte) 0x80;
            p[1]  = (byte) ((marker ? 0x80 : 0) | payloadType);
            p[2]  = (byte) (seq >> 8);    p[3]  = (byte) (seq & 0xFF);
            p[4]  = (byte) (ts  >> 24);   p[5]  = (byte) (ts  >> 16);
            p[6]  = (byte) (ts  >>  8);   p[7]  = (byte) (ts  & 0xFF);
            p[8]  = (byte) (packetSsrc >> 24);  p[9]  = (byte) (packetSsrc >> 16);
            p[10] = (byte) (packetSsrc >>  8);  p[11] = (byte) (packetSsrc & 0xFF);
            System.arraycopy(d, off, p, 12, len);
            return p;
        }

        private void sendUdp(byte[] data) {
            // These run on the transport's sender thread: an exception escaping here would
            // stop the stream for every viewer, so any per-client failure stays per-client.
            try { udpSocket.send(new DatagramPacket(data, data.length, clientAddr, clientRtpPort)); }
            catch (IOException | RuntimeException e) { Log.w(TAG, "UDP: " + e.getMessage()); }
        }

        private byte[] strip(byte[] d) {
            int off = scLen(d);
            return Arrays.copyOfRange(d, off, d.length);
        }

        private int scLen(byte[] d) {
            if (d.length > 4 && d[0] == 0 && d[1] == 0 && d[2] == 0 && d[3] == 1) return 4;
            if (d.length > 3 && d[0] == 0 && d[1] == 0 && d[2] == 1) return 3;
            return 0;
        }

        private void closeUdp(DatagramSocket d) {
            if (d != null) d.close();
        }

        void close() {
            active = false; playing = false;
            if (listener != null) listener.onClientDisconnected();
            try { if (socket         != null) socket.close();         } catch (IOException ignored) {}
            try { if (udpSocket      != null) udpSocket.close();      } catch (Exception  ignored) {}
            try { if (klvUdpSocket   != null) klvUdpSocket.close();   } catch (Exception  ignored) {}
            try { if (audioUdpSocket != null) audioUdpSocket.close(); } catch (Exception  ignored) {}
            clients.remove(this);
        }

        void cleanup() { close(); }
    }
}
