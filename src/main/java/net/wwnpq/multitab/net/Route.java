package net.wwnpq.multitab.net;

import io.netty.bootstrap.Bootstrap;
import io.netty.channel.*;
import io.netty.handler.proxy.*;
import io.netty.handler.ssl.SslHandler;
import io.netty.resolver.NoopAddressResolverGroup;

import net.wwnpq.multitab.MultiTabText;
import net.wwnpq.multitab.proxy.ProxyProfile;
import net.wwnpq.multitab.proxy.ProxyProtocol;

import java.io.IOException;
import java.net.*;
import java.util.Objects;
import java.util.function.Consumer;

import javax.net.ssl.SSLContext;
import javax.net.ssl.SSLHandshakeException;

public record Route(InetSocketAddress target, ProxyProfile profile, InetSocketAddress proxy) {
    public Route {
        Objects.requireNonNull(target);
        if ((profile == null) != (proxy == null)) throw new IllegalArgumentException("route");
    }

    public static Route proxied(String host, int port, ProxyProfile profile)
            throws UnknownHostException {
        var endpoint = new InetSocketAddress(InetAddress.getByName(profile.host()), profile.port());
        return new Route(InetSocketAddress.createUnresolved(host, port), profile, endpoint);
    }

    public ChannelFuture connectForLogin(Bootstrap bootstrap) {
        ChannelFuture transport = connect(bootstrap);
        Channel channel = transport.channel();
        ChannelPromise ready = channel.newPromise();
        Consumer<Throwable> fail = cause -> {
            NetworkIssue issue = NetworkIssue.classify(cause, true);
            ready.tryFailure(new IOException(MultiTabText.tr(issue.key()).getString()));
        };
        transport.addListener(tcp -> {
            if (!tcp.isSuccess()) {
                fail.accept(tcp.cause());
                return;
            }
            // TCP is already connected here. Proxy authentication can still fail, and the login screen needs that error.
            var proxyHandler = channel.pipeline().get(ProxyHandler.class);
            proxyHandler.connectFuture().addListener(tunnel -> {
                if (tunnel.isSuccess()) ready.trySuccess();
                else fail.accept(tunnel.cause());
            });
        });
        ready.addListener(done -> {
            if (!done.isSuccess()) channel.close();
        });
        return ready;
    }

    public ChannelFuture connect(Bootstrap bootstrap) {
        return connect(bootstrap, null);
    }

    public ChannelFuture connect(Bootstrap bootstrap, Consumer<Throwable> failed) {
        if (profile == null) return bootstrap.connect(target);
        ChannelHandler original = bootstrap.config().handler();
        // Let the proxy resolve the destination hostname. Netty would otherwise resolve it before the handshake.
        bootstrap.resolver(NoopAddressResolverGroup.INSTANCE);
        bootstrap.handler(new ChannelInitializer<Channel>() {
            @Override
            protected void initChannel(Channel channel) throws Exception {
                if (profile.protocol() == ProxyProtocol.HTTPS) {
                    var tls = clientTls(SSLContext.getDefault(), profile.host(), profile.port());
                    channel.pipeline().addLast("multitab-proxy-tls", tls);
                    if (failed != null) {
                        tls.handshakeFuture().addListener(handshake -> {
                            if (handshake.cause() instanceof SSLHandshakeException) {
                                failed.accept(new NetworkIssue.Failure(NetworkIssue.PROXY_TLS));
                            }
                        });
                    }
                }
                ProxyHandler handler = newProxyHandler();
                channel.pipeline().addLast("multitab-proxy", handler);
                if (failed != null) {
                    handler.connectFuture().addListener(tunnel -> {
                        if (!tunnel.isSuccess()) failed.accept(tunnel.cause());
                    });
                }
                channel.pipeline().addLast(original);
            }
        });
        return bootstrap.connect(target);
    }

    private ProxyHandler newProxyHandler() {
        ProxyHandler handler = switch (profile.protocol()) {
            case HTTP, HTTPS -> profile.user().isEmpty()
                    ? new HttpProxyHandler(proxy)
                    : new HttpProxyHandler(proxy, profile.user(), profile.password());
            case SOCKS4A -> new Socks4ProxyHandler(proxy, profile.user());
            case SOCKS5 -> new Socks5ProxyHandler(proxy, profile.user(), profile.password());
        };
        handler.setConnectTimeoutMillis(5500);
        return handler;
    }

    static SslHandler clientTls(SSLContext context, String host, int port) {
        var engine = context.createSSLEngine(host, port);
        engine.setUseClientMode(true);
        var parameters = engine.getSSLParameters();
        parameters.setEndpointIdentificationAlgorithm("HTTPS");
        engine.setSSLParameters(parameters);
        return new SslHandler(engine);
    }
}
