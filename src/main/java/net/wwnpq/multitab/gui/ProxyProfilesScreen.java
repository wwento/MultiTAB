package net.wwnpq.multitab.gui;

import static net.wwnpq.multitab.MultiTabText.tr;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.*;
import net.wwnpq.multitab.config.MultiTabConfig;
import net.wwnpq.multitab.multiplayer.MultiplayerState;
import net.wwnpq.multitab.net.NetworkIssue;
import net.wwnpq.multitab.net.ProxyCheckService;
import net.wwnpq.multitab.proxy.ProxyCheckResult;
import net.wwnpq.multitab.proxy.ProxyProfile;

import java.util.*;

public final class ProxyProfilesScreen extends Screen {
    private final Screen back;
    private final ProxyCheckService checks;
    private String selected = "", saveError = "";
    private int page, rows;
    private boolean displayedBusy;
    private ProxyProfile displayedProfile;
    private MultiTabConfig displayed;

    public ProxyProfilesScreen(Screen back) {
        this(back, ProxyCheckService.CLIENT);
    }

    public ProxyProfilesScreen(Screen back, ProxyCheckService checks) {
        super(tr("profiles"));
        this.back = back;
        this.checks = checks;
    }

    private MultiTabConfig data() {
        return MultiplayerState.store().snapshot();
    }

    private List<ProxyProfile> profiles() {
        return data().profiles();
    }

    private ProxyProfile selected() {
        return profiles().stream().filter(p -> p.id().equals(selected)).findFirst().orElse(null);
    }

    private Button button(int x, int y, int w, Component label, Runnable action) {
        return addRenderableWidget(
                Button.builder(label, b -> action.run()).bounds(x, y, w, 20).build());
    }

    private ProxyCheckResult latest(String id) {
        var history = data().history().get(id);
        return history == null || history.isEmpty() ? null : history.getFirst();
    }

    @Override
    protected void init() {
        displayed = data();
        var profiles = profiles();
        if (selected() == null) selected = profiles.isEmpty() ? "" : profiles.getFirst().id();
        displayedProfile = selected();
        displayedBusy = checks.busy(displayedProfile);
        int w = Math.min(300, width - 12), x = (width - w) / 2;
        rows = Math.max(1, (height - 116) / 35);
        page = Math.clamp(page, 0, Math.max(0, (profiles.size() - 1) / rows));
        for (int i = page * rows; i < Math.min(profiles.size(), (page + 1) * rows); i++) {
            var profile = profiles.get(i);
            addRow(profile, x, 29 + (i % rows) * 35, w);
        }
        if (profiles.size() > rows) {
            button(x, 5, 23, Component.literal("‹"), () -> selectPage(page - 1));
            button(x + w - 23, 5, 23, Component.literal("›"), () -> selectPage(page + 1));
        }
        var p = selected();
        if (p == null) {
            button(
                    x,
                    height - 53,
                    w,
                    tr("proxy.create"),
                    () -> minecraft.gui.setScreen(new EditProxyScreen(this, this::afterSave)));
        } else {
            var last = latest(p.id());
            Component state;
            if (displayedBusy) state = tr("check.running").withColor(0xe8c777);
            else if (saveError.equals(p.id()))
                state = tr("check.retry", tr("error.save")).withColor(0xffaaa0);
            else if (last == null || last.issue() == NetworkIssue.UPDATED)
                state = tr("check.action");
            else {
                Component reason =
                        last.issue() == NetworkIssue.OK ? tr("check.ok") : tr(last.issue().key());
                state =
                        tr("check.retry", reason)
                                .withColor(CheckInfo.color(last.issue()) & 0xffffff);
            }
            button(x, height - 78, w, state, () -> check(p)).active = !displayedBusy;
            int third = (w - 8) / 3, y = height - 53;
            button(
                    x,
                    y,
                    third,
                    tr("proxy.create"),
                    () -> minecraft.gui.setScreen(new EditProxyScreen(this, this::afterSave)));
            button(
                    x + third + 4,
                    y,
                    third,
                    tr("edit.action"),
                    () -> minecraft.gui.setScreen(new EditProxyScreen(this, p, this::afterSave)));
            button(
                    x + (third + 4) * 2,
                    y,
                    w - 2 * (third + 4),
                    tr("check.history"),
                    () -> minecraft.gui.setScreen(new ProxyHistoryScreen(this, p)));
        }
        button(x, height - 28, w, CommonComponents.GUI_BACK, this::onClose);
    }

    private void addRow(ProxyProfile p, int x, int y, int w) {
        var result = latest(p.id());
        boolean selectedRow = p.id().equals(selected);
        String kind = p.protocol().display();
        String host = (p.host().contains(":") ? "[" + p.host() + "]" : p.host()) + ":" + p.port();
        int left = x + 8, right = x + w - 7;
        int kindX = right - (result == null ? 0 : 7) - font.width(kind);
        String displayName = font.plainSubstrByWidth(p.name(), Math.max(0, kindX - left - 6));
        String metrics = result == null ? "" : CheckInfo.metrics(result);
        var flag = result == null ? null : CountryFlag.get(result.country());
        int flagWidth = flag == null ? 0 : CountryFlag.TEXT_OFFSET;
        String detail = font.plainSubstrByWidth(metrics, Math.max(0, w / 2 - flagWidth));
        int metricsX = right - font.width(detail) - flagWidth;
        String displayHost = font.plainSubstrByWidth(host, Math.max(0, metricsX - left - 4));
        addRenderableWidget(
                new Button(
                        x,
                        y,
                        w,
                        33,
                        Component.literal(p.name()),
                        b -> {
                            selected = p.id();
                            rebuildWidgets();
                        },
                        s -> s.get()) {
                    @Override
                    protected void extractContents(
                            GuiGraphicsExtractor g, int mx, int my, float delta) {
                        extractDefaultSprite(g);
                        if (selectedRow)
                            g.fill(getX() + 1, getY() + 1, getX() + 4, getBottom() - 1, 0xff96c9e6);
                        if (result != null)
                            g.fill(
                                    right - 3,
                                    getY() + 7,
                                    right,
                                    getY() + 10,
                                    CheckInfo.color(result.issue()));
                        g.text(font, displayName, left, getY() + 4, 0xffffffff);
                        g.text(font, kind, kindX, getY() + 4, 0xffd0d0d0);
                        g.text(font, displayHost, left, getY() + 19, 0xffbcbcbc);
                        if (result != null) {
                            if (flag != null) flag.draw(g, metricsX, getY() + 17);
                            g.text(font, detail, metricsX + flagWidth, getY() + 19, 0xffdddddd);
                        }
                    }
                });
    }

    @Override
    public void tick() {
        if (displayed != data() || displayedBusy != checks.busy(displayedProfile)) rebuildWidgets();
    }

    private void selectPage(int value) {
        var all = profiles();
        page = Math.floorMod(value, (all.size() + rows - 1) / rows);
        selected = all.get(page * rows).id();
        rebuildWidgets();
    }

    private void afterSave(ProxyProfile p) {
        selected = p.id();
        page = Math.max(0, profiles().indexOf(p)) / Math.max(1, rows);
    }

    private void check(ProxyProfile p) {
        saveError = "";
        checks.start(MultiplayerState.store(), p)
                .whenComplete(
                        (r, e) ->
                                minecraft.execute(
                                        () -> {
                                            if (e != null && p.equals(selected()))
                                                saveError = p.id();
                                            if (minecraft.gui.screen() == this) rebuildWidgets();
                                        }));
        rebuildWidgets();
    }

    @Override
    public void onClose() {
        minecraft.gui.setScreen(back);
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g, int mx, int my, float a) {
        super.extractRenderState(g, mx, my, a);
        g.centeredText(font, title, width / 2, 12, -1);
        if (profiles().isEmpty())
            g.centeredText(font, tr("proxy.empty"), width / 2, height / 2 - 12, 0xffbbbbbb);
    }
}
