package net.wwnpq.multitab.gui;

import static net.wwnpq.multitab.MultiTabText.tr;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.*;
import net.minecraft.client.gui.screens.*;
import net.minecraft.network.chat.*;
import net.wwnpq.multitab.config.EntryName;
import net.wwnpq.multitab.config.ServerFolder;
import net.wwnpq.multitab.multiplayer.MultiplayerState;

import java.util.*;

public final class EditFolderScreen extends Screen {
    private final Screen back;
    private final String id;
    private final ServerFolder previous;
    private String name, parent;
    private String icon;
    private boolean pinned;
    private EditBox input;
    private Component error = Component.empty();

    public EditFolderScreen(Screen back, ServerFolder current) {
        super(tr(current == null ? "folder.new" : "folder.edit"));
        this.back = back;
        previous = current;
        id = current != null ? current.id() : UUID.randomUUID().toString();
        name = current != null ? current.name() : "";
        parent = current != null ? current.parent() : MultiplayerState.selectedFolderId;
        icon = current != null ? current.icon() : "compass";
        pinned = current != null && current.pinned();
    }

    private int top() {
        return Math.max(23, (height - 156) / 2);
    }

    @Override
    protected void init() {
        int x = width / 2 - 125, y = top();
        input = addRenderableWidget(new EditBox(font, x, y + 12, 250, 20, tr("name")));
        input.setMaxLength(48);
        input.setValue(name);
        NameField.limit(input, EntryName.MAX_LENGTH, s -> name = s);
        var data = MultiplayerState.store().snapshot();
        List<String> options = new ArrayList<>(List.of(""));
        for (var f : data.tabs()) if (!data.contains(id, f.id())) options.add(f.id());
        addRenderableWidget(
                CycleButton.<String>builder(
                                s ->
                                        s.isEmpty()
                                                ? tr("root")
                                                : Component.literal(data.path(data.folder(s))),
                                parent)
                        .withValues(options)
                        .create(x, y + 38, 250, 20, tr("parent"), (b, v) -> parent = v));
        addRenderableWidget(
                new IconTab(
                        x,
                        y + 63,
                        145,
                        tr("icon.choose"),
                        IconCatalog.get(icon),
                        false,
                        false,
                        -1,
                        null,
                        b -> minecraft.gui.setScreen(new IconPicker(this, icon, v -> icon = v))));
        addRenderableWidget(
                Button.builder(
                                tr(pinned ? "folder.unpin" : "folder.pin"),
                                b -> {
                                    pinned = !pinned;
                                    b.setMessage(tr(pinned ? "folder.unpin" : "folder.pin"));
                                })
                        .bounds(x + 149, y + 63, 101, 20)
                        .build());
        addRenderableWidget(
                Button.builder(CommonComponents.GUI_DONE, b -> commit(false))
                        .bounds(x, y + 113, previous != null ? 121 : 250, 20)
                        .build());
        addRenderableWidget(
                Button.builder(CommonComponents.GUI_CANCEL, b -> onClose())
                        .bounds(x, y + 137, 250, 20)
                        .build());
        if (previous != null) {
            addRenderableWidget(Button.builder(tr("delete"), button -> confirmDelete())
                    .bounds(x + 129, y + 113, 121, 20).build());
        }
        setInitialFocus(input);
    }

    private void confirmDelete() {
        minecraft.gui.setScreen(new ConfirmScreen(confirmed -> {
            if (confirmed) commit(true);
            else minecraft.gui.setScreen(this);
        }, tr("folder.delete"), tr("folder.delete.body")));
    }

    private void commit(boolean delete) {
        try {
            var store = MultiplayerState.store();
            if (delete) {
                store.update(config -> config.deleteFolder(id));
                if (MultiplayerState.selectedFolderId.equals(id)) MultiplayerState.selectedFolderId = previous.parent();
            } else {
                store.update(config -> config.put(new ServerFolder(id, name, icon, parent, pinned)));
                MultiplayerState.selectedFolderId = id;
            }
            onClose();
        } catch (Exception ex) {
            error = UiErrors.message(ex);
            minecraft.gui.setScreen(this);
        }
    }

    @Override
    public void onClose() {
        minecraft.gui.setScreen(back);
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g, int mx, int my, float a) {
        super.extractRenderState(g, mx, my, a);
        int x = width / 2 - 125, y = top();
        g.centeredText(font, title, width / 2, y - 19, -1);
        g.text(font, tr("name"), x, y, -1);
        g.text(font, name.codePointCount(0, name.length()) + "/24", x + 212, y, -1);
        g.centeredText(font, error, width / 2, y + 91, 0xffff8888);
    }
}
