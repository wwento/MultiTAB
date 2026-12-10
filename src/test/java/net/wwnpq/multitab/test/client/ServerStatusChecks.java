package net.wwnpq.multitab.test.client;


import static net.wwnpq.multitab.test.LocalNetwork.*;
import static net.wwnpq.multitab.test.client.ClientFixture.*;
import static net.wwnpq.multitab.test.client.Smoke.check;

import net.minecraft.client.*;
import net.minecraft.client.gui.*;
import net.minecraft.client.gui.components.*;
import net.minecraft.client.gui.screens.*;
import net.minecraft.client.gui.screens.multiplayer.*;
import net.minecraft.client.multiplayer.*;
import net.minecraft.client.resources.server.*;
import net.minecraft.network.chat.*;
import net.wwnpq.multitab.gui.DirectoryView;
import net.wwnpq.multitab.multiplayer.MultiplayerState;
import net.wwnpq.multitab.multiplayer.ServerAssignment;
import net.wwnpq.multitab.net.ServerPings;
import net.wwnpq.multitab.proxy.ProxyProfile;
import net.wwnpq.multitab.proxy.ProxyProtocol;
import net.wwnpq.multitab.test.LocalNetwork.*;

import java.io.*;
import java.lang.reflect.*;
import java.nio.file.*;
import java.util.*;

final class ServerStatusChecks {
    private final ClientFixture fixture;

    ServerStatusChecks(ClientFixture fixture) {
        this.fixture = fixture;
    }

    void renderQueuedServers() throws Exception {
        int protocol = net.minecraft.SharedConstants.getCurrentVersion().protocolVersion();
        try (var peer =
                new Peer(
                        10,
                        socket ->
                                serveStatus(
                                        socket,
                                        "127.0.0.1",
                                        socket.getLocalPort(),
                                        "ok",
                                        protocol))) {
            var disk = new ServerList(fixture.mc);
            for (int i = 0; i < 30; i++) {
                disk.add(
                        new ServerData(
                                "Server " + i, "127.0.0.1:" + peer.port(), ServerData.Type.OTHER),
                        false);
            }
            disk.save();
            MultiplayerState.selectedFolderId = "";
            fixture.gui.setScreen(new JoinMultiplayerScreen(null));
            for (int pass = 0; pass < 2; pass++) {
                var screen = (JoinMultiplayerScreen) fixture.gui.screen();
                var rows =
                        ((DirectoryView) screen)
                                .tabsList().children().stream()
                                        .filter(
                                                ServerSelectionList.OnlineServerEntry.class
                                                        ::isInstance)
                                        .map(ServerSelectionList.OnlineServerEntry.class::cast)
                                        .toList();
                check(rows.size() == 30, "multiplayer loaded 30 saved rows");
                screen.tick();
                var drawing = WidgetDrawing.create();
                // Draw before draining callbacks so completed workers still occupy their slots for this frame.
                for (var row : rows) row.extractContent(drawing, -100, -100, false, 0f);
                check(
                        rows.stream()
                                                .filter(
                                                        r ->
                                                                r.getServerData().state()
                                                                        == ServerData.State.INITIAL)
                                                .count()
                                        == 24
                                && drawing.statusTexts.size() == 30,
                        "renders all waiting and active rows on pass " + pass);
                long deadline =
                        System.nanoTime() + java.util.concurrent.TimeUnit.SECONDS.toNanos(12);
                while (rows.stream()
                                .anyMatch(
                                        r ->
                                                r.getServerData().state()
                                                        != ServerData.State.SUCCESSFUL)
                        && System.nanoTime() < deadline) {
                    drain();
                    screen.tick();
                    Thread.sleep(2);
                }
                check(
                        rows.stream()
                                .allMatch(
                                        r ->
                                                r.getServerData().state()
                                                        == ServerData.State.SUCCESSFUL),
                        "every queued server received its status");
                var complete = WidgetDrawing.create();
                for (var row : rows) row.extractContent(complete, -100, -100, false, 0f);
                check(
                        complete.statusTexts.size() == 30
                                && complete.statusTexts.stream()
                                        .allMatch(s -> s.contains("3") && s.contains("20")),
                        "draws returned player counts for all 30 servers");
                if (pass == 0)
                    press(screen, Component.translatable("selectServer.refresh").getString());
            }
            peer.await();
        } finally {
            fixture.gui.setScreen(null);
        }
    }

    void retryStatus() throws Exception {
        var attempts = new java.util.concurrent.atomic.AtomicInteger();
        int version = net.minecraft.SharedConstants.getCurrentVersion().protocolVersion();
        try (var server =
                new Peer(
                        2,
                        s -> {
                            s.setSoTimeout(15000);
                            if (attempts.getAndIncrement() == 0) {
                                var input = new DataInputStream(s.getInputStream());
                                var hello = packet(input);
                                varint(hello);
                                varint(hello);
                                require(
                                        utf(hello)
                                                .equals(
                                                        net.wwnpq.multitab.platform.PlatformStatus
                                                                .handshakeHost("127.0.0.1")),
                                        "first status handshake uses loader hostname");
                                packet(input);
                                while (input.read() != -1) {}
                            } else serveStatus(s, "127.0.0.1", s.getLocalPort(), "plain", version);
                        })) {
            var row = new ServerData("Retry", "127.0.0.1:" + server.port(), ServerData.Type.OTHER);
            var pings = new ServerPings(() -> {});
            pings.request(row);
            long until = System.nanoTime() + java.util.concurrent.TimeUnit.SECONDS.toNanos(16);
            while (row.state() == ServerData.State.PINGING && System.nanoTime() < until) {
                drain();
                Thread.sleep(10);
            }
            server.await();
            check(
                    row.state() == ServerData.State.SUCCESSFUL && attempts.get() == 2,
                    "silent status request retries once with vanilla hostname");
        }
    }

    void refresh(String protocol) throws Exception {
        int currentProtocol = net.minecraft.SharedConstants.getCurrentVersion().protocolVersion();
        var attempt = new java.util.concurrent.atomic.AtomicInteger();
        try (var server =
                        new Peer(
                                2,
                                s ->
                                        serveStatus(
                                                s,
                                                VHOST,
                                                25577,
                                                "ok",
                                                attempt.getAndIncrement() == 0
                                                        ? 123
                                                        : currentProtocol));
                var proxy =
                        new Peer(
                                2,
                                s ->
                                        proxy(
                                                s,
                                                protocol,
                                                server.port(),
                                                VHOST,
                                                25577,
                                                false,
                                                false))) {
            var profile =
                    new ProxyProfile(
                            UUID.randomUUID().toString(),
                            "Refresh " + protocol,
                            ProxyProtocol.valueOf(protocol),
                            "127.0.0.1",
                            proxy.port(),
                            "",
                            "");
            MultiplayerState.store().update(d -> d.put(profile));
            var disk = new ServerList(fixture.mc);
            disk.load();
            var data = disk.get(0);
            ServerAssignment.of(data).tabsAssign("", profile.id());
            disk.save();
            MultiplayerState.selectedFolderId = "";
            fixture.gui.setScreen(new JoinMultiplayerScreen(null));
            for (int i = 0; i < 2; i++) {
                var screen = (JoinMultiplayerScreen) fixture.gui.screen();
                var row = screen.getServers().get(0);
                long deadline =
                        System.nanoTime() + java.util.concurrent.TimeUnit.SECONDS.toNanos(12);
                do {
                    screen.tick();
                    Runnable callback;
                    while ((callback = tasks.poll()) != null) callback.run();
                    Thread.sleep(5);
                } while (row.state() == ServerData.State.PINGING && System.nanoTime() < deadline);
                check(
                        row.state()
                                        == (i == 0
                                                ? ServerData.State.INCOMPATIBLE
                                                : ServerData.State.SUCCESSFUL)
                                && row.protocol == (i == 0 ? 123 : currentProtocol)
                                && row.players.online() == 3
                                && row.ping >= 0
                                && row.motd.getString().equals("Test MOTD"),
                        (i == 0 ? "initial status " : "refresh status ")
                                + protocol
                                + " ("
                                + row.state()
                                + ")");
                if (i == 0)
                    press(screen, Component.translatable("selectServer.refresh").getString());
            }
            server.await();
            proxy.await();
            fixture.gui.setScreen(null);
        }
    }
}
