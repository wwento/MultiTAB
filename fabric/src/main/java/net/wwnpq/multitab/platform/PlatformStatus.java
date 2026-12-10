package net.wwnpq.multitab.platform;

import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.status.ServerStatus;

import java.util.Optional;

public final class PlatformStatus {
    private PlatformStatus() {}

    public static io.netty.channel.EventLoopGroup clientLoops() {
        return net.minecraft.server.network.EventLoopGroupHolder.remote(false).eventLoopGroup();
    }

    public static String handshakeHost(String host) {
        return host;
    }

    public static ServerStatus legacy(String motd, String version, int online, int max) {
        return new ServerStatus(
                Component.literal(motd),
                Optional.of(new ServerStatus.Players(max, online, java.util.List.of())),
                Optional.of(new ServerStatus.Version(version, -1)),
                Optional.empty(),
                false);
    }

    // Only Forge stores loader metadata on a server row.
    public static void apply(ServerStatus status, ServerData row) {}

    public static void clear(ServerData row) {}
}
