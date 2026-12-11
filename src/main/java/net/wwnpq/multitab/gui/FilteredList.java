package net.wwnpq.multitab.gui;

import net.minecraft.client.gui.screens.multiplayer.ServerSelectionList.OnlineServerEntry;
import net.minecraft.client.multiplayer.ServerList;

public interface FilteredList {
    void tabsRefresh();

    int tabsOnlineCount();

    void tabsSwap(ServerList servers, OnlineServerEntry from, OnlineServerEntry to);
}
