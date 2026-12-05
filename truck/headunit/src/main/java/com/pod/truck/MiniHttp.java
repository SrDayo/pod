package com.pod.truck;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.Charset;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** A tiny HTTP server: just enough to receive short JSON messages. */
final class MiniHttp {
    interface Handler { Response handle(Request r); }

    static final class Request {
        String method = "", path = "", body = "";
        final Map<String, String> headers = new HashMap<>();
        String header(String name) { String v = headers.get(name.toLowerCase(Locale.US)); return v == null ? "" : v.trim(); }
    }

    static final class Response {
        final int code; final String body;
        Response(int code, String body) { this.code = code; this.body = body; }
    }

    private static final Charset LATIN1 = Charset.forName("ISO-8859-1"), UTF8 = Charset.forName("UTF-8");
    private static final int MAX_BODY = 16 * 1024;

    private final ExecutorService pool = Executors.newFixedThreadPool(3);
    private volatile ServerSocket server;
    private volatile boolean running;

    void start(int port, final Handler handler) throws IOException {
        ServerSocket ss = new ServerSocket();
        ss.setReuseAddress(true);
        ss.bind(new InetSocketAddress(port));
        server = ss;
        running = true;
        Thread t = new Thread(new Runnable() {
            @Override public void run() {
                while (running) {
                    try {
                        final Socket s = server.accept();
                        pool.execute(new Runnable() { @Override public void run() { serve(s, handler); } });
                    } catch (IOException e) {
                        if (!running) break;
                    }
                }
            }
        }, "pod-http");
        t.setDaemon(true);
        t.start();
    }

    void stop() {
        running = false;
        try { if (server != null) server.close(); } catch (IOException ignored) { }
        pool.shutdownNow();
    }

    private static String readLine(InputStream in) throws IOException {
        ByteArrayOutputStream b = new ByteArrayOutputStream();
        int c;
        while ((c = in.read()) != -1 && c != '\n') { if (c != '\r') b.write(c); if (b.size() > 8192) throw new IOException("line too long"); }
        if (c == -1 && b.size() == 0) return null;
        return new String(b.toByteArray(), LATIN1);
    }

    private void serve(Socket s, Handler handler) {
        try {
            s.setSoTimeout(15000);
            InputStream in = s.getInputStream();
            Request r = new Request();
            String first = readLine(in);
            if (first == null) return;
            String[] parts = first.split(" ");
            if (parts.length < 2) return;
            r.method = parts[0].toUpperCase(Locale.US);
            r.path = parts[1];
            String line;
            while ((line = readLine(in)) != null && line.length() > 0) {
                int i = line.indexOf(':');
                if (i > 0) r.headers.put(line.substring(0, i).trim().toLowerCase(Locale.US), line.substring(i + 1).trim());
            }
            int len = 0;
            try { len = Integer.parseInt(r.header("content-length")); } catch (NumberFormatException ignored) { }
            if (len > MAX_BODY) { write(s, new Response(413, "{\"error\":\"too big\"}")); return; }
            byte[] body = new byte[Math.max(0, len)];
            int got = 0;
            while (got < len) { int n = in.read(body, got, len - got); if (n < 0) break; got += n; }
            r.body = new String(body, 0, got, UTF8);
            Response resp;
            try { resp = handler.handle(r); } catch (Exception e) { resp = new Response(500, "{\"error\":\"server error\"}"); }
            write(s, resp);
        } catch (IOException ignored) {
        } finally {
            try { s.close(); } catch (IOException ignored) { }
        }
    }

    private static void write(Socket s, Response resp) throws IOException {
        byte[] body = resp.body.getBytes(UTF8);
        String head = "HTTP/1.1 " + resp.code + " " + (resp.code < 300 ? "OK" : "Error") + "\r\n"
            + "Content-Type: application/json; charset=utf-8\r\nContent-Length: " + body.length + "\r\nConnection: close\r\n\r\n";
        OutputStream out = s.getOutputStream();
        out.write(head.getBytes(LATIN1));
        out.write(body);
        out.flush();
    }
}
