package net.wwnpq.multitab.net;

import io.netty.channel.Channel;

import net.wwnpq.multitab.platform.PlatformStatus;
import net.wwnpq.multitab.proxy.ProxyProfile;

import java.io.*;
import java.net.*;
import java.util.*;

public final class SessionWeb {
    private static volatile WebRelay current;
    private static volatile Proxy pack;
    private static ProxySelector previousSelector;
    private static ProxySelector sessionSelector;
    private static AuthGateway auth;
    private static Proxy startupProxy = Proxy.NO_PROXY;

    public static Proxy forPermanentConfig(Proxy candidate) {
        var r = current;
        return r != null && r.proxy().equals(candidate) ? startupProxy : candidate;
    }

    public static synchronized Proxy accountProxy(Proxy startup) {
        if (auth == null)
            try {
                startupProxy = startup;
                auth = new AuthGateway(startup);
                if (current != null) auth.select(current.proxy());
            } catch (IOException ex) {
                throw new UncheckedIOException(ex);
            }
        return auth.local();
    }

    public static synchronized void shutdown() {
        if (auth != null) {
            auth.close();
            auth = null;
        }
        if (current != null) {
            current.close();
            current = null;
        }
        pack = null;
        if (sessionSelector != null && ProxySelector.getDefault() == sessionSelector) {
            ProxySelector.setDefault(previousSelector);
        }
        sessionSelector = null;
        previousSelector = null;
    }

    public static synchronized void installSelector() {
        if (sessionSelector != null) return;
        var previous = ProxySelector.getDefault();
        var selector = new ProxySelector() {
            @Override
            public List<Proxy> select(URI uri) {
                var active = current;
                if (active != null
                        && ("http".equalsIgnoreCase(uri.getScheme())
                                || "https".equalsIgnoreCase(uri.getScheme())))
                    return List.of(active.proxy());
                if (active != null && "socket".equalsIgnoreCase(uri.getScheme())) {
                    var relayAddress = (InetSocketAddress) active.proxy().address();
                    if (uri.getPort() == relayAddress.getPort()
                            && "127.0.0.1".equals(uri.getHost()))
                        return List.of(Proxy.NO_PROXY);
                    return List.of(active.socketProxy());
                }
                return previous == null ? List.of(Proxy.NO_PROXY) : previous.select(uri);
            }

            @Override
            public void connectFailed(URI uri, SocketAddress sa, IOException ex) {
                var active = current;
                if (previous != null
                        && (active == null
                                || !Objects.equals(active.proxy().address(), sa)))
                    previous.connectFailed(uri, sa, ex);
            }
        };
        ProxySelector.setDefault(selector);
        previousSelector = previous;
        sessionSelector = selector;
    }

    public static Proxy proxy(Proxy fallback) {
        var r = current;
        return r == null ? fallback : r.proxy();
    }

    public static Proxy packProxy(Proxy fallback) {
        var p = pack;
        return p == null ? fallback : p;
    }

    public static synchronized void attach(Channel channel, ProxyProfile profile) throws IOException {
        var next = profile == null ? null : new WebRelay(profile, PlatformStatus.clientLoops());
        var old = current;
        current = next;
        pack = next == null ? null : next.proxy();
        if (auth != null) auth.select(pack);
        if (old != null) old.close();
        if (next != null) channel.closeFuture().addListener(ignored -> retire(next));
    }

    private static synchronized void retire(WebRelay relay) {
        if (current == relay) {
            // Leave pack pointing at the closed relay so a queued download cannot fall back to a direct connection.
            current = null;
            if (auth != null) auth.select(null);
        }
        relay.close();
    }
}
