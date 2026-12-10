package net.wwnpq.multitab.test.client;

import static net.wwnpq.multitab.test.LocalNetwork.serveStatus;
import static net.wwnpq.multitab.test.client.Smoke.check;

import net.minecraft.SharedConstants;
import net.minecraft.client.multiplayer.ServerData;
import net.wwnpq.multitab.net.ServerPings;
import net.wwnpq.multitab.test.LocalNetwork.Peer;

import java.util.ArrayList;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

final class PingLoad {
    static void run() throws Exception {
        int protocol = SharedConstants.getCurrentVersion().protocolVersion();
        var wireRequests = new AtomicInteger();
        var saves = new AtomicInteger();
        var pings = new ServerPings(saves::incrementAndGet);
        int batches = 20;
        try (var peer =
                new Peer(
                        batches,
                        socket -> {
                            wireRequests.incrementAndGet();
                            serveStatus(
                                    socket, "127.0.0.1", socket.getLocalPort(), "icon", protocol);
                        })) {
            var rows = new ArrayList<ServerData>();
            for (int i = 0; i < 120; i++)
                rows.add(
                        new ServerData(
                                "Row " + i, "127.0.0.1:" + peer.port(), ServerData.Type.OTHER));
            long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(25);
            for (int batch = 0; batch < batches; batch++) {
                rows.forEach(pings::request);
                check(
                        rows.stream().filter(r -> r.state() == ServerData.State.PINGING).count()
                                == 6,
                        "six rows admitted in refresh batch " + batch);
                while (!pings.hasCapacity() && System.nanoTime() < deadline) {
                    ClientFixture.drain();
                    Thread.sleep(2);
                }
                check(pings.hasCapacity(), "network workers released");
                pings.tick();
            }
            peer.await();
            pings.cancel();
            check(
                    rows.stream()
                            .allMatch(
                                    r ->
                                            r.state() == ServerData.State.SUCCESSFUL
                                                    && r.getIconBytes() != null),
                    "120 rows received status, pong and favicon");
            check(
                    wireRequests.get() == 20 && saves.get() == 1,
                    "20 wire exchanges and one catalog save for 120 updated rows");
        }
        try (var stalled =
                new Peer(
                        socket ->
                                socket.getInputStream()
                                        .transferTo(java.io.OutputStream.nullOutputStream()))) {
            var rows = new ArrayList<ServerData>();
            for (int i = 0; i < 3000; i++) {
                var row =
                        new ServerData(
                                "Queued", "127.0.0.1:" + stalled.port(), ServerData.Type.OTHER);
                rows.add(row);
                pings.request(row);
            }
            check(
                    rows.stream().filter(r -> r.state() == ServerData.State.PINGING).count() == 6,
                    "3000 slow rows stay within six active requests");
            pings.cancel();
            check(
                    rows.stream().allMatch(r -> r.state() == ServerData.State.INITIAL),
                    "cancel returns all 3000 rows to initial state");
            ClientFixture.drain();
        }
    }
}
