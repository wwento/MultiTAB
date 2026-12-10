package net.wwnpq.multitab.net;

import static net.wwnpq.multitab.test.LocalNetwork.*;

import static org.junit.jupiter.api.Assertions.*;

import io.netty.channel.nio.NioEventLoopGroup;

import net.wwnpq.multitab.proxy.ProxyProfile;
import net.wwnpq.multitab.proxy.ProxyProtocol;
import net.wwnpq.multitab.test.LocalNetwork.Peer;

import org.junit.jupiter.api.*;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.*;

import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

import javax.net.ssl.*;

class WebRelayE2ETest {
    static final NioEventLoopGroup loops = new NioEventLoopGroup(2);

    @AfterAll
    static void stop() {
        loops.shutdownGracefully(0, 2, TimeUnit.SECONDS).syncUninterruptibly();
    }

    static ProxyProfile profile(String type, int port) {
        return new ProxyProfile(
                UUID.randomUUID().toString(),
                "Test",
                ProxyProtocol.valueOf(type),
                "127.0.0.1",
                port,
                "alex",
                type.equals("SOCKS4A") ? "" : "secret");
    }

    static void http(Socket client, boolean secure) throws Exception {
        if (secure) {
            try (var ssl =
                    (SSLSocket)
                            testTls()
                                    .getSocketFactory()
                                    .createSocket(client, "localhost", client.getPort(), false)) {
                ssl.setUseClientMode(false);
                ssl.startHandshake();
                http(ssl, false);
            }
            return;
        }
        var reader =
                new BufferedReader(
                        new InputStreamReader(
                                client.getInputStream(), StandardCharsets.ISO_8859_1));
        assertEquals("GET /pack?q=1 HTTP/1.1", reader.readLine());
        String header;
        while ((header = reader.readLine()) != null && !header.isEmpty())
            assertFalse(header.toLowerCase().startsWith("proxy-"));
        client.getOutputStream()
                .write(
                        "HTTP/1.1 200 OK\r\nContent-Length: 4\r\nConnection: close\r\n\r\npack"
                                .getBytes(StandardCharsets.US_ASCII));
    }

    @ParameterizedTest
    @CsvSource({
        "SOCKS5,true",
        "SOCKS5,false",
        "SOCKS4A,true",
        "SOCKS4A,false",
        "HTTP,true",
        "HTTP,false",
        "HTTPS,true",
        "HTTPS,false"
    })
    void fullDownload(String proto, boolean secure) throws Exception {
        SSLContext old = SSLContext.getDefault(), trusted = testTls();
        try (var origin = new Peer(s -> http(s, secure));
                var gateway =
                        new Peer(
                                s ->
                                        proxy(
                                                s,
                                                proto,
                                                origin.port(),
                                                VHOST,
                                                secure ? 443 : 80,
                                                true,
                                                false));
                var relay = new WebRelay(profile(proto, gateway.port()), loops)) {
            if (proto.equals("HTTPS")) SSLContext.setDefault(trusted);
            var connection =
                    (HttpURLConnection)
                            URI.create((secure ? "https" : "http") + "://" + VHOST + "/pack?q=1")
                                    .toURL()
                                    .openConnection(relay.proxy());
            if (connection instanceof HttpsURLConnection https)
                https.setSSLSocketFactory(trusted.getSocketFactory());
            connection.setReadTimeout(6000);
            connection.setConnectTimeout(6000);
            try (var in = connection.getInputStream()) {
                assertEquals("pack", new String(in.readAllBytes(), StandardCharsets.US_ASCII));
            } finally {
                connection.disconnect();
            }
            origin.await();
            gateway.await();
        } finally {
            SSLContext.setDefault(old);
        }
    }

    @Test
    void javaSocketUsesSameUpstream() throws Exception {
        try (var origin =
                        new Peer(
                                s -> {
                                    assertEquals(42, s.getInputStream().read());
                                    s.getOutputStream().write(43);
                                });
                var gateway =
                        new Peer(s -> proxy(s, "SOCKS5", origin.port(), VHOST, 2345, true, false));
                var relay = new WebRelay(profile("SOCKS5", gateway.port()), loops);
                var socket = new Socket(relay.socketProxy())) {
            socket.connect(InetSocketAddress.createUnresolved(VHOST, 2345), 5000);
            socket.setSoTimeout(5000);
            socket.getOutputStream().write(42);
            assertEquals(43, socket.getInputStream().read());
        }
    }

    @Test
    void retiredBatchCannotUseDirectOrigin() throws Exception {
        try (var target = new ServerSocket(0, 1, InetAddress.getLoopbackAddress())) {
            var relay = new WebRelay(profile("HTTP", 1), loops);
            var captured = relay.proxy();
            relay.close();
            var conn =
                    URI.create("http://127.0.0.1:" + target.getLocalPort() + "/")
                            .toURL()
                            .openConnection(captured);
            assertThrows(IOException.class, conn::getInputStream);
            target.setSoTimeout(150);
            assertThrows(SocketTimeoutException.class, target::accept);
        }
    }
}
