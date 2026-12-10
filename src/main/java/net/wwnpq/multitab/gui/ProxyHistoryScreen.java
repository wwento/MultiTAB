package net.wwnpq.multitab.gui;

import static net.wwnpq.multitab.MultiTabText.tr;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.*;
import net.wwnpq.multitab.multiplayer.MultiplayerState;
import net.wwnpq.multitab.proxy.ProxyCheckResult;
import net.wwnpq.multitab.proxy.ProxyProfile;

import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.*;

public final class ProxyHistoryScreen extends Screen {
    private final Screen back;
    private final ProxyProfile profile;
    private int page, rows;

    private List<ProxyCheckResult> history() {
        return MultiplayerState.store().snapshot().history().getOrDefault(profile.id(), List.of());
    }

    private static final DateTimeFormatter DATE =
            DateTimeFormatter.ofPattern("dd.MM.yyyy HH:mm:ss").withZone(ZoneId.systemDefault());

    public ProxyHistoryScreen(Screen back, ProxyProfile profile) {
        super(tr("check.history"));
        this.back = back;
        this.profile = profile;
    }

    @Override
    protected void init() {
        rows = Math.max(1, (height - 80) / 32);
        var history = history();
        int pages = Math.max(1, (history.size() + rows - 1) / rows);
        page = Math.min(page, pages - 1);
        if (pages > 1) {
            var prev =
                    addRenderableWidget(
                            Button.builder(
                                            Component.literal("‹"),
                                            b -> {
                                                page--;
                                                rebuildWidgets();
                                            })
                                    .bounds(width / 2 - 150, height - 27, 24, 20)
                                    .build());
            prev.active = page > 0;
            var next =
                    addRenderableWidget(
                            Button.builder(
                                            Component.literal("›"),
                                            b -> {
                                                page++;
                                                rebuildWidgets();
                                            })
                                    .bounds(width / 2 + 126, height - 27, 24, 20)
                                    .build());
            next.active = page + 1 < pages;
        }
        addRenderableWidget(
                Button.builder(CommonComponents.GUI_BACK, b -> onClose())
                        .bounds(width / 2 - 60, height - 27, 120, 20)
                        .build());
    }

    @Override
    public void onClose() {
        minecraft.gui.setScreen(back);
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g, int mx, int my, float a) {
        super.extractRenderState(g, mx, my, a);
        g.centeredText(font, title.copy().append(" · " + profile.name()), width / 2, 14, -1);
        var history = history();
        int x = width / 2 - 150;
        if (history.isEmpty())
            g.centeredText(font, tr("check.none"), width / 2, height / 2, 0xffcccccc);
        for (int i = page * rows; i < Math.min(history.size(), (page + 1) * rows); i++) {
            var r = history.get(i);
            int y = 38 + (i % rows) * 32;
            String date = DATE.format(Instant.ofEpochMilli(r.at()));
            g.text(font, date, x, y, 0xffbbbbbb);
            var flag = CountryFlag.get(r.country());
            int dx = 0;
            if (flag != null) {
                flag.draw(g, x + 110, y - 1);
                dx = CountryFlag.TEXT_OFFSET;
            }
            g.text(
                    font,
                    font.plainSubstrByWidth(CheckInfo.metrics(r), 190 - dx),
                    x + 110 + dx,
                    y,
                    -1);
            g.text(font, tr(r.issue().key()), x, y + 14, CheckInfo.color(r.issue()));
        }
    }
}
