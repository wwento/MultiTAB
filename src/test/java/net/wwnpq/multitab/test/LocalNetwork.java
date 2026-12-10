package net.wwnpq.multitab.test;

import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.*;

public final class LocalNetwork {
    public static final String VHOST = "friends.invalid";
    public static final String STATUS =
            "{\"version\":{\"name\":\"26.3\",\"protocol\":123},\"players\":{\"max\":20,\"online\":3},\"description\":\"Test"
                + " MOTD\"}";

    public interface Serve {
        void accept(Socket client) throws Exception;
    }

    public static final class Peer implements AutoCloseable {
        final ServerSocket listener;
        public final CompletableFuture<Void> done = new CompletableFuture<>();

        public Peer(Serve work) throws IOException {
            this(1, work);
        }

        public Peer(int count, Serve work) throws IOException {
            listener = new ServerSocket(0, 8, InetAddress.getByName("127.0.0.1"));
            Thread.startVirtualThread(
                    () -> {
                        try {
                            for (int i = 0; i < count; i++)
                                try (Socket client = listener.accept()) {
                                    client.setSoTimeout(6000);
                                    work.accept(client);
                                }
                            done.complete(null);
                        } catch (Throwable t) {
                            done.completeExceptionally(t);
                        }
                    });
        }

        public int port() {
            return listener.getLocalPort();
        }

        public void await() throws Exception {
            done.get(7, TimeUnit.SECONDS);
        }

        @Override
        public void close() throws IOException {
            listener.close();
        }
    }

    public static void require(boolean value, String name) throws IOException {
        if (!value) throw new IOException(name);
    }

    public static int varint(DataInputStream in) throws IOException {
        int n = 0;
        for (int i = 0; i < 5; i++) {
            int b = in.readUnsignedByte();
            n |= (b & 127) << (7 * i);
            if (b < 128) return n;
        }
        throw new IOException("invalid varint");
    }

    public static void varint(OutputStream out, int n) throws IOException {
        while ((n & ~127) != 0) {
            out.write((n & 127) | 128);
            n >>>= 7;
        }
        out.write(n);
    }

    public static DataInputStream packet(DataInputStream in) throws IOException {
        int len = varint(in);
        require(len >= 0 && len < 200000, "packet length");
        byte[] bytes = new byte[len];
        in.readFully(bytes);
        return new DataInputStream(new ByteArrayInputStream(bytes));
    }

    public static String utf(DataInputStream in) throws IOException {
        return new String(in.readNBytes(varint(in)), StandardCharsets.UTF_8);
    }

    public static void packet(OutputStream out, byte[] data) throws IOException {
        varint(out, data.length);
        out.write(data);
        out.flush();
    }

    public static void handshake(DataInputStream in, String expectedHost, int port, int intent)
            throws IOException {
        var p = packet(in);
        require(varint(p) == 0, "handshake id");
        varint(p);
        String host = utf(p);
        require(host.split("\\x00", -1)[0].equals(expectedHost), "virtual host: " + host);
        require(p.readUnsignedShort() == port, "virtual port");
        require(varint(p) == intent, "handshake intent");
    }

    public static void serveStatus(Socket client, String host, int virtualPort, String mode)
            throws Exception {
        serveStatus(client, host, virtualPort, mode, 123);
    }

    public static void serveStatus(
            Socket client, String host, int virtualPort, String mode, int protocol)
            throws Exception {
        var in = new DataInputStream(client.getInputStream());
        var out = client.getOutputStream();
        if (mode.equals("plain")) {
            var hello = packet(in);
            require(varint(hello) == 0, "handshake id");
            varint(hello);
            require(
                    utf(hello).equals(host)
                            && hello.readUnsignedShort() == virtualPort
                            && varint(hello) == 1,
                    "plain status handshake");
        } else handshake(in, host, virtualPort, 1);
        require(varint(packet(in)) == 0, "status request");
        if (mode.equals("eof")) return;
        if (mode.equals("timeout")) {
            while (in.read() != -1) {}
            return;
        }
        var body = new ByteArrayOutputStream();
        body.write(0);
        String status = STATUS.replace("\"protocol\":123", "\"protocol\":" + protocol);
        if (mode.equals("icon")) {
            var png = new ByteArrayOutputStream();
            javax.imageio.ImageIO.write(
                    new java.awt.image.BufferedImage(
                            64, 64, java.awt.image.BufferedImage.TYPE_INT_ARGB),
                    "png",
                    png);
            status =
                    status.substring(0, status.length() - 1)
                            + ",\"favicon\":\"data:image/png;base64,"
                            + Base64.getEncoder().encodeToString(png.toByteArray())
                            + "\"}";
        }
        byte[] json = status.getBytes(StandardCharsets.UTF_8);
        varint(body, json.length);
        body.write(json);
        packet(out, body.toByteArray());
        var ping = packet(in);
        require(varint(ping) == 1, "ping id");
        long nonce = ping.readLong();
        body.reset();
        body.write(1);
        new DataOutputStream(body).writeLong(mode.equals("badpong") ? nonce + 1 : nonce);
        packet(out, body.toByteArray());
    }

    public static javax.net.ssl.SSLContext testTls() throws Exception {
        var store = java.security.KeyStore.getInstance("PKCS12");
        char[] pass = "changeit".toCharArray();
        try (var file = LocalNetwork.class.getResourceAsStream("/local-proxy-test.p12")) {
            store.load(Objects.requireNonNull(file), pass);
        }
        var keys =
                javax.net.ssl.KeyManagerFactory.getInstance(
                        javax.net.ssl.KeyManagerFactory.getDefaultAlgorithm());
        keys.init(store, pass);
        var trust =
                javax.net.ssl.TrustManagerFactory.getInstance(
                        javax.net.ssl.TrustManagerFactory.getDefaultAlgorithm());
        trust.init(store);
        var ctx = javax.net.ssl.SSLContext.getInstance("TLS");
        ctx.init(keys.getKeyManagers(), trust.getTrustManagers(), null);
        return ctx;
    }

    public static void proxy(
            Socket client,
            String proto,
            int upstream,
            String host,
            int port,
            boolean auth,
            boolean reject)
            throws Exception {
        if (proto.equals("HTTPS")) {
            try (var ssl =
                    (javax.net.ssl.SSLSocket)
                            testTls()
                                    .getSocketFactory()
                                    .createSocket(client, "localhost", client.getPort(), false)) {
                ssl.setUseClientMode(false);
                ssl.startHandshake();
                proxy(ssl, "HTTP", upstream, host, port, auth, reject);
            }
            return;
        }
        var in = new DataInputStream(client.getInputStream());
        var out = client.getOutputStream();
        switch (proto) {
            case "HTTP" -> {
                String line = line(in);
                require(
                        line.equals("CONNECT " + host + ":" + port + " HTTP/1.1"),
                        "CONNECT target: " + line);
                String header;
                boolean credentials = false;
                while (!(header = line(in)).isEmpty())
                    if (header.toLowerCase(Locale.ROOT).startsWith("proxy-authorization:"))
                        credentials =
                                header.endsWith(
                                        Base64.getEncoder()
                                                .encodeToString(
                                                        "alex:secret"
                                                                .getBytes(StandardCharsets.UTF_8)));
                require(credentials == auth, "HTTP credentials");
                out.write(
                        (reject
                                        ? "HTTP/1.1 403 Forbidden\r\nContent-Length: 0\r\n\r\n"
                                        : "HTTP/1.1 200 OK\r\n\r\n")
                                .getBytes(StandardCharsets.US_ASCII));
            }
            case "SOCKS4A" -> {
                require(in.readUnsignedByte() == 4 && in.readUnsignedByte() == 1, "SOCKS4 connect");
                require(in.readUnsignedShort() == port && in.readInt() == 1, "SOCKS4a target");
                require(zero(in).equals(auth ? "alex" : ""), "SOCKS4 user");
                require(zero(in).equals(host), "SOCKS4 remote DNS");
                out.write(new byte[] {0, (byte) (reject ? 91 : 90), 0, 0, 0, 0, 0, 0});
            }
            case "SOCKS5" -> {
                require(in.readUnsignedByte() == 5, "SOCKS5 greeting");
                byte[] methods = in.readNBytes(in.readUnsignedByte());
                int method = auth ? 2 : 0;
                boolean offered = false;
                for (byte b : methods) if (b == method) offered = true;
                require(offered, "SOCKS5 method");
                out.write(new byte[] {5, (byte) method});
                out.flush();
                if (auth) {
                    require(in.readUnsignedByte() == 1, "password version");
                    require(
                            shortText(in).equals("alex") && shortText(in).equals("secret"),
                            "SOCKS5 credentials");
                    out.write(new byte[] {1, 0});
                    out.flush();
                }
                require(in.readInt() == 0x05010003, "SOCKS5 remote DNS");
                require(
                        shortText(in).equals(host) && in.readUnsignedShort() == port,
                        "SOCKS5 target");
                out.write(new byte[] {5, (byte) (reject ? 2 : 0), 0, 1, 127, 0, 0, 1, 0, 1});
            }
            default -> throw new IOException("unexpected protocol");
        }
        out.flush();
        if (reject) return;
        try (Socket server = new Socket(Proxy.NO_PROXY)) {
            server.connect(new InetSocketAddress("127.0.0.1", upstream));
            Thread pump =
                    Thread.startVirtualThread(
                            () -> {
                                try {
                                    in.transferTo(server.getOutputStream());
                                    server.shutdownOutput();
                                } catch (IOException ignored) {
                                }
                            });
            server.getInputStream().transferTo(out);
            try {
                client.shutdownOutput();
            } catch (SocketException alreadyClosed) {
            }
            pump.join(1500);
        }
    }

    static String line(DataInputStream in) throws IOException {
        var b = new ByteArrayOutputStream();
        while (b.size() < 4096) {
            int c = in.readUnsignedByte();
            if (c == 10) return b.toString(StandardCharsets.US_ASCII).stripTrailing();
            b.write(c);
        }
        throw new IOException("line length");
    }

    static String zero(DataInputStream in) throws IOException {
        var b = new ByteArrayOutputStream();
        while (b.size() < 256) {
            int c = in.readUnsignedByte();
            if (c == 0) return b.toString(StandardCharsets.UTF_8);
            b.write(c);
        }
        throw new IOException("string length");
    }

    static String shortText(DataInputStream in) throws IOException {
        return new String(in.readNBytes(in.readUnsignedByte()), StandardCharsets.UTF_8);
    }
}
