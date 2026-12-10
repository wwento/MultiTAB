package net.wwnpq.multitab.proxy;

import io.netty.util.NetUtil;

import net.wwnpq.multitab.config.EntryName;

import java.net.IDN;
import java.nio.charset.StandardCharsets;
import java.util.Objects;
import java.util.UUID;

public record ProxyProfile(
        String id,
        String name,
        ProxyProtocol protocol,
        String host,
        int port,
        String user,
        String password) {

    public boolean sameEndpoint(ProxyProfile other) {
        return protocol == other.protocol
                && host.equals(other.host)
                && port == other.port
                && user.equals(other.user)
                && password.equals(other.password);
    }

    public ProxyProfile {
        id = UUID.fromString(id).toString();
        name = EntryName.validate(name);
        host = normalizeHost(host);
        validateConnection(protocol, port, user, password);
    }

    static void validateConnection(ProxyProtocol protocol, int port, String user, String password) {
        Objects.requireNonNull(protocol);
        if (port < 1 || port > 65535) throw new IllegalArgumentException("port");
        Objects.requireNonNull(user);
        Objects.requireNonNull(password);
        if (user.getBytes(StandardCharsets.UTF_8).length > 255
                || password.getBytes(StandardCharsets.UTF_8).length > 255
                || user.chars().anyMatch(Character::isISOControl)
                || password.chars().anyMatch(Character::isISOControl)
                || (user.isEmpty() && !password.isEmpty())
                || (protocol == ProxyProtocol.SOCKS4A && !password.isEmpty())
                || ((protocol == ProxyProtocol.HTTP || protocol == ProxyProtocol.HTTPS)
                        && user.contains(":"))
                || (protocol == ProxyProtocol.SOCKS5 && !user.isEmpty() && password.isEmpty()))
            throw new IllegalArgumentException("credentials");
    }

    @Override
    public String toString() {
        return name;
    }

    public static String normalizeHost(String value) {
        String host = Objects.requireNonNull(value).strip();
        if (host.startsWith("[") && host.endsWith("]")) host = host.substring(1, host.length() - 1);
        if (host.contains(":")) {
            if (!NetUtil.isValidIpV6Address(host))
                throw new IllegalArgumentException("host");
            return host;
        }
        try {
            host = IDN.toASCII(host, IDN.USE_STD3_ASCII_RULES);
            if (host.isEmpty() || host.equals(".") || host.length() > 253)
                throw new IllegalArgumentException();
            return host;
        } catch (IllegalArgumentException ex) {
            throw new IllegalArgumentException("host");
        }
    }
}
