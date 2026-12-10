package net.wwnpq.multitab.net;

import static java.nio.charset.StandardCharsets.ISO_8859_1;

import io.netty.bootstrap.Bootstrap;
import io.netty.buffer.*;
import io.netty.channel.*;
import io.netty.channel.socket.nio.NioSocketChannel;
import io.netty.handler.proxy.ProxyConnectionEvent;

import net.wwnpq.multitab.proxy.ProxyProfile;

import java.io.*;
import java.net.*;
import java.util.*;
import java.util.concurrent.*;

public final class WebRelay implements AutoCloseable {
    private static final byte[] END = {};
    private final ServerSocket listener;
    private final Set<Socket> clients = ConcurrentHashMap.newKeySet();
    private final Set<Channel> upstreams = ConcurrentHashMap.newKeySet();
    private final ProxyProfile profile;
    private final InetSocketAddress endpoint;
    private final EventLoopGroup loops;
    private final Proxy proxy;

    public WebRelay(ProxyProfile profile, EventLoopGroup loops) throws IOException {
        this.profile = profile;
        this.loops = loops;
        endpoint = new InetSocketAddress(InetAddress.getByName(profile.host()), profile.port());
        listener = new ServerSocket(0, 32, InetAddress.getByName("127.0.0.1"));
        proxy = new Proxy(Proxy.Type.HTTP, listener.getLocalSocketAddress());
        Thread.ofVirtual().name("MultiTAB HTTP listener").start(this::accept);
    }

    public Proxy proxy() {
        return proxy;
    }

    public Proxy socketProxy() {
        return new Proxy(Proxy.Type.SOCKS, proxy.address());
    }

    private void accept() {
        try {
            while (!listener.isClosed()) {
                Socket client = listener.accept();
                clients.add(client);
                if (listener.isClosed() || clients.size() > 64) {
                    clients.remove(client);
                    client.close();
                    continue;
                }
                Thread.ofVirtual().name("MultiTAB web request").start(() -> serve(client));
            }
        } catch (IOException ignored) {
            close();
        }
    }

    private void serve(Socket client) {
        Channel upstream = null;
        try (client) {
            client.setSoTimeout(10000);
            var input = new BufferedInputStream(client.getInputStream());
            var output = client.getOutputStream();
            input.mark(1);
            int version = input.read();
            input.reset();
            var head = version == 5 ? RelayRequest.readSocks5(input, output) : RelayRequest.readHttp(input);
            var ready = new CompletableFuture<Void>();
            var incoming = new LinkedBlockingQueue<byte[]>();
            var bootstrap =
                    new Bootstrap()
                            .group(loops)
                            .channel(NioSocketChannel.class)
                            .option(ChannelOption.AUTO_READ, false)
                            .option(ChannelOption.CONNECT_TIMEOUT_MILLIS, 6500)
                            .handler(
                                    new SimpleChannelInboundHandler<ByteBuf>() {
                                        @Override
                                        public void userEventTriggered(
                                                ChannelHandlerContext ctx, Object event)
                                                throws Exception {
                                            if (event instanceof ProxyConnectionEvent)
                                                ready.complete(null);
                                            super.userEventTriggered(ctx, event);
                                        }

                                        @Override
                                        protected void channelRead0(
                                                ChannelHandlerContext ctx, ByteBuf data) {
                                            if (data.isReadable())
                                                incoming.add(ByteBufUtil.getBytes(data));
                                        }

                                        @Override
                                        public void channelInactive(ChannelHandlerContext ctx) {
                                            ready.completeExceptionally(new EOFException());
                                            incoming.add(END);
                                        }

                                        @Override
                                        public void exceptionCaught(
                                                ChannelHandlerContext ctx, Throwable error) {
                                            ready.completeExceptionally(error);
                                            ctx.close();
                                        }
                                    });
            var route =
                    new Route(
                            InetSocketAddress.createUnresolved(head.host(), head.port()),
                            profile,
                            endpoint);
            var opened = route.connect(bootstrap, ready::completeExceptionally);
            upstream = opened.channel();
            upstreams.add(upstream);
            if (listener.isClosed()) return;
            opened.addListener(
                    f -> {
                        if (!f.isSuccess()) ready.completeExceptionally(f.cause());
                    });
            try {
                ready.get(9, TimeUnit.SECONDS);
            } catch (Exception e) {
                if (head.socks()) output.write(new byte[] {5, 1, 0, 1, 0, 0, 0, 0, 0, 0});
                else
                    output.write(
                            "HTTP/1.1 502 Bad Gateway\r\nConnection: close\r\nContent-Length: 0\r\n\r\n"
                                    .getBytes(ISO_8859_1));
                return;
            }
            if (head.socks()) output.write(new byte[] {5, 0, 0, 1, 0, 0, 0, 0, 0, 0});
            else if (head.forward() == null)
                output.write("HTTP/1.1 200 Connection Established\r\n\r\n".getBytes(ISO_8859_1));
            else upstream.writeAndFlush(Unpooled.wrappedBuffer(head.forward())).sync();
            client.setSoTimeout(0);
            final Channel wire = upstream;
            Thread.ofVirtual()
                    .name("MultiTAB HTTP upload")
                    .start(
                            () -> {
                                try {
                                    byte[] buf = new byte[16384];
                                    int n;
                                    while ((n = input.read(buf)) != -1)
                                        wire.writeAndFlush(Unpooled.copiedBuffer(buf, 0, n)).sync();
                                    ((io.netty.channel.socket.DuplexChannel) wire).shutdownOutput();
                                } catch (Exception e) {
                                    wire.close();
                                }
                            });
            while (true) {
                // With AUTO_READ off, a slow local downloader sets the pace for upstream reads.
                if (incoming.isEmpty()) upstream.read();
                byte[] bytes = incoming.take();
                if (bytes == END) break;
                output.write(bytes);
            }
        } catch (Exception ignored) {
            if (ignored instanceof InterruptedException) Thread.currentThread().interrupt();
        } finally {
            if (upstream != null) {
                upstreams.remove(upstream);
                upstream.close();
            }
            clients.remove(client);
        }
    }

    @Override
    public void close() {
        try {
            listener.close();
        } catch (IOException ignored) {
        }
        for (var channel : upstreams) channel.close();
        for (var client : clients)
            try {
                client.close();
            } catch (IOException ignored) {
            }
    }
}
