package com.atakmap.android.icu.serve.rtmp;

import java.io.ByteArrayOutputStream;
import java.io.Closeable;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;

/** A one-file RTMP server that answers a publish in a chosen way. Local connections only. */
public final class FakeRtmpServer implements Closeable {

    public enum Mode {
        /** Takes the connection and never sends a byte. */ SILENT,
        /** Refuses the RTMP connect with an _error. */ REFUSE_CONNECT,
        /** Refuses the publish with a full onStatus object. */ REFUSE_PUBLISH,
        /** Refuses the publish with an onStatus that is only a code. */ REFUSE_PUBLISH_CODE_ONLY,
        /** Hangs up instead of answering the publish. */ HANG_UP,
        /** Never answers the publish, but keeps the connection. */ NO_REPLY,
        /** Accepts, then hangs up at once. */ ACCEPT_THEN_DROP,
        /** Accepts and reads. */ ACCEPT
    }

    public final AtomicInteger connections = new AtomicInteger();
    public volatile Mode mode;
    /** Bytes received after the publish was accepted. */
    public final AtomicInteger mediaBytes = new AtomicInteger();

    private final ServerSocket listener;
    private final List<Socket> open = new CopyOnWriteArrayList<>();

    public FakeRtmpServer(Mode mode) throws IOException {
        this.mode = mode;
        listener = new ServerSocket(0, 50, InetAddress.getByName("127.0.0.1"));
        Thread t = new Thread(() -> {
            try {
                while (true) {
                    Socket s = listener.accept();
                    open.add(s);
                    connections.incrementAndGet();
                    Thread c = new Thread(() -> serve(s));
                    c.setDaemon(true);
                    c.start();
                }
            } catch (IOException closed) { /* test over */ }
        });
        t.setDaemon(true);
        t.start();
    }

    public int port() { return listener.getLocalPort(); }

    /** True once the client has closed every connection it made. */
    public boolean allClosedByClient() {
        for (Socket s : open) if (!s.isClosed()) return false;
        return true;
    }

    @Override public void close() throws IOException {
        listener.close();
        for (Socket s : open) s.close();
    }

    private void serve(Socket s) {
        try {
            Mode m = mode;
            DataInputStream in = new DataInputStream(s.getInputStream());
            DataOutputStream out = new DataOutputStream(s.getOutputStream());
            if (m != Mode.SILENT) {
                in.readFully(new byte[1537]);
                out.writeByte(3);
                out.write(new byte[3072]);
                in.readFully(new byte[1536]);
                waitFor(in, "connect");
                if (m == Mode.REFUSE_CONNECT) {
                    send(out, "_error", 1, info("error", "NetConnection.Connect.Rejected", "wrong app"));
                } else {
                    send(out, "_result", 1, info("status", "NetConnection.Connect.Success", "ok"));
                    waitFor(in, "createStream");
                    send(out, "_result", 2, 1);
                    waitFor(in, "publish");
                    switch (m) {
                        case REFUSE_PUBLISH:
                            send(out, "onStatus", 0, info("error", "NetStream.Publish.BadName",
                                    "already\npublishing"));
                            break;
                        case REFUSE_PUBLISH_CODE_ONLY:
                            send(out, "onStatus", 0, "NetStream.Publish.BadName");
                            return;
                        case HANG_UP:
                            return;
                        case ACCEPT:
                        case ACCEPT_THEN_DROP:
                            send(out, "onStatus", 0, info("status", "NetStream.Publish.Start", "go"));
                            if (m == Mode.ACCEPT_THEN_DROP) return;
                            break;
                        default:
                    }
                }
            }
            byte[] buf = new byte[4096];
            for (int n; (n = in.read(buf)) >= 0; ) if (m == Mode.ACCEPT) mediaBytes.addAndGet(n);
        } catch (IOException ignored) {
            // the client hung up
        } finally {
            try { s.close(); } catch (IOException ignored) {}
        }
    }

    private static void waitFor(InputStream in, String word) throws IOException {
        StringBuilder seen = new StringBuilder();
        while (seen.indexOf(word) < 0) {
            int b = in.read();
            if (b < 0) throw new IOException("client hung up");
            seen.append((char) b);
        }
    }

    private static Map<String, Object> info(String level, String code, String description) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("level", level);
        m.put("code", code);
        m.put("description", description);
        return m;
    }

    @SuppressWarnings("unchecked")
    private static void send(DataOutputStream out, String cmd, int txn, Object last) throws IOException {
        byte[] p = Amf0.bytes(o -> {
            Amf0.writeString(o, cmd);
            Amf0.writeNumber(o, txn);
            Amf0.writeNull(o);
            if (last instanceof Map) Amf0.writeObject(o, (Map<String, Object>) last);
            else if (last instanceof String) Amf0.writeString(o, (String) last);
            else Amf0.writeNumber(o, ((Number) last).doubleValue());
        });
        ByteArrayOutputStream msg = new ByteArrayOutputStream();
        msg.write(3);                                      // full header, chunk stream 3
        msg.write(new byte[] {0, 0, 0, 0, (byte) (p.length >> 8), (byte) p.length, 20, 0, 0, 0, 0});
        for (int i = 0; i < p.length; i += 128) {          // 128 is the default chunk size
            if (i > 0) msg.write(0xC3);
            msg.write(p, i, Math.min(128, p.length - i));
        }
        out.write(msg.toByteArray());
        out.flush();
    }
}
