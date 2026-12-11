package net.wwnpq.multitab.mixin;

import net.minecraft.client.gui.screens.multiplayer.ServerSelectionList;
import net.minecraft.client.multiplayer.ServerList;
import net.wwnpq.multitab.gui.FilteredList;
import net.wwnpq.multitab.multiplayer.MultiplayerState;
import net.wwnpq.multitab.multiplayer.ServerAssignment;

import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;

import java.util.Collections;
import java.util.List;

@Mixin(ServerSelectionList.class)
abstract class ServerSelectionListMixin implements FilteredList {
    @Unique private int tabs$count;

    public int tabsOnlineCount() {
        return tabs$count;
    }

    @Shadow
    protected abstract void refreshEntries();

    public void tabsRefresh() {
        refreshEntries();
    }

    @Shadow @Final private List<ServerSelectionList.OnlineServerEntry> onlineServers;

    public void tabsSwap(ServerList servers, ServerSelectionList.OnlineServerEntry from,
                         ServerSelectionList.OnlineServerEntry to) {
        int a = onlineServers.indexOf(from), b = onlineServers.indexOf(to);
        servers.swap(a, b);
        // Vanilla swaps the visible rows. Switching tabs rebuilds them from this list.
        Collections.swap(onlineServers, a, b);
    }

    @Redirect(
            method = "refreshEntries",
            at =
                    @At(
                            value = "FIELD",
                            target =
                                    "Lnet/minecraft/client/gui/screens/multiplayer/ServerSelectionList;onlineServers:Ljava/util/List;"))
    private List<ServerSelectionList.OnlineServerEntry> tabs$filter(ServerSelectionList list) {
        if (MultiplayerState.selectedFolderId.isEmpty()) {
            tabs$count = onlineServers.size();
            return onlineServers;
        }
        var data = MultiplayerState.store().snapshot();
        var matching =
                onlineServers.stream()
                        .filter(
                                e ->
                                        data.contains(
                                                MultiplayerState.selectedFolderId,
                                                ServerAssignment.of(e.getServerData()).tabsFolder()))
                        .toList();
        tabs$count = matching.size();
        return matching;
    }
}
