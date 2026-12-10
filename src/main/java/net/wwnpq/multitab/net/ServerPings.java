package net.wwnpq.multitab.net;

import com.mojang.brigadier.exceptions.CommandSyntaxException;

import io.netty.bootstrap.Bootstrap;
import io.netty.channel.*;
import io.netty.channel.socket.nio.NioSocketChannel;

import net.minecraft.SharedConstants;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.*;
import net.minecraft.client.multiplayer.resolver.ServerAddress;
import net.minecraft.network.chat.*;
import net.minecraft.network.chat.contents.objects.PlayerSprite;
import net.minecraft.network.protocol.status.*;
import net.minecraft.server.MinecraftServer;
import net.wwnpq.multitab.MultiTabText;
import net.wwnpq.multitab.multiplayer.ServerAssignment;
import net.wwnpq.multitab.platform.PlatformStatus;

import java.io.EOFException;
import java.util.*;
import java.util.concurrent.*;

public final class ServerPings {
    private static final int MAX_ACTIVE = 6;
    private static final int ICON_SAVE_INTERVAL = 20;
    private static final ExecutorService WORKERS =
            Executors.newFixedThreadPool(
                    MAX_ACTIVE,
                    Thread.ofPlatform().daemon().name("MultiTAB Ping ", 0).factory());
    private static final ResolutionContext MOTD =
            ResolutionContext.builder()
                    .withObjectInfoValidator(o -> !(o instanceof PlayerSprite))
                    .setDepthLimit(16)
                    .setDepthLimitBehavior(ResolutionContext.LimitBehavior.DISCARD_REMAINING)
                    .build();

    private record Key(String ip, String profile) {}

    private final PingBatch<Key, StatusProbe.Result<ServerStatus>> batch =
            new PingBatch<>(WORKERS, Minecraft.getInstance()::execute, ServerPings::query);
    private final Set<ServerData> active = Collections.newSetFromMap(new IdentityHashMap<>());

    private final Runnable saveIcons;
    private boolean iconsChanged;
    private int dirtyTicks;

    public ServerPings(Runnable saveIcons) {
        this.saveIcons = saveIcons;
    }

    public boolean hasCapacity() {
        return active.size() < MAX_ACTIVE;
    }

    public void tick() {
        if (iconsChanged && ++dirtyTicks >= ICON_SAVE_INTERVAL) flushIcons();
    }

    private void flushIcons() {
        if (iconsChanged) saveIcons.run();
        iconsChanged = false;
        dirtyTicks = 0;
    }

    public void request(ServerData data) {
        if (data.state() != ServerData.State.INITIAL) return;
        // Minecraft draws both fields even when this row is still waiting for a ping slot.
        data.motd = data.status = CommonComponents.EMPTY;
        if (!hasCapacity()) return;
        active.add(data);
        data.setState(ServerData.State.PINGING);
        var key = new Key(data.ip, ServerAssignment.of(data).tabsProfile());
        boolean proxied = !key.profile().isEmpty();
        batch.request(key, (result, error) -> finish(data, proxied, result, error));
    }

    private void finish(ServerData data, boolean proxied, StatusProbe.Result<ServerStatus> result,
                        Exception error) {
        active.remove(data);
        if (error == null) {
            try {
                apply(data, result);
                return;
            } catch (RuntimeException invalidStatus) {
                error = invalidStatus;
            }
        }
        NetworkIssue issue = NetworkIssue.classify(error, proxied);
        data.setState(ServerData.State.UNREACHABLE);
        data.motd = MultiTabText.tr(issue.key()).withColor(0xff8888);
        data.status = Component.empty();
        data.playerList = List.of();
        data.players = null;
        PlatformStatus.clear(data);
    }

    public void cancel() {
        batch.cancel();
        for (ServerData data : active) data.setState(ServerData.State.INITIAL);
        active.clear();
        flushIcons();
    }

    private static StatusProbe.Result<ServerStatus> query(Key key) throws Exception {
        ServerAddress address = ServerAddress.parseString(key.ip);
        Route route = Routes.resolve(address, key.profile);
        var loops = PlatformStatus.clientLoops();
        try {
            return status(
                    route,
                    PlatformStatus.handshakeHost(address.getHost()),
                    address.getPort(),
                    loops);
        } catch (NetworkIssue.Failure timeout) {
            if (timeout.issue != NetworkIssue.STATUS_TIMEOUT) throw timeout;
            // Some servers ignore status requests when the hostname includes the Forge handshake suffix.
            return status(route, address.getHost(), address.getPort(), loops);
        } catch (ExecutionException ex) {
            if (!(ex.getCause() instanceof EOFException)) throw ex;
            return legacy(route, address, loops);
        }
    }

    private static StatusProbe.Result<ServerStatus> status(
            Route route, String host, int port, EventLoopGroup loops) throws Exception {
        return StatusProbe.query(
                route,
                host,
                port,
                SharedConstants.getCurrentVersion().protocolVersion(),
                loops,
                6500,
                buf -> ClientboundStatusResponsePacket.STREAM_CODEC.decode(buf).status());
    }

    private static StatusProbe.Result<ServerStatus> legacy(
            Route route, ServerAddress address, EventLoopGroup loops) throws Exception {
        var result = new CompletableFuture<ServerStatus>();
        var pinger = new LegacyServerPinger(address, (protocol, version, motd, players, max) ->
                result.complete(PlatformStatus.legacy(motd, version, players, max)));
        var bootstrap = new Bootstrap()
                .group(loops)
                .channel(NioSocketChannel.class)
                .option(ChannelOption.CONNECT_TIMEOUT_MILLIS, 3000)
                .handler(pinger);
        Channel channel = route.connect(bootstrap).channel();
        channel.closeFuture().addListener(f -> result.completeExceptionally(new EOFException()));
        try {
            return new StatusProbe.Result<>(result.get(3500, TimeUnit.MILLISECONDS), -1);
        } finally {
            channel.close();
        }
    }

    private void apply(ServerData data, StatusProbe.Result<ServerStatus> result) {
        ServerStatus status = result.status();
        try {
            data.motd = ComponentUtils.resolve(MOTD, status.description());
        } catch (CommandSyntaxException ex) {
            data.motd = Component.empty();
        }
        data.protocol = status.version().map(ServerStatus.Version::protocol).orElse(0);
        data.version = status.version()
                .<Component>map(version -> Component.literal(version.name()))
                .orElseGet(() -> Component.translatable("multiplayer.status.old"));
        data.players = status.players().orElse(null);
        if (data.players == null) {
            data.status = Component.translatable("multiplayer.status.unknown");
            data.playerList = List.of();
        } else {
            data.status = ServerStatusPinger.formatPlayerCount(data.players.online(), data.players.max());
            data.playerList = playerNames(data.players);
        }
        PlatformStatus.apply(status, data);
        data.ping = result.millis();
        data.setState(
                data.protocol == SharedConstants.getCurrentVersion().protocolVersion()
                        ? ServerData.State.SUCCESSFUL
                        : ServerData.State.INCOMPATIBLE);
        byte[] icon = status.favicon().map(ServerStatus.Favicon::iconBytes).orElse(null);
        if (!Arrays.equals(icon, data.getIconBytes())) {
            byte[] validated = icon == null ? null : ServerData.validateIcon(icon);
            if (!Arrays.equals(validated, data.getIconBytes())) {
                data.setIconBytes(validated);
                iconsChanged = true;
            }
        }
    }

    private static List<Component> playerNames(ServerStatus.Players players) {
        List<Component> names = new ArrayList<>();
        for (var player : players.sample()) {
            names.add(player.equals(MinecraftServer.ANONYMOUS_PLAYER_PROFILE)
                    ? Component.translatable("multiplayer.status.anonymous_player")
                    : Component.literal(player.name()));
        }
        if (!names.isEmpty() && names.size() < players.online()) {
            names.add(Component.translatable("multiplayer.status.and_more", players.online() - names.size()));
        }
        return names;
    }
}
