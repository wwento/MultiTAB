package net.wwnpq.multitab.multiplayer;

import net.minecraft.client.multiplayer.ServerData;

public interface ServerAssignment {
    String tabsFolder();

    String tabsProfile();

    void tabsAssign(String folder, String profile);

    static ServerAssignment of(ServerData data) {
        return (ServerAssignment) (Object) data;
    }

    default void tabsCopy(ServerData source) {
        var a = of(source);
        tabsAssign(a.tabsFolder(), a.tabsProfile());
    }
}
