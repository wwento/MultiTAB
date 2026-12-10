package net.wwnpq.multitab.mixin;

import io.netty.channel.Channel;
import io.netty.channel.ChannelFuture;

import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.multiplayer.resolver.*;
import net.minecraft.client.resources.server.DownloadedPackSource;
import net.minecraft.client.resources.server.ServerPackManager;
import net.minecraft.network.Connection;
import net.minecraft.server.network.EventLoopGroupHolder;
import net.wwnpq.multitab.multiplayer.ServerAssignment;
import net.wwnpq.multitab.net.Route;
import net.wwnpq.multitab.net.Routes;
import net.wwnpq.multitab.net.SessionWeb;

import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;

import java.io.IOException;
import java.net.*;
import java.util.Optional;

@Mixin(targets = "net.minecraft.client.gui.screens.ConnectScreen$1")
abstract class ServerConnectThreadMixin {
    @Shadow @Final private ServerData val$server;
    @Unique private Route tabs$route;
    @Unique private Channel tabs$channel;

    @Redirect(
            method = "run",
            at =
                    @At(
                            value = "INVOKE",
                            target =
                                    "Lnet/minecraft/client/multiplayer/resolver/ServerNameResolver;resolveAddress(Lnet/minecraft/client/multiplayer/resolver/ServerAddress;)Ljava/util/Optional;"))
    private Optional<ResolvedServerAddress> tabs$resolve(
            ServerNameResolver resolver, ServerAddress address) throws IOException {
        String id = ServerAssignment.of(val$server).tabsProfile();
        if (id.isEmpty() && address.getPort() != 25565) return resolver.resolveAddress(address);
        tabs$route = Routes.resolve(address, id);
        return Optional.of(
                ResolvedServerAddress.from(
                        InetSocketAddress.createUnresolved(address.getHost(), address.getPort())));
    }

    @Redirect(
            method = "run",
            at =
                    @At(
                            value = "INVOKE",
                            target =
                                    "Lnet/minecraft/network/Connection;connect(Ljava/net/InetSocketAddress;Lnet/minecraft/server/network/EventLoopGroupHolder;Lnet/minecraft/network/Connection;)Lio/netty/channel/ChannelFuture;"))
    private ChannelFuture tabs$connect(
            InetSocketAddress address, EventLoopGroupHolder loops, Connection connection) {
        ChannelFuture opened;
        if (tabs$route == null || tabs$route.profile() == null)
            opened =
                    Connection.connect(
                            tabs$route == null ? address : tabs$route.target(), loops, connection);
        else
            opened =
                    Routes.duringGameConnect(
                            tabs$route,
                            () -> Connection.connect(tabs$route.proxy(), loops, connection));
        tabs$channel = opened.channel();
        return opened;
    }

    @Redirect(
            method = "run",
            at =
                    @At(
                            value = "INVOKE",
                            target =
                                    "Lnet/minecraft/client/resources/server/DownloadedPackSource;configureForServerControl(Lnet/minecraft/network/Connection;Lnet/minecraft/client/resources/server/ServerPackManager$PackPromptStatus;)V"))
    private void tabs$session(
            DownloadedPackSource packs,
            Connection connection,
            ServerPackManager.PackPromptStatus prompt)
            throws IOException {
        try {
            SessionWeb.attach(tabs$channel, tabs$route == null ? null : tabs$route.profile());
            packs.configureForServerControl(connection, prompt);
        } catch (IOException | RuntimeException ex) {
            tabs$channel.close();
            throw ex;
        }
    }
}
