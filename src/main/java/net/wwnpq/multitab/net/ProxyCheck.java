package net.wwnpq.multitab.net;

import io.netty.bootstrap.Bootstrap;
import io.netty.channel.*;
import io.netty.channel.socket.nio.NioSocketChannel;
import io.netty.handler.codec.http.*;
import io.netty.handler.proxy.ProxyConnectionEvent;
import io.netty.handler.ssl.SslHandler;
import io.netty.handler.ssl.SslHandshakeCompletionEvent;
import io.netty.util.NetUtil;

import net.wwnpq.multitab.proxy.ProxyCheckResult;
import net.wwnpq.multitab.proxy.ProxyProfile;
import net.wwnpq.multitab.proxy.ProxyProtocol;

import java.net.SocketAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

import javax.net.ssl.SSLContext;

public final class ProxyCheck {
    private static final URI TRACE = URI.create("https://www.cloudflare.com/cdn-cgi/trace");

    private final URI endpoint;
    private final CompletableFuture<String> country = new CompletableFuture<>();
    private volatile long tcpMillis = -1;
    private volatile boolean tunnelOpen;
    private volatile boolean verifiedTls;

    private ProxyCheck(URI endpoint) {
        this.endpoint = endpoint;
    }

    public static ProxyCheckResult check(ProxyProfile profile, EventLoopGroup loops) {
        return check(profile, loops, TRACE, null, 10_000);
    }

    public static ProxyCheckResult check(ProxyProfile profile, EventLoopGroup loops, URI endpoint, SSLContext tls, int timeoutMillis) {
        return new ProxyCheck(endpoint).run(profile, loops, tls, timeoutMillis);
    }

    private ProxyCheckResult run(ProxyProfile profile, EventLoopGroup loops, SSLContext tls, int timeoutMillis) {
        Channel channel = null;
        try {
            int port = endpoint.getPort() < 0 ? 443 : endpoint.getPort();
            Route route = Route.proxied(endpoint.getHost(), port, profile);
            SSLContext context = tls == null ? SSLContext.getDefault() : tls;
            var bootstrap = new Bootstrap()
                    .group(loops)
                    .channel(NioSocketChannel.class)
                    .option(ChannelOption.CONNECT_TIMEOUT_MILLIS, Math.min(timeoutMillis, 5000))
                    .handler(new ChannelInitializer<Channel>() {
                        @Override
                        protected void initChannel(Channel ch) {
                            var tlsHandler = Route.clientTls(context, endpoint.getHost(), port);
                            ch.pipeline().addLast(new TunnelHandler(tlsHandler), new HttpClientCodec(),
                                    new HttpObjectAggregator(8192), new TraceHandler());
                        }
                    });

            ChannelFuture connection = route.connect(bootstrap, country::completeExceptionally);
            channel = connection.channel();
            connection.addListener(future -> {
                if (!future.isSuccess()) country.completeExceptionally(future.cause());
            });

            String exitCountry = country.get(timeoutMillis, TimeUnit.MILLISECONDS);
            return new ProxyCheckResult(System.currentTimeMillis(), NetworkIssue.OK, tcpMillis, exitCountry);
        } catch (Exception error) {
            if (error instanceof InterruptedException) Thread.currentThread().interrupt();
            return new ProxyCheckResult(System.currentTimeMillis(), failure(error, profile.protocol()), tcpMillis, "");
        } finally {
            if (channel != null) channel.close();
        }
    }

    private NetworkIssue failure(Exception error, ProxyProtocol protocol) {
        // A verified endpoint handshake proves the route works even when geolocation is unavailable.
        if (verifiedTls && !(error instanceof InterruptedException)) return NetworkIssue.OK;
        if (tunnelOpen) return NetworkIssue.SERVICE;

        NetworkIssue issue = NetworkIssue.classify(error, true);
        if (issue == NetworkIssue.SERVER_TIMEOUT) {
            return tcpMillis < 0 ? NetworkIssue.PROXY_UNREACHABLE : NetworkIssue.PROXY_TIMEOUT;
        }
        if (protocol == ProxyProtocol.HTTPS && issue == NetworkIssue.SERVICE) return NetworkIssue.PROXY_TLS;
        return issue;
    }

    private final class TunnelHandler extends ChannelDuplexHandler {
        private final SslHandler destinationTls;
        private long started;

        TunnelHandler(SslHandler destinationTls) {
            this.destinationTls = destinationTls;
        }

        @Override
        public void connect(ChannelHandlerContext ctx, SocketAddress remote, SocketAddress local,
                            ChannelPromise promise) throws Exception {
            started = System.nanoTime();
            super.connect(ctx, remote, local, promise);
        }

        @Override
        public void channelActive(ChannelHandlerContext ctx) throws Exception {
            tcpMillis = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - started);
            super.channelActive(ctx);
        }

        @Override
        public void userEventTriggered(ChannelHandlerContext ctx, Object event) throws Exception {
            if (event instanceof ProxyConnectionEvent) {
                tunnelOpen = true;
                ctx.pipeline().addAfter(ctx.name(), "multitab-check-tls", destinationTls);
            }
            super.userEventTriggered(ctx, event);
        }
    }

    private final class TraceHandler extends SimpleChannelInboundHandler<FullHttpResponse> {
        @Override
        public void userEventTriggered(ChannelHandlerContext ctx, Object event) throws Exception {
            if (tunnelOpen && event instanceof SslHandshakeCompletionEvent handshake) {
                if (!handshake.isSuccess()) {
                    country.completeExceptionally(handshake.cause());
                    return;
                }
                verifiedTls = true;
                var request = new DefaultFullHttpRequest(HttpVersion.HTTP_1_1, HttpMethod.GET, endpoint.getRawPath());
                request.headers().set(HttpHeaderNames.HOST, endpoint.getHost());
                request.headers().set(HttpHeaderNames.CONNECTION, HttpHeaderValues.CLOSE);
                ctx.writeAndFlush(request);
            }
            super.userEventTriggered(ctx, event);
        }

        @Override
        protected void channelRead0(ChannelHandlerContext ctx, FullHttpResponse response) {
            String body = response.content().toString(StandardCharsets.US_ASCII);
            country.complete(response.status().code() == 200 ? exitCountry(body) : "");
        }

        @Override
        public void channelInactive(ChannelHandlerContext ctx) {
            var issue = tunnelOpen ? NetworkIssue.SERVICE : NetworkIssue.PROXY_CLOSED;
            country.completeExceptionally(new NetworkIssue.Failure(issue));
        }

        @Override
        public void exceptionCaught(ChannelHandlerContext ctx, Throwable error) {
            country.completeExceptionally(error);
            ctx.close();
        }
    }

    private static String exitCountry(String trace) {
        boolean hasAddress = false;
        String location = "";
        var lines = trace.lines().iterator();
        while (lines.hasNext()) {
            String line = lines.next();
            if (!hasAddress && line.startsWith("ip=")) {
                String address = line.substring(3);
                hasAddress = NetUtil.isValidIpV4Address(address) || NetUtil.isValidIpV6Address(address);
            } else if (location.isEmpty() && line.matches("loc=[A-Z]{2}")) {
                location = line.substring(4);
            }
        }
        return hasAddress ? location : "";
    }
}
