package net.wwnpq.multitab.net;

import static net.wwnpq.multitab.test.LocalNetwork.*;

import static org.junit.jupiter.api.Assertions.*;

import io.netty.channel.*;
import io.netty.channel.nio.NioEventLoopGroup;

import net.minecraft.network.FriendlyByteBuf;
import net.wwnpq.multitab.config.ConfigStore;
import net.wwnpq.multitab.proxy.ProxyProfile;
import net.wwnpq.multitab.proxy.ProxyProtocol;
import net.wwnpq.multitab.test.LocalNetwork.*;

import org.junit.jupiter.api.*;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.*;

import java.net.*;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;
import java.util.concurrent.*;

class NetworkE2ETest {
    @Test
    void assignedProxyReportsWhetherTheConfigOrProfileIsMissing(@TempDir Path directory)
            throws Exception {
        String id = UUID.randomUUID().toString();
        var store = ConfigStore.open(directory);
        var missing =
                assertThrows(NetworkIssue.Failure.class, () -> Routes.requireProfile(store, id));
        assertEquals(NetworkIssue.MISSING, NetworkIssue.classify(missing, true));

        Files.writeString(directory.resolve("multitab.json"), "{broken");
        var unreadable = ConfigStore.open(directory);
        var failure =
                assertThrows(
                        NetworkIssue.Failure.class, () -> Routes.requireProfile(unreadable, id));
        assertEquals(NetworkIssue.CONFIG_UNAVAILABLE, NetworkIssue.classify(failure, true));
    }

    static final EventLoopGroup loops = new NioEventLoopGroup(2);

    @AfterAll
    static void closeLoops() {
        loops.shutdownGracefully(0, 2, TimeUnit.SECONDS).syncUninterruptibly();
    }

    static Route route(String proto, int proxyPort, boolean auth) throws Exception {
        var p =
                new ProxyProfile(
                        UUID.randomUUID().toString(),
                        "Home",
                        ProxyProtocol.valueOf(proto),
                        "127.0.0.1",
                        proxyPort,
                        auth ? "alex" : "",
                        auth && !proto.equals("SOCKS4A") ? "secret" : "");
        return Route.proxied(VHOST, 25577, p);
    }

    static StatusProbe.Result<String> query(Route route, int timeout) throws Exception {
        return StatusProbe.query(
                route, VHOST, 25577, 123, loops, timeout, b -> new FriendlyByteBuf(b).readUtf());
    }

    @ParameterizedTest
    @CsvSource({
        "HTTP,false",
        "HTTP,true",
        "SOCKS4A,false",
        "SOCKS4A,true",
        "SOCKS5,false",
        "SOCKS5,true"
    })
    void proxyStatusPong(String proto, boolean auth) throws Exception {
        try (var server = new Peer(s -> serveStatus(s, VHOST, 25577, "ok"));
                var gateway =
                        new Peer(s -> proxy(s, proto, server.port(), VHOST, 25577, auth, false))) {
            var result = query(route(proto, gateway.port(), auth), 4000);
            assertEquals(STATUS, result.status());
            assertTrue(result.millis() >= 0);
            server.await();
            gateway.await();
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"HTTP", "SOCKS4A", "SOCKS5"})
    void rejectedProxyDoesNotContactTarget(String proto) throws Exception {
        try (var unused = new ServerSocket(0, 2, InetAddress.getLoopbackAddress());
                var gateway =
                        new Peer(
                                s ->
                                        proxy(
                                                s,
                                                proto,
                                                unused.getLocalPort(),
                                                VHOST,
                                                25577,
                                                false,
                                                true))) {
            assertThrows(Exception.class, () -> query(route(proto, gateway.port(), false), 2500));
            gateway.await();
            unused.setSoTimeout(100);
            assertThrows(SocketTimeoutException.class, unused::accept);
        }
    }

    @Test
    void directStatus() throws Exception {
        try (var server = new Peer(s -> serveStatus(s, VHOST, 25577, "ok"))) {
            var route = new Route(new InetSocketAddress("127.0.0.1", server.port()), null, null);
            assertEquals(STATUS, query(route, 4000).status());
            server.await();
        }
    }

    @Test
    void proxyRefusalNeverFallsBackToReachableGameAddress() throws Exception {
        try (var target = new ServerSocket(0, 2, InetAddress.getByName("127.0.0.1"));
                var gateway =
                        new Peer(
                                s ->
                                        proxy(
                                                s,
                                                "HTTP",
                                                target.getLocalPort(),
                                                "127.0.0.1",
                                                target.getLocalPort(),
                                                false,
                                                true))) {
            var p =
                    new ProxyProfile(
                            UUID.randomUUID().toString(),
                            "Deny",
                            ProxyProtocol.HTTP,
                            "127.0.0.1",
                            gateway.port(),
                            "",
                            "");
            var r = Route.proxied("127.0.0.1", target.getLocalPort(), p);
            assertThrows(Exception.class, () -> query(r, 2000));
            gateway.await();
            target.setSoTimeout(200);
            assertThrows(SocketTimeoutException.class, target::accept);
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"eof", "badpong", "timeout"})
    void brokenServerCannotHang(String mode) throws Exception {
        try (var server = new Peer(s -> serveStatus(s, VHOST, 25577, mode))) {
            var route = new Route(new InetSocketAddress("127.0.0.1", server.port()), null, null);
            assertThrows(Exception.class, () -> query(route, 700));
            server.await();
        }
    }
}
