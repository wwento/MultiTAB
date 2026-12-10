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
import net.minecraft.client.multiplayer.resolver.ServerAddress;
import net.minecraft.client.resources.server.*;
import net.minecraft.network.chat.*;
import net.minecraftforge.unsafe.UnsafeHacks;
import net.wwnpq.multitab.MultiTabText;
import net.wwnpq.multitab.multiplayer.MultiplayerState;
import net.wwnpq.multitab.multiplayer.ServerAssignment;
import net.wwnpq.multitab.net.SessionWeb;
import net.wwnpq.multitab.proxy.ProxyProfile;
import net.wwnpq.multitab.proxy.ProxyProtocol;
import net.wwnpq.multitab.test.LocalNetwork.*;

import java.io.*;
import java.lang.reflect.*;
import java.nio.file.*;
import java.util.*;

final class SessionRoutingChecks {
    private final ClientFixture fixture;

    SessionRoutingChecks(ClientFixture fixture) {
        this.fixture = fixture;
    }

    ConnectScreen startLogin(ProxyProfile profile) throws Exception {
        MultiplayerState.store().update(d -> d.put(profile));
        var data = new ServerData("fixture", VHOST + ":25577", ServerData.Type.OTHER);
        ServerAssignment.of(data).tabsAssign("", profile.id());
        var ctor = ConnectScreen.class.getDeclaredConstructor(Screen.class, Component.class);
        UnsafeHacks.setAccessible(ctor);
        var connect = ctor.newInstance(null, Component.empty());
        var start =
                ConnectScreen.class.getDeclaredMethod(
                        "connect",
                        Minecraft.class,
                        ServerAddress.class,
                        ServerData.class,
                        TransferState.class);
        UnsafeHacks.setAccessible(start);
        start.invoke(connect, fixture.mc, ServerAddress.parseString(data.ip), data, null);
        return connect;
    }

    void rejectedLogin() throws Exception {
        try (var gateway = new Peer(s -> proxy(s, "SOCKS5", 0, VHOST, 25577, false, true))) {
            var profile =
                    new ProxyProfile(
                            UUID.randomUUID().toString(),
                            "Reject",
                            ProxyProtocol.SOCKS5,
                            "127.0.0.1",
                            gateway.port(),
                            "",
                            "");
            startLogin(profile);
            gateway.await();
            long until = System.nanoTime() + java.util.concurrent.TimeUnit.SECONDS.toNanos(4);
            while (!(fixture.gui.screen() instanceof DisconnectedScreen) && System.nanoTime() < until) {
                Runnable task;
                while ((task = tasks.poll()) != null) task.run();
                Thread.sleep(5);
            }
            check(
                    fixture.gui.screen() instanceof DisconnectedScreen,
                    "proxy refusal opens game disconnect screen");
            var detailsField = DisconnectedScreen.class.getDeclaredField("details");
            UnsafeHacks.setAccessible(detailsField);
            var details =
                    (net.minecraft.network.DisconnectionDetails) detailsField.get(fixture.gui.screen());
            check(
                    details.reason()
                            .getString()
                            .contains(MultiTabText.tr("network.tunnel_refused").getString()),
                    "login shows tunnel refusal reason");
            fixture.gui.setScreen(null);
        }
    }

    void login(String protocol) throws Exception {
        try (var server =
                        new Peer(
                                s -> {
                                    var input = new DataInputStream(s.getInputStream());
                                    handshake(input, VHOST, 25577, 2);
                                    var hello = packet(input);
                                    require(
                                            varint(hello) == 0 && utf(hello).equals("TestPlayer"),
                                            "login start");
                                });
                var gateway =
                        new Peer(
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
                            protocol,
                            ProxyProtocol.valueOf(protocol),
                            "127.0.0.1",
                            gateway.port(),
                            "",
                            "");
            var connect = startLogin(profile);
            long deadline = System.nanoTime() + java.util.concurrent.TimeUnit.SECONDS.toNanos(12);
            while (!server.done.isDone()
                    && !gateway.done.isDone()
                    && System.nanoTime() < deadline) {
                connect.tick();
                Thread.sleep(10);
            }
            try {
                gateway.await();
                server.await();
            } catch (Exception e) {
                System.err.println("server=" + server.done + " proxy=" + gateway.done);
                for (var entry : Thread.getAllStackTraces().entrySet())
                    if (entry.getKey().getName().contains("Connector")
                            || entry.getKey().getName().contains("Netty"))
                        System.err.println(
                                entry.getKey() + " " + Arrays.toString(entry.getValue()));
                throw e;
            }
            check(true, "client login handshake and Login Start via " + protocol);
        }
    }

    void webDownloads() throws Exception {
        var archive = new ByteArrayOutputStream();
        try (var zip = new java.util.zip.ZipOutputStream(archive)) {
            zip.putNextEntry(new java.util.zip.ZipEntry("pack.mcmeta"));
            try (var in = MultiTabText.class.getResourceAsStream("/pack.mcmeta")) {
                in.transferTo(zip);
            }
            zip.closeEntry();
        }
        byte[] packBytes = archive.toByteArray(), skin;
        try (var in =
                Minecraft.class.getResourceAsStream("/assets/minecraft/textures/entity/player/wide/steve.png")) {
            skin = in.readAllBytes();
        }
        var id = UUID.randomUUID();
        var destinations = new ArrayDeque<>(List.of(VHOST, "assets.friends.invalid", VHOST, VHOST));
        try (var http =
                        new Peer(
                                4,
                                s -> {
                                    var input =
                                            new BufferedReader(
                                                    new InputStreamReader(s.getInputStream()));
                                    String first = input.readLine();
                                    require(first.startsWith("GET /"), "origin form");
                                    String line;
                                    while ((line = input.readLine()) != null && !line.isEmpty())
                                        require(
                                                !line.toLowerCase().contains("proxy-authorization"),
                                                "no proxy credentials at origin");
                                    var out = s.getOutputStream();
                                    if (first.contains("/server-resource.zip")) {
                                        out.write(
                                                "HTTP/1.1 302 Found\r\nLocation: http://assets.friends.invalid/archive.zip\r\nContent-Length: 0\r\nConnection: close\r\n\r\n"
                                                        .getBytes());
                                    } else {
                                        byte[] body =
                                                first.contains("/archive.zip")
                                                        ? packBytes
                                                        : first.contains("/skin")
                                                                ? skin
                                                                : "{\"ok\":true}".getBytes();
                                        out.write(
                                                ("HTTP/1.1 200 OK\r\nContent-Length: "
                                                                + body.length
                                                                + "\r\nConnection: close\r\n\r\n")
                                                        .getBytes());
                                        out.write(body);
                                    }
                                    out.flush();
                                });
                var gateway =
                        new Peer(
                                4,
                                s ->
                                        proxy(
                                                s,
                                                "SOCKS5",
                                                http.port(),
                                                destinations.remove(),
                                                80,
                                                true,
                                                false));
                var queue =
                        new net.minecraft.server.packs.DownloadQueue(
                                fixture.dir.toPath().resolve("pack-cache"))) {
            var owner = new io.netty.channel.embedded.EmbeddedChannel();
            var profile =
                    new ProxyProfile(
                            UUID.randomUUID().toString(),
                            "Web",
                            ProxyProtocol.SOCKS5,
                            "127.0.0.1",
                            gateway.port(),
                            "alex",
                            "secret");
            var startupProxy = SessionWeb.accountProxy(java.net.Proxy.NO_PROXY);
            var auth =
                    com.mojang.authlib.minecraft.client.MinecraftClient.unauthenticated(
                            startupProxy);
            SessionWeb.attach(owner, profile);
            try {
                set(Gui.class, fixture.gui, "toastManager", UnsafeHacks.newInstance(QuietToasts.class));
                var asset = java.net.URI.create("http://" + VHOST + "/server-resource.zip").toURL();
                var packs = fixture.mc.getDownloadedPackSource();
                set(DownloadedPackSource.class, packs, "minecraft", fixture.mc);
                var factory =
                        DownloadedPackSource.class.getDeclaredMethod(
                                "createDownloader",
                                net.minecraft.server.packs.DownloadQueue.class,
                                java.util.concurrent.Executor.class,
                                User.class,
                                java.net.Proxy.class);
                UnsafeHacks.setAccessible(factory);
                var downloader =
                        (PackDownloader)
                                factory.invoke(
                                        packs,
                                        queue,
                                        (java.util.concurrent.Executor) Runnable::run,
                                        fixture.mc.getUser(),
                                        java.net.Proxy.NO_PROXY);
                var response =
                        new java.util.concurrent.CompletableFuture<
                                net.minecraft.server.packs.DownloadQueue.BatchResult>();
                var hash = com.google.common.hash.Hashing.sha1().hashBytes(packBytes);
                downloader.download(
                        Map.of(
                                id,
                                new net.minecraft.server.packs.DownloadQueue.DownloadRequest(
                                        asset, hash)),
                        response::complete);
                var result = response.get(12, java.util.concurrent.TimeUnit.SECONDS);
                check(
                        result.failed().isEmpty()
                                && Arrays.equals(
                                        Files.readAllBytes(result.downloaded().get(id)), packBytes),
                        "vanilla queued server pack downloaded and hash verified through assigned"
                            + " SOCKS5");
                var obj =
                        auth.get(
                                java.net.URI.create("http://" + VHOST + "/auth").toURL(),
                                com.google.gson.JsonObject.class);
                check(obj.get("ok").getAsBoolean(), "authlib HTTP uses active route");
                var textures =
                        new net.minecraft.client.renderer.texture.SkinTextureDownloader(
                                java.net.Proxy.NO_PROXY, null, Runnable::run);
                var fetch =
                        textures.getClass()
                                .getDeclaredMethod("downloadSkin", Path.class, String.class);
                UnsafeHacks.setAccessible(fetch);
                var cached = fixture.dir.toPath().resolve("skin-fixture.png");
                try (var image =
                        (com.mojang.blaze3d.platform.NativeImage)
                                fetch.invoke(textures, cached, "http://" + VHOST + "/skin")) {
                    check(
                            image.getWidth() == 64 && image.getHeight() == 64
                                    && Arrays.equals(Files.readAllBytes(cached), skin),
                            "vanilla skin downloaded and decoded through the assigned proxy");
                }
                com.mojang.realmsclient.client.RealmsClientConfig.setProxy(fixture.mc.getProxy());
                check(
                        com.mojang.realmsclient.client.RealmsClientConfig.getProxy()
                                .equals(fixture.mc.getProxy()),
                        "Realms uses game session proxy");
                http.await();
                gateway.await();
            } finally {
                owner.close().syncUninterruptibly();
            }
            check(
                    com.mojang.realmsclient.client.RealmsClientConfig.getProxy()
                            == java.net.Proxy.NO_PROXY,
                    "Realms initialized during play restores its launcher proxy");
            check(
                    SessionWeb.proxy(java.net.Proxy.NO_PROXY) == java.net.Proxy.NO_PROXY,
                    "disconnect restores normal HTTP route");
        }
    }
}
