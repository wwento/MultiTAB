package net.wwnpq.multitab.proxy;

import static net.wwnpq.multitab.proxy.ProxyProfile.normalizeHost;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.*;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.*;

import java.util.*;

class ProxyProfileTest {
    @ParameterizedTest
    @ValueSource(
            strings = {"", "bad host", "a/b", "host:abc", "[broken", "a..b", "127.0.0.1:99", "."})
    void invalidHosts(String host) {
        assertThrows(IllegalArgumentException.class, () -> normalizeHost(host));
    }

    @ParameterizedTest
    @CsvSource({
        "[::1],::1",
        "localhost,localhost",
        "пример.рф,xn--e1afmkfd.xn--p1ai",
        "192.0.2.1,192.0.2.1",
        "server.example.,server.example."
    })
    void normalizedHost(String input, String expected) {
        assertEquals(expected, normalizeHost(input));
    }

    @ParameterizedTest
    @ValueSource(ints = {0, -1, 65536, 99999})
    void portRejected(int port) {
        assertThrows(
                IllegalArgumentException.class, () -> profile(ProxyProtocol.SOCKS5, port, "", ""));
    }

    @ParameterizedTest
    @ValueSource(ints = {1, 1080, 65535})
    void portAccepted(int port) {
        assertEquals(port, profile(ProxyProtocol.SOCKS5, port, "", "").port());
    }

    ProxyProfile profile(ProxyProtocol protocol, int port, String u, String pw) {
        return new ProxyProfile(
                UUID.randomUUID().toString(), "Дом", protocol, "localhost", port, u, pw);
    }

    @Test
    void credentialsChecked() {
        assertThrows(
                IllegalArgumentException.class, () -> profile(ProxyProtocol.SOCKS5, 1, "", "abc"));
        assertThrows(
                IllegalArgumentException.class, () -> profile(ProxyProtocol.SOCKS5, 1, "x", ""));
        assertThrows(
                IllegalArgumentException.class, () -> profile(ProxyProtocol.HTTP, 1, "a:b", "abc"));
        assertThrows(
                IllegalArgumentException.class,
                () -> profile(ProxyProtocol.SOCKS4A, 1, "x", "abc"));
        assertThrows(
                IllegalArgumentException.class,
                () -> profile(ProxyProtocol.SOCKS5, 1, "x", "💎".repeat(64)));
        assertThrows(
                IllegalArgumentException.class,
                () -> profile(ProxyProtocol.HTTP, 1, "abc\r", "pw"));
        assertEquals("Дом", profile(ProxyProtocol.HTTP, 1, "u", "secret").toString());
    }
}
