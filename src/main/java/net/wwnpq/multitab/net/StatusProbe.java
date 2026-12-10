package net.wwnpq.multitab.net;

import io.netty.bootstrap.Bootstrap;
import io.netty.buffer.ByteBuf;
import io.netty.channel.*;
import io.netty.channel.socket.nio.NioSocketChannel;

import net.minecraft.network.*;

import java.io.*;
import java.util.concurrent.*;
import java.util.function.Function;

public final class StatusProbe {
    public record Result<T>(T status, long millis) {}

    public static <T> Result<T> query(
            Route route,
            String handshakeHost,
            int port,
            int protocol,
            EventLoopGroup loops,
            int timeoutMillis,
            Function<ByteBuf, T> decode)
            throws Exception {
        var result = new CompletableFuture<Result<T>>();
        var exchange = new Exchange<>(handshakeHost, port, protocol, decode, result);
        var bootstrap =
                new Bootstrap()
                        .group(loops)
                        .channel(NioSocketChannel.class)
                        .option(ChannelOption.CONNECT_TIMEOUT_MILLIS, timeoutMillis)
                        .handler(
                                new ChannelInitializer<Channel>() {
                                    @Override
                                    protected void initChannel(Channel ch) {
                                        ch.pipeline()
                                                .addLast(
                                                        new Varint21FrameDecoder(null),
                                                        new Varint21LengthFieldPrepender(),
                                                        exchange);
                                    }
                                });
        ChannelFuture opened =
                route.connect(bootstrap, failure -> result.completeExceptionally(failure));
        opened.addListener(
                f -> {
                    if (!f.isSuccess()) result.completeExceptionally(f.cause());
                });
        try {
            return result.get(timeoutMillis, TimeUnit.MILLISECONDS);
        } catch (TimeoutException timeout) {
            var proxy = opened.channel().pipeline().get(io.netty.handler.proxy.ProxyHandler.class);
            if (proxy != null && !proxy.isConnected())
                throw new NetworkIssue.Failure(NetworkIssue.PROXY_TIMEOUT);
            throw new NetworkIssue.Failure(
                    exchange.sent == 0 ? NetworkIssue.STATUS_TIMEOUT : NetworkIssue.PONG_TIMEOUT);
        } finally {
            opened.channel().close();
        }
    }

    private static final class Exchange<T> extends SimpleChannelInboundHandler<ByteBuf> {
        final String host;
        final int port, protocol;
        final Function<ByteBuf, T> decode;
        final CompletableFuture<Result<T>> result;
        T status;
        volatile long sent;

        Exchange(
                String host,
                int port,
                int protocol,
                Function<ByteBuf, T> decode,
                CompletableFuture<Result<T>> result) {
            this.host = host;
            this.port = port;
            this.protocol = protocol;
            this.decode = decode;
            this.result = result;
        }

        @Override
        public void channelActive(ChannelHandlerContext ctx) {
            var packet = new FriendlyByteBuf(ctx.alloc().buffer());
            packet.writeVarInt(0).writeVarInt(protocol);
            packet.writeUtf(host);
            packet.writeShort(port);
            packet.writeVarInt(1);
            ctx.write(packet);
            ctx.writeAndFlush(ctx.alloc().buffer(1).writeByte(0));
        }

        @Override
        protected void channelRead0(ChannelHandlerContext ctx, ByteBuf packet) throws IOException {
            int id = VarInt.read(packet);
            if (status == null && id == 0) {
                status = decode.apply(packet);
                if (packet.isReadable() || status == null)
                    throw new IOException("Malformed status");
                sent = System.nanoTime();
                ctx.writeAndFlush(ctx.alloc().buffer(9).writeByte(1).writeLong(sent));
            } else if (status != null
                    && id == 1
                    && packet.readableBytes() == 8
                    && packet.readLong() == sent) {
                result.complete(
                        new Result<>(
                                status, TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - sent)));
            } else throw new IOException("Unexpected status packet");
        }

        @Override
        public void channelInactive(ChannelHandlerContext ctx) {
            result.completeExceptionally(new EOFException("Server closed the connection"));
        }

        @Override
        public void exceptionCaught(ChannelHandlerContext ctx, Throwable error) {
            result.completeExceptionally(error);
            ctx.close();
        }
    }
}
