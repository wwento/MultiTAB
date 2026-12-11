package net.wwnpq.multitab.mixin;

import static net.wwnpq.multitab.MultiTabText.tr;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.components.*;
import net.minecraft.client.gui.layouts.HeaderAndFooterLayout;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.multiplayer.*;
import net.minecraft.client.multiplayer.*;
import net.minecraft.network.chat.Component;
import net.wwnpq.multitab.config.MultiTabConfig;
import net.wwnpq.multitab.config.ServerFolder;
import net.wwnpq.multitab.gui.DirectoryView;
import net.wwnpq.multitab.gui.EditFolderScreen;
import net.wwnpq.multitab.gui.FilteredList;
import net.wwnpq.multitab.gui.IconCatalog;
import net.wwnpq.multitab.gui.IconTab;
import net.wwnpq.multitab.gui.ProxyProfilesScreen;
import net.wwnpq.multitab.multiplayer.MultiplayerState;
import net.wwnpq.multitab.multiplayer.ServerAssignment;
import net.wwnpq.multitab.net.ServerPings;

import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;

import java.util.*;

@Mixin(JoinMultiplayerScreen.class)
abstract class JoinMultiplayerScreenMixin extends Screen implements DirectoryView {
    @Shadow protected ServerSelectionList serverSelectionList;
    @Shadow private ServerList servers;
    @Shadow(aliases = "selectButton") private Button joinButton;
    @Shadow private ServerData editingServer;

    @Shadow
    protected abstract void onSelectedChange();

    @Unique private final List<Button> tabs$buttons = new ArrayList<>();
    @Unique private final ServerPings tabs$pings = new ServerPings(() -> servers.save());
    @Unique private int tabs$page;
    @Unique private MultiTabConfig tabs$seen;
    @Unique private final Map<String, Integer> tabs$counts = new HashMap<>();
    @Unique private int tabs$nextPing;

    protected JoinMultiplayerScreenMixin(Component title) {
        super(title);
    }

    public ServerSelectionList tabsList() {
        return serverSelectionList;
    }

    public ServerPings tabsPings() {
        return tabs$pings;
    }

    @Redirect(
            method = "init",
            at =
                    @At(
                            value = "INVOKE",
                            target =
                                    "Lnet/minecraft/client/gui/layouts/HeaderAndFooterLayout;addTitleHeader(Lnet/minecraft/network/chat/Component;Lnet/minecraft/client/gui/Font;)V"))
    private void tabs$header(HeaderAndFooterLayout layout, Component title, Font font) {
        layout.setHeaderHeight(54);
        layout.addToHeader(
                new StringWidget(title, font), s -> s.alignVerticallyTop().paddingTop(9));
    }

    @Inject(method = "repositionElements", at = @At("TAIL"))
    private void tabs$layout(CallbackInfo ci) {
        var data = MultiplayerState.store().snapshot();
        if (!MultiplayerState.selectedFolderId.isEmpty() && data.folder(MultiplayerState.selectedFolderId) == null)
            MultiplayerState.selectedFolderId = "";
        if (tabs$seen == null || !tabs$seen.profiles().equals(data.profiles())) {
            tabs$pings.cancel();
            for (int i = 0; i < servers.size(); i++)
                servers.get(i).setState(ServerData.State.INITIAL);
        }
        tabs$seen = data;
        tabs$counts.clear();
        for (int i = 0; i < servers.size(); i++) {
            String folder = ServerAssignment.of(servers.get(i)).tabsFolder();
            if (!folder.isEmpty()) tabs$counts.merge(folder, 1, Integer::sum);
        }
        data.includeSubfolderCounts(tabs$counts);
        tabs$updateList();
        var ordered = data.tabs();
        int index = 0;
        for (int i = 0; i < ordered.size(); i++)
            if (ordered.get(i).id().equals(MultiplayerState.selectedFolderId)) index = i + 1;
        tabs$page = Math.max(0, index - 1) / tabs$columns();
        tabs$bar();
    }

    @Unique
    private int tabs$columns() {
        return Math.max(
                1,
                Math.min(3, (Math.min(width - 10, serverSelectionList.getRowWidth()) - 54) / 72));
    }

    @Unique
    private void tabs$updateList() {
        ((FilteredList) serverSelectionList).tabsRefresh();
        onSelectedChange();
        tabs$nextPing = 0;
    }

    @Unique
    private void tabs$bar() {
        for (Button button : tabs$buttons) removeWidget(button);
        tabs$buttons.clear();
        var data = MultiplayerState.store().snapshot();
        var ordered = data.tabs();
        int cols = tabs$columns(), pages = Math.max(1, (ordered.size() + cols - 1) / cols);
        tabs$page = Math.clamp(tabs$page, 0, pages - 1);
        int rowW = Math.min(width - 10, serverSelectionList.getRowWidth());
        int left = (width - rowW) / 2, right = left + rowW;
        int folderWidth =
                Math.max(
                        58,
                        Math.max(font.width(tr("folder.add")) + 12, font.width(tr("all")) + 27));
        tabs$button(
                left,
                3,
                folderWidth,
                tr("folder.add"),
                () -> minecraft.gui.setScreen(new EditFolderScreen(this, null)));
        int proxyWidth = Math.max(58, font.width(tr("proxies")) + 12);
        int besideFooter = joinButton.getX() + 308 + 4;
        boolean fitsFooter = besideFooter + proxyWidth <= width - 4;
        tabs$button(fitsFooter ? besideFooter : right - proxyWidth,
                fitsFooter ? joinButton.getY() : 3, proxyWidth, tr("proxies"),
                () -> minecraft.gui.setScreen(new ProxyProfilesScreen(this)));
        if (pages > 1) {
            tabs$button(
                    right - 18,
                    27,
                    18,
                    Component.literal("›"),
                    () -> {
                        tabs$page = (tabs$page + 1) % pages;
                        tabs$bar();
                    });
            right -= 20;
        }
        tabs$tab(left, folderWidth, null, -1);
        int first = tabs$page * cols, visible = Math.min(cols, ordered.size() - first);
        int x = left + folderWidth + 2;
        int available = right - x - Math.max(0, visible - 1) * 2;
        int[] widths = new int[visible], counts = new int[visible];
        int total = 0;
        for (int i = 0; i < visible; i++) {
            var folder = ordered.get(first + i);
            counts[i] = tabs$counts.getOrDefault(folder.id(), 0);
            int text = font.width(folder.name() + " (" + counts[i] + ")");
            widths[i] =
                    Math.clamp(
                            text
                                    + 25
                                    + (folder.pinned() ? 8 : 0)
                                    + (folder.id().equals(MultiplayerState.selectedFolderId) ? 22 : 0),
                            48,
                            137);
            total += widths[i];
        }
        while (total > available && visible > 0) {
            int widest = 0;
            for (int i = 1; i < visible; i++) if (widths[i] > widths[widest]) widest = i;
            widths[widest]--;
            total--;
        }
        for (int i = 0; i < visible; i++) {
            tabs$tab(x, widths[i], ordered.get(first + i), counts[i]);
            x += widths[i] + 2;
        }
    }

    @Unique
    private void tabs$tab(int x, int w, ServerFolder folder, int count) {
        String id = folder == null ? "" : folder.id();
        boolean current = id.equals(MultiplayerState.selectedFolderId);
        Runnable edit =
                current && folder != null
                        ? () -> minecraft.gui.setScreen(new EditFolderScreen(this, folder))
                        : null;
        Component name = folder == null ? tr("all") : Component.literal(folder.name());
        tabs$buttons.add(
                addRenderableWidget(
                        new IconTab(
                                x,
                                27,
                                w,
                                name,
                                IconCatalog.get(folder == null ? "book" : folder.icon()),
                                current,
                                folder != null && folder.pinned(),
                                count,
                                edit,
                                b -> tabs$selectFolder(id))));
    }

    @Unique
    private void tabs$selectFolder(String folderId) {
        if (folderId.equals(MultiplayerState.selectedFolderId)) return;
        tabs$pings.cancel();
        MultiplayerState.selectedFolderId = folderId;
        serverSelectionList.setSelected(null);
        serverSelectionList.setScrollAmount(0);
        tabs$updateList();
        tabs$bar();
    }

    @Unique
    private void tabs$button(int x, int y, int w, Component name, Runnable action) {
        var b =
                addRenderableWidget(
                        Button.builder(name, ignored -> action.run()).bounds(x, y, w, 20).build());
        tabs$buttons.add(b);
    }

    @Inject(method = "tick", at = @At("TAIL"))
    private void tabs$prefetch(CallbackInfo ci) {
        tabs$pings.tick();
        var rows = serverSelectionList.children();
        int limit = Math.min(rows.size(), tabs$nextPing + 32);
        while (tabs$nextPing < limit && tabs$pings.hasCapacity()) {
            var row = rows.get(tabs$nextPing++);
            if (row instanceof ServerSelectionList.OnlineServerEntry online)
                tabs$pings.request(online.getServerData());
        }
    }

    @Inject(method = "removed", at = @At("HEAD"))
    private void tabs$close(CallbackInfo ci) {
        tabs$pings.cancel();
    }

    @Inject(method = "editServerCallback", at = @At("HEAD"))
    private void tabs$edit(boolean accepted, CallbackInfo ci) {
        if (accepted
                && serverSelectionList.getSelected()
                        instanceof ServerSelectionList.OnlineServerEntry e)
            ServerAssignment.of(e.getServerData()).tabsCopy(editingServer);
    }
}
