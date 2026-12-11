package net.wwnpq.multitab.test.client;

import static net.wwnpq.multitab.test.LocalNetwork.*;
import static net.wwnpq.multitab.test.client.ClientFixture.*;
import static net.wwnpq.multitab.test.client.Smoke.check;

import com.mojang.blaze3d.platform.InputConstants;

import net.minecraft.client.*;
import net.minecraft.client.gui.*;
import net.minecraft.client.gui.components.*;
import net.minecraft.client.gui.screens.*;
import net.minecraft.client.gui.screens.multiplayer.*;
import net.minecraft.client.multiplayer.*;
import net.minecraft.client.resources.server.*;
import net.minecraft.network.chat.*;
import net.minecraftforge.unsafe.UnsafeHacks;
import net.wwnpq.multitab.MultiTabText;
import net.wwnpq.multitab.config.ConfigStore;
import net.wwnpq.multitab.config.ServerFolder;
import net.wwnpq.multitab.gui.DirectoryView;
import net.wwnpq.multitab.gui.EditFolderScreen;
import net.wwnpq.multitab.gui.EditProxyScreen;
import net.wwnpq.multitab.gui.IconCatalog;
import net.wwnpq.multitab.gui.IconPicker;
import net.wwnpq.multitab.gui.IconTab;
import net.wwnpq.multitab.gui.ProxyHistoryScreen;
import net.wwnpq.multitab.gui.ProxyProfilesScreen;
import net.wwnpq.multitab.multiplayer.MultiplayerState;
import net.wwnpq.multitab.multiplayer.ServerAssignment;
import net.wwnpq.multitab.net.NetworkIssue;
import net.wwnpq.multitab.net.ProxyCheckService;
import net.wwnpq.multitab.proxy.ProxyCheckResult;
import net.wwnpq.multitab.test.LocalNetwork.*;

import java.io.*;
import java.lang.reflect.*;
import java.nio.file.*;
import java.util.*;

final class MultiplayerScreenChecks {
    private final ClientFixture fixture;

    MultiplayerScreenChecks(ClientFixture fixture) {
        this.fixture = fixture;
    }

    void checkLayout(JoinMultiplayerScreen join) throws Exception {
        Field tooltip = AbstractWidget.class.getDeclaredField("tooltip");
        UnsafeHacks.setAccessible(tooltip);
        for (int w : new int[] {320, 360, 854}) {
            join.resize(w, 240);
            var buttons = widgets(join, Button.class);
            var proxy =
                    buttons.stream()
                            .filter(b -> b.getMessage().equals(MultiTabText.tr("proxies")))
                            .findFirst()
                            .orElseThrow();
            var vanillaKeys =
                    List.of(
                            "selectServer.select",
                            "selectServer.direct",
                            "selectServer.add",
                            "selectServer.edit",
                            "selectServer.delete",
                            "selectServer.refresh",
                            "gui.back");
            int firstY = -1;
            for (int i = 0; i < vanillaKeys.size(); i++) {
                String label = Component.translatable(vanillaKeys.get(i)).getString();
                var button =
                        buttons.stream()
                                .filter(it -> it.getMessage().getString().equals(label))
                                .findFirst()
                                .orElseThrow();
                if (i == 0) firstY = button.getY();
                int expectedWidth = i < 3 ? 100 : 74, column = i < 3 ? i : i - 3;
                check(
                        button.getWidth() == expectedWidth
                                && button.getX() == (w - 308) / 2 + column * (expectedWidth + 4)
                                && button.getY() == firstY + (i < 3 ? 0 : 24),
                        "vanilla footer geometry " + w + " " + label);
            }
            var create =
                    buttons.stream()
                            .filter(it -> it.getMessage().equals(MultiTabText.tr("folder.add")))
                            .findFirst()
                            .orElseThrow();
            check(
                    create.getWidth() == widgets(join, IconTab.class).getFirst().getWidth(),
                    "All and create folder have equal widths");
            check(
                    create.getBottom() <= 27
                            && create.getX() == widgets(join, IconTab.class).getFirst().getX(),
                    "create above All");
            check(
                    w == 854
                            ? proxy.getY() == firstY && proxy.getX() >= (w + 308) / 2 + 4
                            : proxy.getBottom() <= 27,
                    "responsive proxy position");
            int row = ((DirectoryView) join).tabsList().getRowWidth(), left = (w - row) / 2;
            var tabs = buttons.stream().filter(b -> b.getY() == 27).toList();
            check(
                    tabs.stream().allMatch(b -> b.getX() >= left && b.getRight() <= left + row),
                    "tabs match list width");
            for (var tab : tabs)
                check(((WidgetTooltipHolder) tooltip.get(tab)).get() == null, "tab has no tooltip");
        }
        join.resize(360, 240);
    }

    void proxyScreens(JoinMultiplayerScreen join, String id) throws Exception {
        press(join, MultiTabText.tr("proxies").getString());
        var realMenu = (ProxyProfilesScreen) fixture.gui.screen();
        press(realMenu, MultiTabText.tr("proxy.create").getString());
        var pasted = widgets(fixture.gui.screen(), EditBox.class);
        pasted.getFirst().insertText("https://alex:s3cret@localhost:8443");
        pasted = widgets(fixture.gui.screen(), EditBox.class);
        check(
                pasted.get(0).getValue().equals("localhost")
                        && pasted.get(2).getValue().equals("8443")
                        && pasted.get(4).getValue().equals("s3cret"),
                "paste full URI into name before name length limit");
        pasted.get(1).setFocused(true);
        pasted.get(1).setValue("socks5://new:pw@localhost:1081");
        pasted.get(1).setFocused(false);
        check(
                pasted.get(2).getValue().equals("1081"),
                "typed address commits on leaving the input");
        pasted.get(1).insertText("127.0.0.1:8080:new:pass");
        pasted = widgets(fixture.gui.screen(), EditBox.class);
        check(
                pasted.get(1).getValue().equals("127.0.0.1")
                        && pasted.get(3).getValue().equals("new"),
                "paste four fields into host");

        check(!hasButton(fixture.gui.screen(), MultiTabText.tr("delete")), "new form omits delete");
        fixture.gui.screen().onClose();
        press(realMenu, MultiTabText.tr("edit.action").getString());
        check(
                hasButton(fixture.gui.screen(), MultiTabText.tr("delete"))
                        && widgets(fixture.gui.screen(), EditBox.class)
                                .getFirst()
                                .getValue()
                                .equals("Home"),
                "edit opens selected preset with delete");
        fixture.gui.screen().onClose();
        var jobs = new ArrayDeque<Runnable>();
        var answers =
                new ArrayDeque<>(
                        List.of(
                                new ProxyCheckResult(123, NetworkIssue.OK, 12, "NL"),
                                new ProxyCheckResult(124, NetworkIssue.PROXY_TIMEOUT, 3, "")));
        var service = new ProxyCheckService(jobs::add, p -> answers.remove());
        var menu = new ProxyProfilesScreen(join, service);
        fixture.gui.setScreen(menu);
        press(menu, MultiTabText.tr("check.action").getString());
        var busy =
                widgets(menu, Button.class).stream()
                        .filter(
                                btn ->
                                        btn.getMessage()
                                                .getString()
                                                .equals(
                                                        MultiTabText.tr("check.running")
                                                                .getString()))
                        .findFirst()
                        .orElseThrow();
        check(!busy.active, "pending check replaces button label");
        menu.onClose();
        menu = new ProxyProfilesScreen(join, service);
        fixture.gui.setScreen(menu);
        jobs.remove().run();
        drain();
        menu.tick();
        var action =
                widgets(menu, Button.class).stream()
                        .filter(btn -> btn.getY() == 240 - 78)
                        .findFirst()
                        .orElseThrow();
        check(
                action.active
                        && action.getMessage().getString().contains("Работает")
                        && action.getMessage().getStyle().getColor().getValue() == 0x94e7a5,
                "reopened menu shows green result on the same check action");
        var profileRow = widgets(menu, Button.class).stream()
                .filter(button -> button.getMessage().getString().equals("Home")).findFirst().orElseThrow();
        var profileFlags = WidgetDrawing.read(profileRow).regions;
        check(profileFlags.size() == 1, "checked profile draws one flag");
        var flag = profileFlags.getFirst();
        check(flag.texture().toString().equals("multitab:textures/flags/n.png") && flag.u() == 192
                        && flag.v() == 0 && flag.width() == 16 && flag.height() == 12
                        && flag.sourceWidth() == 32 && flag.sourceHeight() == 24
                        && flag.sheetWidth() == 384 && flag.sheetHeight() == 24,
                "Netherlands flag uses the correct tile and display size");
        press(menu, MultiTabText.tr("check.history").getString());
        var historyDrawing = WidgetDrawing.create();
        fixture.gui.screen().extractRenderState(historyDrawing, -1, -1, 0);
        check(historyDrawing.regions.equals(profileFlags), "history and profile render the same flag");
        check(
                fixture.gui.screen() instanceof ProxyHistoryScreen
                        && new ConfigStore(fixture.dir.toPath().resolve("config/multitab.json"))
                                .snapshot()
                                .history()
                                .get(id)
                                .getFirst()
                                .country()
                                .equals("NL"),
                "check recorded, history opens and country persists");
        fixture.gui.screen().onClose();
        var repeat =
                widgets(menu, Button.class).stream()
                        .filter(btn -> btn.getY() == 240 - 78)
                        .findFirst()
                        .orElseThrow();
        repeat.onPress(null);
        jobs.remove().run();
        drain();
        menu.tick();
        var failed =
                widgets(menu, Button.class).stream()
                        .filter(btn -> btn.getY() == 240 - 78)
                        .findFirst()
                        .orElseThrow();
        check(
                failed.active
                        && failed.getMessage().getString().contains("рукопожатие")
                        && failed.getMessage().getStyle().getColor().getValue() == 0xffaaa0,
                "failed check becomes a red retry action");
        menu.onClose();
    }

    void editTab(JoinMultiplayerScreen join, String title) throws Exception {
        var tab =
                widgets(join, IconTab.class).stream()
                        .filter(btn -> btn.getMessage().getString().equals(title))
                        .findFirst()
                        .orElseThrow();
        check(tab.getWidth() <= 137, "single folder has bounded width");
        var drawing = WidgetDrawing.read(tab);
        check(
                drawing.color(0xffffd477)
                        == MultiplayerState.store()
                                .snapshot()
                                .folder(MultiplayerState.selectedFolderId)
                                .pinned(),
                "bookmark drawn only for pinned folder");
        check(
                drawing.color(0xff96c9e6)
                        && drawing.color(0xffb5b5b5)
                        && drawing.images.size() == 2,
                "active underline and inline pencil drawn");
        var underline =
                drawing.fills.stream()
                        .filter(box -> box.color() == 0xff96c9e6)
                        .findFirst()
                        .orElseThrow();
        var divider =
                drawing.fills.stream()
                        .filter(box -> box.color() == 0xff242424)
                        .findFirst()
                        .orElseThrow();
        check(underline.x() + underline.w() == divider.x(), "underline stops at the edit divider");
        for (var box : drawing.fills)
            if (box.color() == 0xff46361c)
                check(
                        box.y() - tab.getY() == tab.getBottom() - box.y() - box.h(),
                        "bookmark is vertically centered");
        var mouse = new net.minecraft.client.input.MouseButtonInfo(0, 0);
        tab.onClick(
                new net.minecraft.client.input.MouseButtonEvent(
                        tab.getX() + 3, tab.getY() + 9, mouse),
                false);
        check(fixture.gui.screen() == join, "click on label keeps active tab open");
        tab.onClick(
                new net.minecraft.client.input.MouseButtonEvent(
                        tab.getRight() - 4, tab.getY() + 9, mouse),
                false);
        check(
                fixture.gui.screen() instanceof EditFolderScreen,
                "click on right edge of same widget edits folder");
    }

    void checkFolderPages(JoinMultiplayerScreen join) throws Exception {
        var added = new ArrayList<String>();
        for (int i = 0; i < 5; i++) {
            String id = UUID.randomUUID().toString();
            added.add(id);
            var f = new ServerFolder(id, "Sample " + i, "book", "", false);
            MultiplayerState.store().update(d -> d.put(f));
        }
        join.resize(320, 240);
        check(
                widgets(join, IconTab.class).size() == 4,
                "All plus three folders on smallest layout");
        press(join, "›");
        check(
                widgets(join, IconTab.class).size() == 3 && hasButton(join, MultiTabText.tr("all")),
                "All still accessible on last folder page");
        press(join, "Sample 4 (0)");
        var selected = widgets(join, IconTab.class).getLast();
        check(
                selected.keyPressed(
                                new net.minecraft.client.input.KeyEvent(
                                        com.mojang.blaze3d.platform.InputConstants.KEY_F2, 0, 0))
                        && fixture.gui.screen() instanceof EditFolderScreen,
                "keyboard edit of selected tab");
        fixture.gui.screen().onClose();
        for (String id : added) MultiplayerState.store().update(d -> d.deleteFolder(id));
        join.resize(360, 240);
    }

    private void checkServerOrder(JoinMultiplayerScreen join) throws Exception {
        var folder = new ServerFolder(UUID.randomUUID().toString(), "Order", "book", "", false);
        MultiplayerState.store().update(config -> config.put(folder));
        var a = new ServerData("A", "a.invalid", ServerData.Type.OTHER);
        var b = new ServerData("B", "b.invalid", ServerData.Type.OTHER);
        var c = new ServerData("C", "c.invalid", ServerData.Type.OTHER);
        var servers = join.getServers();
        ServerAssignment.of(a).tabsAssign(folder.id(), "");
        ServerAssignment.of(c).tabsAssign(folder.id(), "");
        for (var data : List.of(a, b, c)) servers.add(data, false);
        var list = ((DirectoryView) join).tabsList();
        list.updateOnlineServers(servers);
        join.resize(360, 240);
        var down = new net.minecraft.client.input.KeyEvent(InputConstants.KEY_DOWN, 0, InputConstants.MOD_SHIFT);
        var first = (ServerSelectionList.OnlineServerEntry) list.children().getFirst();
        list.setSelected(first);
        check(first.keyPressed(down), "Shift+Down moves a server in All");
        press(join, "Order (2)");
        press(join, MultiTabText.tr("all").getString());
        var displayed = (ServerSelectionList.OnlineServerEntry) list.children().getFirst();
        check(displayed.getServerData() == b, "All keeps its new order after switching tabs");

        press(join, "Order (2)");
        first = (ServerSelectionList.OnlineServerEntry) list.children().getFirst();
        list.setSelected(first);
        check(first.keyPressed(down), "Shift+Down moves a server in a folder");
        check(list.getSelected() == list.children().get(1) && list.getSelected() == first,
                "moved folder row stays selected");
        var disk = new ServerList(fixture.mc);
        disk.load();
        check(List.of(disk.get(0).name, disk.get(1).name, disk.get(2).name).equals(List.of("B", "C", "A")),
                "folder move preserves the hidden server's position on disk");
        press(join, MultiTabText.tr("all").getString());
        for (var data : List.of(a, b, c)) servers.remove(data);
        servers.save();
        MultiplayerState.store().update(config -> config.deleteFolder(folder.id()));
        list.updateOnlineServers(servers);
        join.resize(360, 240);
    }

    void run() throws Exception {
        var join = new JoinMultiplayerScreen(null);
        fixture.gui.setScreen(join);
        for (String locale :
                List.of("en_us", "zh_cn", "hi_in", "es_es", "fr_fr", "ru_ru", "uk_ua")) {
            useBundledLabels(locale);
            join.resize(360, 240);
            checkLayout(join);
            press(join, MultiTabText.tr("folder.add").getString());
            check(
                    fixture.gui.screen().getTitle().equals(MultiTabText.tr("folder.new"))
                            && !fixture.gui.screen().getTitle().getString().startsWith("tabs."),
                    "localized folder screen " + locale);
            fixture.gui.screen().onClose();
            press(join, MultiTabText.tr("proxies").getString());
            check(
                    hasButton(fixture.gui.screen(), MultiTabText.tr("proxy.create")),
                    "localized proxy screen " + locale);
            fixture.gui.screen().onClose();
        }
        useBundledLabels("ru_ru");
        join.resize(360, 240);
        checkServerOrder(join);
        checkFolderPages(join);
        press(join, MultiTabText.tr("proxies").getString());
        check(
                hasButton(fixture.gui.screen(), MultiTabText.tr("proxy.create"))
                        && !hasButton(fixture.gui.screen(), MultiTabText.tr("edit.action")),
                "empty proxy menu only offers creation and back");
        fixture.gui.screen().onClose();
        press(join, MultiTabText.tr("folder.add").getString());
        var form = (EditFolderScreen) fixture.gui.screen();
        widgets(form, EditBox.class).getFirst().setValue("Friends");
        press(form, CommonComponents.GUI_DONE.getString());
        String folder = MultiplayerState.selectedFolderId;
        check(
                !folder.isEmpty()
                        && MultiplayerState.store()
                                .snapshot()
                                .folder(folder)
                                .name()
                                .equals("Friends"),
                "folder created via screen");
        press(join, Component.translatable("selectServer.add").getString());
        var editor = (ManageServerScreen) fixture.gui.screen();
        var fields = widgets(editor, EditBox.class);
        fields.get(0).setValue("💎".repeat(34));
        check(fields.get(0).getValue().equals("💎".repeat(32)), "server name Unicode limit");
        fields.get(0).setValue("Alpha");
        fields.get(1).setValue("friends.invalid:25577");
        press(editor, "+");
        var proxy = (EditProxyScreen) fixture.gui.screen();
        var pf = widgets(proxy, EditBox.class);
        pf.get(0).setValue("Home");
        pf.get(1).setValue("127.0.0.1");
        pf.get(2).setValue("1080");
        press(proxy, MultiTabText.tr("save").getString());
        check(
                fixture.gui.screen() == editor
                        && widgets(editor, EditBox.class).get(0).getValue().equals("Alpha"),
                "new preset preserves server draft");
        press(editor, CommonComponents.GUI_DONE.getString());
        var saved = join.getServers().get(0);
        String profile = ServerAssignment.of(saved).tabsProfile();
        check(
                ServerAssignment.of(saved).tabsFolder().equals(folder)
                        && MultiplayerState.store()
                                .snapshot()
                                .profile(profile)
                                .name()
                                .equals("Home"),
                "saved server has tab and preset");
        var disk = new ServerList(fixture.mc);
        disk.load();
        check(
                ServerAssignment.of(disk.get(0)).tabsProfile().equals(profile),
                "real servers.dat persisted");
        proxyScreens(join, profile);
        var list = ((DirectoryView) join).tabsList();
        list.setSelected(list.children().getFirst());
        press(join, Component.translatable("selectServer.edit").getString());
        editor = (ManageServerScreen) fixture.gui.screen();
        var cycle = widgets(editor, CycleButton.class).getLast();
        cycle.onPress(new net.minecraft.client.input.KeyEvent(0, 0, 0));
        press(editor, CommonComponents.GUI_CANCEL.getString());
        check(
                ServerAssignment.of(saved).tabsProfile().equals(profile),
                "cancel preserves saved preset");
        list.setSelected(list.children().getFirst());
        press(join, Component.translatable("selectServer.edit").getString());
        editor = (ManageServerScreen) fixture.gui.screen();
        widgets(editor, CycleButton.class)
                .getLast()
                .onPress(new net.minecraft.client.input.KeyEvent(0, 0, 0));
        press(editor, CommonComponents.GUI_DONE.getString());
        disk.load();
        check(ServerAssignment.of(disk.get(0)).tabsProfile().isEmpty(), "edited preset persisted");
        editTab(join, "Friends (1)");
        var editingFolder = (EditFolderScreen) fixture.gui.screen();
        widgets(editingFolder, EditBox.class).getFirst().setValue("Ж".repeat(30));
        check(
                widgets(editingFolder, EditBox.class).getFirst().getValue().length() == 24,
                "live name limit");
        var save =
                widgets(editingFolder, Button.class).stream()
                        .filter(b -> b.getMessage().equals(CommonComponents.GUI_DONE))
                        .findFirst()
                        .orElseThrow();
        var delete =
                widgets(editingFolder, Button.class).stream()
                        .filter(b -> b.getMessage().equals(MultiTabText.tr("delete")))
                        .findFirst()
                        .orElseThrow();
        var cancel =
                widgets(editingFolder, Button.class).stream()
                        .filter(b -> b.getMessage().equals(CommonComponents.GUI_CANCEL))
                        .findFirst()
                        .orElseThrow();
        check(
                delete.getY() == save.getY() && cancel.getY() >= save.getBottom(),
                "Done and Delete share a row, Cancel below");
        widgets(editingFolder, EditBox.class).getFirst().setValue("Pinned");
        press(editingFolder, MultiTabText.tr("folder.pin").getString());
        press(editingFolder, MultiTabText.tr("folder.unpin").getString());
        press(editingFolder, MultiTabText.tr("folder.pin").getString());
        press(editingFolder, MultiTabText.tr("icon.choose").getString());
        var picker = (IconPicker) fixture.gui.screen();
        var search = widgets(picker, EditBox.class).getFirst();
        var tiles = widgets(picker, Button.class).stream().filter(btn -> btn.getY() == 54).toList();
        check(
                tiles.getFirst().getX() == search.getX()
                        && tiles.getLast().getRight() == search.getRight()
                        && tiles.stream().allMatch(tile -> tile.getWidth() == tile.getHeight()),
                "square icon tiles line up exactly with search edges");
        var tile = tiles.getFirst();
        var drawn = WidgetDrawing.read(tile);
        check(
                drawn.outlines.contains(
                                new WidgetDrawing.Box(
                                        tile.getX(),
                                        tile.getY(),
                                        tile.getWidth(),
                                        tile.getHeight(),
                                        0xffffd477))
                        && drawn.images.contains(
                                new WidgetDrawing.Box(
                                        tile.getX() + 2,
                                        tile.getY() + 2,
                                        tile.getWidth() - 4,
                                        tile.getHeight() - 4,
                                        0)),
                "current icon border covers the entire tile and item is centered");
        check(
                WidgetDrawing.read(tiles.get(1)).outlines.isEmpty(),
                "unselected icon has no selection border");
        press(picker, "›");
        widgets(picker, EditBox.class).getFirst().setValue("emerald");
        press(picker, IconCatalog.get("emerald").label().getString());
        press(editingFolder, CommonComponents.GUI_DONE.getString());
        var updated = MultiplayerState.store().snapshot().folder(folder);
        check(
                updated.pinned()
                        && updated.icon().equals("emerald")
                        && updated.name().equals("Pinned"),
                "rename pin and icon");
        press(join, MultiTabText.tr("folder.add").getString());
        form = (EditFolderScreen) fixture.gui.screen();
        widgets(form, EditBox.class).getFirst().setValue("Nested");
        press(form, CommonComponents.GUI_DONE.getString());
        check(
                MultiplayerState.store()
                                .snapshot()
                                .folder(MultiplayerState.selectedFolderId)
                                .parent()
                                .equals(folder)
                        && ((DirectoryView) join)
                                .tabsList().children().stream()
                                        .noneMatch(
                                                ServerSelectionList.OnlineServerEntry.class
                                                        ::isInstance),
                "nested tab filters server");
        press(join, "Pinned (1)");
        check(
                ((DirectoryView) join).tabsList().children().getFirst()
                        instanceof ServerSelectionList.OnlineServerEntry,
                "parent tab shows server");
        var sibling = new ServerFolder(UUID.randomUUID().toString(), "Other", "book", "", false);
        MultiplayerState.store().update(config -> config.put(sibling));
        editTab(join, "Pinned (1)");
        var parentChoice = widgets(fixture.gui.screen(), CycleButton.class).getFirst();
        parentChoice.onPress(new net.minecraft.client.input.KeyEvent(0, 0, 0));
        check(
                parentChoice.getValue().equals(sibling.id()),
                "another parent selected but not saved");
        press(fixture.gui.screen(), MultiTabText.tr("delete").getString());
        var confirm = fixture.gui.screen();
        press(confirm, CommonComponents.GUI_YES.getString());
        check(MultiplayerState.selectedFolderId.isEmpty(), "deletion returns to the saved parent");
        disk.load();
        check(
                disk.size() == 1 && MultiplayerState.store().snapshot().folder(folder) == null,
                "deleting folder preserves saved server");
        fixture.gui.setScreen(null);
    }
}
