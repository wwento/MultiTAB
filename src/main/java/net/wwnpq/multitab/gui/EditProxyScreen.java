package net.wwnpq.multitab.gui;

import static net.wwnpq.multitab.MultiTabText.tr;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.*;
import net.minecraft.client.gui.screens.*;
import net.minecraft.network.chat.*;
import net.minecraft.util.FormattedCharSequence;
import net.wwnpq.multitab.config.EntryName;
import net.wwnpq.multitab.multiplayer.MultiplayerState;
import net.wwnpq.multitab.proxy.ProxyAddressParser;
import net.wwnpq.multitab.proxy.ProxyProfile;
import net.wwnpq.multitab.proxy.ProxyProtocol;

import java.util.UUID;
import java.util.function.Consumer;

public final class EditProxyScreen extends Screen {
    private final Screen back;
    private final ProxyProfile previous;
    private final Consumer<ProxyProfile> saved;
    private String name, host, port, user, password;
    private ProxyProtocol protocol;
    private EditBox nameBox, hostBox, portBox, userBox, passwordBox;
    private CycleButton<ProxyProtocol> kind;
    private boolean filling;
    private Component error = Component.empty();

    public EditProxyScreen(Screen back, Consumer<ProxyProfile> saved) {
        this(back, null, saved);
    }

    public EditProxyScreen(Screen back, ProxyProfile p, Consumer<ProxyProfile> saved) {
        super(tr(p == null ? "proxy.create" : "proxy.edit"));
        this.back = back;
        previous = p;
        this.saved = saved;
        name = p == null ? "" : p.name();
        host = p == null ? "" : p.host();
        port = p == null ? "1080" : Integer.toString(p.port());
        user = p == null ? "" : p.user();
        password = p == null ? "" : p.password();
        protocol = p == null ? ProxyProtocol.SOCKS5 : p.protocol();
    }

    private int top() {
        return (height - 192) / 2;
    }

    @Override
    protected void init() {
        int x = width / 2 - 134, y = top();
        nameBox = field(x, y + 15, 155, "name", name, 2048, v -> name = v);
        nameBox.setResponder(
                v -> {
                    if (!filling
                            && !v.contains(":")
                            && !v.contains("@")
                            && v.codePointCount(0, v.length()) > EntryName.MAX_LENGTH)
                        nameBox.setValue(EntryName.truncate(v, EntryName.MAX_LENGTH));
                    else name = v;
                });
        kind =
                addRenderableWidget(
                        CycleButton.<ProxyProtocol>builder(
                                        p -> Component.literal(p.display()), protocol)
                                .withValues(ProxyProtocol.values())
                                .displayOnlyValue()
                                .create(
                                        x + 160,
                                        y + 15,
                                        108,
                                        20,
                                        tr("protocol"),
                                        (b, v) -> protocol = v));
        hostBox = field(x, y + 54, 192, "host", host, 2048, v -> host = v);
        hostBox.setHint(tr("proxy.paste"));
        portBox = field(x + 197, y + 54, 71, "port", port, 5, v -> port = v);
        userBox = field(x, y + 93, 132, "user", user, 255, v -> user = v);
        passwordBox = field(x + 136, y + 93, 132, "password", password, 255, v -> password = v);
        int bw = previous == null ? 268 : 132;
        addRenderableWidget(
                Button.builder(tr("save"), b -> save()).bounds(x, y + 141, bw, 20).build());
        if (previous != null) {
            addRenderableWidget(Button.builder(tr("delete"), button -> confirmDelete())
                    .bounds(x + 136, y + 141, 132, 20).build());
        }
        addRenderableWidget(
                Button.builder(CommonComponents.GUI_CANCEL, b -> onClose())
                        .bounds(x, y + 165, 268, 20)
                        .build());
        setInitialFocus(nameBox);
    }

    private void confirmDelete() {
        minecraft.gui.setScreen(new ConfirmScreen(this::deleteProfile, tr("proxy.delete"), tr("proxy.delete.body")));
    }

    private void deleteProfile(boolean confirmed) {
        if (confirmed) {
            try {
                MultiplayerState.store().update(config -> config.deleteProfile(previous.id()));
                onClose();
                return;
            } catch (Exception ex) {
                error = UiErrors.message(ex);
            }
        }
        minecraft.gui.setScreen(this);
    }

    private EditBox field(
            int x, int y, int w, String label, String value, int limit, Consumer<String> change) {
        EditBox field;
        if (label.equals("password")) {
            field =
                    new EditBox(font, x, y, w, 20, tr(label)) {
                        @Override
                        protected MutableComponent createNarrationMessage() {
                            return getMessage().copy();
                        }
                    };
            field.addFormatter(
                    (s, offset) ->
                            FormattedCharSequence.forward("•".repeat(s.length()), Style.EMPTY));
        } else if (label.equals("name") || label.equals("host")) {
            field =
                    new EditBox(font, x, y, w, 20, tr(label)) {
                        @Override
                        public void insertText(String text) {
                            if (text.length() > 1 && ProxyAddressParser.looksLikeAddress(text))
                                importAddress(text);
                            else super.insertText(text);
                        }

                        @Override
                        public void setFocused(boolean focus) {
                            boolean commit = isFocused() && !focus && !filling;
                            super.setFocused(focus);
                            if (commit && ProxyAddressParser.looksLikeAddress(getValue()))
                                importAddress(getValue());
                        }
                    };
        } else field = new EditBox(font, x, y, w, 20, tr(label));
        addRenderableWidget(field);
        field.setMaxLength(limit);
        field.setValue(value);
        field.setResponder(change);
        return field;
    }

    private boolean importAddress(String text) {
        try {
            var parsed = ProxyAddressParser.parse(text, protocol);
            filling = true;
            if (name.isBlank() || ProxyAddressParser.looksLikeAddress(name))
                nameBox.setValue(EntryName.truncate(parsed.host(), EntryName.MAX_LENGTH));
            protocol = parsed.protocol();
            kind.setValue(protocol);
            hostBox.setValue(parsed.host());
            portBox.setValue(Integer.toString(parsed.port()));
            userBox.setValue(parsed.user());
            passwordBox.setValue(parsed.password());
            error = Component.empty();
            return true;
        } catch (IllegalArgumentException ex) {
            error = tr("error.import");
            return false;
        } finally {
            filling = false;
        }
    }

    private void save() {
        if (ProxyAddressParser.looksLikeAddress(name) && !importAddress(name)) return;
        if (ProxyAddressParser.looksLikeAddress(host) && !importAddress(host)) return;
        try {
            ProxyProfile profile = editedProfile();
            MultiplayerState.store().update(config -> config.put(profile));
            saved.accept(profile);
            onClose();
        } catch (Exception e) {
            error = UiErrors.message(e);
        }
    }

    private ProxyProfile editedProfile() {
        String id = previous == null ? UUID.randomUUID().toString() : previous.id();
        return new ProxyProfile(id, name, protocol, host, Integer.parseInt(port), user, password);
    }

    @Override
    public void onClose() {
        minecraft.gui.setScreen(back);
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g, int mx, int my, float a) {
        super.extractRenderState(g, mx, my, a);
        int x = width / 2 - 134, y = top();
        g.centeredText(font, title, width / 2, y - 19, -1);
        g.text(font, tr("name.count", name.codePointCount(0, name.length())), x, y + 3, -1);
        g.text(font, tr("protocol"), x + 160, y + 3, -1);
        g.text(font, tr("host"), x, y + 42, -1);
        g.text(font, tr("port"), x + 197, y + 42, -1);
        g.text(font, tr("user"), x, y + 81, -1);
        g.text(font, tr("password"), x + 136, y + 81, -1);
        g.centeredText(font, error, width / 2, y + 124, 0xffff8888);
    }
}
