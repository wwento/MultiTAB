package net.wwnpq.multitab.test.client;

import net.minecraft.SharedConstants;
import net.minecraft.client.gui.screens.multiplayer.JoinMultiplayerScreen;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.nbt.CompoundTag;
import net.wwnpq.multitab.gui.DirectoryView;
import net.wwnpq.multitab.multiplayer.ServerAssignment;
import net.wwnpq.multitab.proxy.ProxyProtocol;

import java.util.List;
import java.util.UUID;

public final class Smoke {
    public static void main(String[] args) throws Exception {
        SharedConstants.tryDetectVersion();
        ClassLoader loader = Smoke.class.getClassLoader();
        for (String name :
                List.of(
                        "net.minecraft.client.gui.screens.ManageServerScreen",
                        "net.minecraft.client.gui.screens.ConnectScreen$1",
                        "net.minecraft.network.Connection",
                        "net.minecraft.client.gui.screens.multiplayer.ServerSelectionList",
                        "net.minecraft.client.gui.screens.multiplayer.ServerSelectionList$OnlineServerEntry"))
            Class.forName(name, false, loader);
        check(DirectoryView.class.isAssignableFrom(JoinMultiplayerScreen.class), "screen linkage");
        var old = new CompoundTag();
        old.putString("ip", "localhost");
        var data = ServerData.read(old);
        check(ServerAssignment.of(data).tabsProfile().isEmpty(), "old server is direct");
        var f = UUID.randomUUID().toString();
        var p = UUID.randomUUID().toString();
        ServerAssignment.of(data).tabsAssign(f, p);
        var loaded = ServerData.read(data.write());
        check(
                ServerAssignment.of(loaded).tabsProfile().equals(p)
                        && ServerAssignment.of(loaded).tabsFolder().equals(f),
                "servers.dat round trip");
        check(
                f.equals(data.write().getStringOr("multitab_folder", "")),
                "folder UUID stored in multitab_folder");
        check(
                p.equals(data.write().getStringOr("multitab_proxy", "")),
                "proxy UUID stored in multitab_proxy");
        ServerAssignment.of(data).tabsAssign("", "");
        check(
                !data.write().contains("multitab_folder")
                        && !data.write().contains("multitab_proxy"),
                "unfiled direct servers omit both optional keys");
        var draft = new ServerData("copy", "localhost", ServerData.Type.OTHER);
        draft.copyFrom(loaded);
        check(ServerAssignment.of(draft).tabsProfile().equals(p), "edit preset");
        ServerAssignment.of(draft).tabsAssign("", "");
        check(ServerAssignment.of(loaded).tabsProfile().equals(p), "cancel isolates draft");
        loaded.copyNameIconFrom(draft);
        check(ServerAssignment.of(loaded).tabsProfile().isEmpty(), "unhide uses new assignment");
        net.minecraft.server.Bootstrap.bootStrap();
        var client = new ClientFixture();
        ClientLanguages.run(client);
        var systemTls = javax.net.ssl.SSLContext.getDefault();
        javax.net.ssl.SSLContext.setDefault(net.wwnpq.multitab.test.LocalNetwork.testTls());
        try {
            var screens = new MultiplayerScreenChecks(client);
            var status = new ServerStatusChecks(client);
            var routing = new SessionRoutingChecks(client);
            ClientAssetChecks.run(client, screens);
            routing.rejectedLogin();
            for (var protocol : ProxyProtocol.values()) {
                routing.login(protocol.name());
                status.refresh(protocol.name());
            }
            status.retryStatus();
            PingLoad.run();
            routing.webDownloads();
            status.renderQueuedServers();
        } finally {
            javax.net.ssl.SSLContext.setDefault(systemTls);
        }
        System.out.println("MULTITAB_SMOKE_OK");
    }

    static void check(boolean ok, String what) {
        if (!ok) throw new AssertionError(what);
    }
}
