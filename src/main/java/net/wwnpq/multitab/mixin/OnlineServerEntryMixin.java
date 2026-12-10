package net.wwnpq.multitab.mixin;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.multiplayer.*;
import net.minecraft.client.multiplayer.*;
import net.wwnpq.multitab.gui.DirectoryView;
import net.wwnpq.multitab.multiplayer.MultiplayerState;

import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ServerSelectionList.OnlineServerEntry.class)
abstract class OnlineServerEntryMixin {
    @Shadow @Final private ServerData serverData;
    @Shadow @Final private JoinMultiplayerScreen screen;

    @Shadow
    protected abstract void refreshStatus();

    @Unique private ServerData.State tabs$last;

    @Unique
    private DirectoryView tabs$view() {
        return (DirectoryView) screen;
    }

    @Inject(method = "extractContent", at = @At("HEAD"))
    private void tabs$status(
            GuiGraphicsExtractor graphics,
            int mx,
            int my,
            boolean hover,
            float delta,
            CallbackInfo ci) {
        tabs$view().tabsPings().request(serverData);
        if (tabs$last != serverData.state()) {
            refreshStatus();
            tabs$last = serverData.state();
        }
    }

    @Redirect(
            method = "extractContent",
            at =
                    @At(
                            value = "INVOKE",
                            target =
                                    "Lnet/minecraft/client/multiplayer/ServerData;state()Lnet/minecraft/client/multiplayer/ServerData$State;",
                            ordinal = 0))
    private ServerData.State tabs$pending(ServerData data) {
        // Vanilla starts a direct ping for INITIAL rows, including those still waiting in our queue.
        return data.state() == ServerData.State.INITIAL ? ServerData.State.PINGING : data.state();
    }

    @Redirect(
            method = {"extractContent", "mouseClicked", "keyPressed"},
            at =
                    @At(
                            value = "INVOKE",
                            target = "Lnet/minecraft/client/multiplayer/ServerList;size()I"))
    private int tabs$size(ServerList servers) {
        if (MultiplayerState.selectedFolderId.isEmpty()) return servers.size();
        return ((net.wwnpq.multitab.gui.FilteredList) tabs$view().tabsList()).tabsOnlineCount();
    }

    @Inject(method = "swap", at = @At("HEAD"), cancellable = true)
    private void tabs$swap(int from, int to, CallbackInfo ci) {
        if (MultiplayerState.selectedFolderId.isEmpty()) return;
        ci.cancel();
        var list = tabs$view().tabsList();
        if (to < 0
                || to >= list.children().size()
                || !(list.children().get(to)
                        instanceof ServerSelectionList.OnlineServerEntry other)) return;
        var servers = screen.getServers();
        int a = -1, b = -1;
        for (int i = 0; i < servers.size(); i++) {
            if (servers.get(i) == serverData) a = i;
            if (servers.get(i) == other.getServerData()) b = i;
        }
        if (a >= 0 && b >= 0) {
            servers.swap(a, b);
            list.updateOnlineServers(servers);
        }
    }
}
