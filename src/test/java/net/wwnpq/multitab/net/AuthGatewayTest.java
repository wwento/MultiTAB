package net.wwnpq.multitab.net;

import static net.wwnpq.multitab.test.LocalNetwork.testTls;

import static org.junit.jupiter.api.Assertions.*;

import net.wwnpq.multitab.test.LocalNetwork.Peer;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;

import javax.net.ssl.*;

class AuthGatewayTest {
    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void honorsDirectLauncherOutsideGame(boolean secure) throws Exception {
        try (var auth = new AuthGateway(Proxy.NO_PROXY);
                var origin =
                        new Peer(
                                socket -> {
                                    var link =
                                            secure
                                                    ? (SSLSocket)
                                                            testTls()
                                                                    .getSocketFactory()
                                                                    .createSocket(
                                                                            socket,
                                                                            "localhost",
                                                                            socket.getPort(),
                                                                            false)
                                                    : null;
                                    if (secure) {
                                        link.setUseClientMode(false);
                                        link.startHandshake();
                                    }
                                    var connection = secure ? link : socket;
                                    var in =
                                            new BufferedReader(
                                                    new InputStreamReader(
                                                            connection.getInputStream(),
                                                            StandardCharsets.US_ASCII));
                                    assertEquals("GET /session HTTP/1.1", in.readLine());
                                    while (!in.readLine().isEmpty()) {}
                                    connection
                                            .getOutputStream()
                                            .write(
                                                    "HTTP/1.1 200 OK\r\nContent-Length: 2\r\nConnection: close\r\n\r\nok"
                                                            .getBytes(StandardCharsets.US_ASCII));
                                    connection.getOutputStream().flush();
                                    if (secure) link.close();
                                })) {
            var url =
                    URI.create(
                                    (secure ? "https" : "http")
                                            + "://127.0.0.1:"
                                            + origin.port()
                                            + "/session")
                            .toURL();
            var conn = (HttpURLConnection) url.openConnection(auth.local());
            conn.setReadTimeout(4000);
            if (conn instanceof HttpsURLConnection https)
                https.setSSLSocketFactory(testTls().getSocketFactory());
            try (var in = conn.getInputStream()) {
                assertEquals("ok", new String(in.readAllBytes(), StandardCharsets.US_ASCII));
            } finally {
                conn.disconnect();
            }
            origin.await();
        }
    }
}
