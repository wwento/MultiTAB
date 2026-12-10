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
import java.security.KeyStore;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

import javax.net.ssl.*;

class ProxyCheckE2ETest {
    static final URI ENDPOINT = URI.create("https://friends.invalid/cdn-cgi/trace");
    static final NioEventLoopGroup loops = new NioEventLoopGroup(2);
    static SSLContext tls;

    @BeforeAll
    static void loadCertificate() throws Exception {
        var store = KeyStore.getInstance("PKCS12");
        var pass = "changeit".toCharArray();
        try (var file = ProxyCheckE2ETest.class.getResourceAsStream("/probe-test.p12")) {
            store.load(java.util.Objects.requireNonNull(file, "probe-test.p12"), pass);
        }
        var keys = KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm());
        keys.init(store, pass);
        var trust = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm());
        trust.init(store);
        tls = SSLContext.getInstance("TLS");
        tls.init(keys.getKeyManagers(), trust.getTrustManagers(), null);
    }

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

    static void trace(Socket socket, String body, int status) throws Exception {
        try (var ssl =
                (SSLSocket)
                        tls.getSocketFactory()
                                .createSocket(socket, "127.0.0.1", socket.getPort(), false)) {
            ssl.setUseClientMode(false);
            ssl.startHandshake();
            var reader =
                    new BufferedReader(
                            new InputStreamReader(ssl.getInputStream(), StandardCharsets.US_ASCII));
            assertEquals("GET /cdn-cgi/trace HTTP/1.1", reader.readLine());
            String line;
            while ((line = reader.readLine()) != null && !line.isEmpty())
                assertFalse(line.toLowerCase().contains("authorization"));
            byte[] data = body.getBytes(StandardCharsets.US_ASCII);
            var out = ssl.getOutputStream();
            out.write(
                    ("HTTP/1.1 "
                                    + status
                                    + " Result\r\nContent-Length: "
                                    + data.length
                                    + "\r\nConnection: close\r\n\r\n")
                            .getBytes(StandardCharsets.US_ASCII));
            out.write(data);
            out.flush();
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"HTTP", "SOCKS4A", "SOCKS5"})
    void authenticatedTunnelReturnsExitCountryAndLatency(String type) throws Exception {
        try (var target = new Peer(s -> trace(s, "ip=192.0.2.1\nloc=NL\n", 200));
                var gateway =
                        new Peer(s -> proxy(s, type, target.port(), VHOST, 443, true, false))) {
            var r = ProxyCheck.check(profile(type, gateway.port()), loops, ENDPOINT, tls, 5000);
            assertEquals(NetworkIssue.OK, r.issue());
            assertEquals("NL", r.country());
            assertTrue(r.tcpMillis() >= 0);
            target.await();
            gateway.await();
        }
    }

    @ParameterizedTest
    @CsvSource({
        "'ip=192.0.2.1',200,OK",
        "'loc=FR',200,OK",
        "'ip=192.0.2.1',503,OK",
        "'Forbidden',403,OK"
    })
    void verifiedConnectionSurvivesUnavailableGeolocation(
            String body, int http, NetworkIssue expected) throws Exception {
        try (var target = new Peer(s -> trace(s, body, http));
                var gateway =
                        new Peer(s -> proxy(s, "SOCKS5", target.port(), VHOST, 443, true, false))) {
            var r = ProxyCheck.check(profile("SOCKS5", gateway.port()), loops, ENDPOINT, tls, 4500);
            assertEquals(expected, r.issue());
            assertEquals("", r.country());
            target.await();
        }
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void httpsProxyAndDestinationHaveIndependentTlsSessions(boolean trustDestination)
            throws Exception {
        SSLContext systemTls = SSLContext.getDefault();
        SSLContext proxyTls = testTls();
        try (var target = new Peer(socket -> trace(socket, "ip=192.0.2.1\nloc=NL\n", 200));
                var gateway =
                        new Peer(
                                socket ->
                                        proxy(
                                                socket,
                                                "HTTPS",
                                                target.port(),
                                                VHOST,
                                                443,
                                                true,
                                                false))) {
            SSLContext.setDefault(proxyTls);
            SSLContext destinationTls = trustDestination ? tls : proxyTls;
            var result =
                    ProxyCheck.check(
                            profile("HTTPS", gateway.port()),
                            loops,
                            ENDPOINT,
                            destinationTls,
                            5000);
            if (trustDestination) {
                assertEquals(NetworkIssue.OK, result.issue());
                assertEquals("NL", result.country());
                assertTrue(result.tcpMillis() >= 0);
                target.await();
                gateway.await();
            } else {
                assertEquals(NetworkIssue.SERVICE, result.issue());
                assertEquals("", result.country());
            }
        } finally {
            SSLContext.setDefault(systemTls);
        }
    }

    @Test
    void rejectsUntrustedCertificate() throws Exception {
        try (var target = new Peer(s -> trace(s, "ip=192.0.2.1\nloc=NL", 200));
                var gateway =
                        new Peer(s -> proxy(s, "HTTP", target.port(), VHOST, 443, true, false))) {
            var r =
                    ProxyCheck.check(
                            profile("HTTP", gateway.port()),
                            loops,
                            ENDPOINT,
                            SSLContext.getDefault(),
                            4500);
            assertEquals(NetworkIssue.SERVICE, r.issue());
            assertEquals("", r.country());
        }
    }

    @Test
    void silentProxyShowsHandshakeTimeoutAndTcpTime() throws Exception {
        try (var gateway =
                new Peer(s -> s.getInputStream().transferTo(OutputStream.nullOutputStream()))) {
            var r = ProxyCheck.check(profile("SOCKS5", gateway.port()), loops, ENDPOINT, tls, 550);
            assertEquals(NetworkIssue.PROXY_TIMEOUT, r.issue());
            assertTrue(r.tcpMillis() >= 0);
            gateway.await();
        }
    }

    @Test
    void rejectedPasswordIsExplicit() throws Exception {
        try (var gateway =
                new Peer(
                        s -> {
                            var input = new DataInputStream(s.getInputStream());
                            var out = s.getOutputStream();
                            assertEquals(5, input.readUnsignedByte());
                            input.readNBytes(input.readUnsignedByte());
                            out.write(new byte[] {5, 2});
                            out.flush();
                            assertEquals(1, input.readUnsignedByte());
                            input.readNBytes(input.readUnsignedByte());
                            input.readNBytes(input.readUnsignedByte());
                            out.write(new byte[] {1, 1});
                            out.flush();
                        })) {
            var r = ProxyCheck.check(profile("SOCKS5", gateway.port()), loops, ENDPOINT, tls, 3000);
            assertEquals(NetworkIssue.AUTH, r.issue());
            gateway.await();
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"HTTP", "SOCKS4A", "SOCKS5"})
    void refusedDestination(String type) throws Exception {
        try (var gateway = new Peer(s -> proxy(s, type, 0, VHOST, 443, true, true))) {
            var r = ProxyCheck.check(profile(type, gateway.port()), loops, ENDPOINT, tls, 3000);
            assertEquals(NetworkIssue.TUNNEL_REFUSED, r.issue());
            gateway.await();
        }
    }
}
