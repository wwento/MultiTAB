package net.wwnpq.multitab.mixin;

import io.netty.bootstrap.Bootstrap;
import io.netty.channel.ChannelFuture;

import net.minecraft.network.Connection;
import net.wwnpq.multitab.net.Route;
import net.wwnpq.multitab.net.Routes;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;

import java.net.InetAddress;

@Mixin(Connection.class)
abstract class ConnectionMixin {
    @Redirect(
            method = "connect",
            at =
                    @At(
                            value = "INVOKE",
                            target =
                                    "Lio/netty/bootstrap/Bootstrap;connect(Ljava/net/InetAddress;I)Lio/netty/channel/ChannelFuture;"))
    private static ChannelFuture tabs$connect(Bootstrap bootstrap, InetAddress address, int port) {
        // ConnectScreen passes vanilla the proxy IP. The route carries the unresolved server hostname into Netty.
        Route route = Routes.currentGameRoute();
        return route == null ? bootstrap.connect(address, port) : route.connectForLogin(bootstrap);
    }
}
