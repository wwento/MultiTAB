package net.wwnpq.multitab.gui;

import net.minecraft.client.gui.screens.multiplayer.ServerSelectionList;
import net.wwnpq.multitab.net.ServerPings;

public interface DirectoryView {
    ServerSelectionList tabsList();

    ServerPings tabsPings();
}
