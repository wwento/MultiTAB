package net.wwnpq.multitab.net;

import io.netty.handler.proxy.ProxyConnectException;

import net.wwnpq.multitab.MultiTabText;

import java.io.*;
import java.net.*;
import java.util.*;
import java.util.concurrent.TimeoutException;

import javax.net.ssl.SSLException;

public enum NetworkIssue {
    OK,
    AUTH,
    PROXY_TIMEOUT,
    PROXY_CLOSED,
    TUNNEL_REFUSED,
    PROXY_UNREACHABLE,
    PROXY_DNS,
    SERVER_TIMEOUT,
    STATUS_TIMEOUT,
    PONG_TIMEOUT,
    PROXY_TLS,
    SERVER_CLOSED,
    BAD_STATUS,
    SERVICE,
    MISSING,
    CONFIG_UNAVAILABLE,
    UPDATED;

    public String key() {
        return "network." + name().toLowerCase(Locale.ROOT);
    }

    public static final class Failure extends IOException {
        public final NetworkIssue issue;

        public Failure(NetworkIssue issue) {
            super(MultiTabText.tr(issue.key()).getString());
            this.issue = issue;
        }
    }

    public static NetworkIssue classify(Throwable error, boolean proxied) {
        for (Throwable t = error; t != null; t = t.getCause()) {
            if (t instanceof Failure f) return f.issue;
            if (t instanceof ProxyConnectException) {
                if (t.getCause() instanceof ConnectException) return PROXY_UNREACHABLE;
                String s = Objects.toString(t.getMessage(), "").toLowerCase(Locale.ROOT);
                // Netty prefixes the error with both addresses. Even a hostname can contain "timeout".
                int marker = s.lastIndexOf(", ");
                if (marker >= 0) s = s.substring(marker + 2);
                if (s.contains("authstatus")
                        || s.contains("authmethod")
                        || s.contains("status: 407")) return AUTH;
                if (s.contains("timeout")) return PROXY_TIMEOUT;
                if (s.contains("disconnected")) return PROXY_CLOSED;
                return TUNNEL_REFUSED;
            }
            if (t instanceof UnknownHostException) return proxied ? PROXY_DNS : SERVER_CLOSED;
            if (t instanceof ConnectException) return proxied ? PROXY_UNREACHABLE : SERVER_CLOSED;
            if (t instanceof SSLException) return SERVICE;
            if (t instanceof TimeoutException || t instanceof SocketTimeoutException)
                return SERVER_TIMEOUT;
            if (t instanceof EOFException) return SERVER_CLOSED;
        }
        return BAD_STATUS;
    }
}
