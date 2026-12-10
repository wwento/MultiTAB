package net.wwnpq.multitab.net;

import net.minecraft.client.multiplayer.resolver.*;
import net.wwnpq.multitab.config.ConfigStore;
import net.wwnpq.multitab.multiplayer.MultiplayerState;
import net.wwnpq.multitab.proxy.ProxyProfile;

import java.io.IOException;
import java.net.*;
import java.util.function.Supplier;

public final class Routes {
    private static final AddressCheck RULES = AddressCheck.createFromService();
    private static final ThreadLocal<Route> GAME_ROUTE = new ThreadLocal<>();

    public static Route currentGameRoute() {
        return GAME_ROUTE.get();
    }

    public static Route resolve(ServerAddress address, String profileId)
            throws IOException {
        if (!ServerAddress.isValidAddress(address.toString())
                || address.getPort() < 1
                || !RULES.isAllowed(address))
            throw new UnknownHostException("Invalid or blocked server");
        if (profileId.isEmpty()) {
            var vanilla = ServerNameResolver.DEFAULT.resolveAddress(address);
            if (!SrvLookup.eligible(address)
                    || vanilla.isPresent() && vanilla.get().getPort() != 25565)
                return new Route(
                        vanilla.orElseThrow(() -> new UnknownHostException(address.getHost()))
                                .asInetSocketAddress(),
                        null,
                        null);
            var redirected = SrvLookup.resolve(address, null);
            if (!RULES.isAllowed(redirected)) throw new UnknownHostException("Blocked redirect");
            var target =
                    redirected == address
                            ? vanilla
                            : ServerAddressResolver.SYSTEM.resolve(redirected);
            var resolved =
                    target.filter(RULES::isAllowed)
                            .orElseThrow(() -> new UnknownHostException(address.getHost()));
            return new Route(resolved.asInetSocketAddress(), null, null);
        }
        var profile = requireProfile(MultiplayerState.store(), profileId);
        var target = SrvLookup.resolve(address, profile);
        if (!RULES.isAllowed(address) || !RULES.isAllowed(target))
            throw new UnknownHostException("Blocked server");
        return Route.proxied(target.getHost(), target.getPort(), profile);
    }

    static ProxyProfile requireProfile(ConfigStore store, String id) throws NetworkIssue.Failure {
        if (!store.available()) throw new NetworkIssue.Failure(NetworkIssue.CONFIG_UNAVAILABLE);
        try {
            return store.snapshot().profile(id);
        } catch (IllegalArgumentException missing) {
            throw new NetworkIssue.Failure(NetworkIssue.MISSING);
        }
    }

    public static <T> T duringGameConnect(Route route, Supplier<T> connect) {
        GAME_ROUTE.set(route);
        try {
            return connect.get();
        } finally {
            GAME_ROUTE.remove();
        }
    }
}
