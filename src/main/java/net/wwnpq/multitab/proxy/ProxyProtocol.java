package net.wwnpq.multitab.proxy;

public enum ProxyProtocol {
    SOCKS5,
    SOCKS4A,
    HTTP,
    HTTPS;

    public String display() {
        return switch (this) {
            case HTTP -> "HTTP CONNECT";
            case HTTPS -> "HTTPS CONNECT";
            default -> name();
        };
    }
}
