package net.wwnpq.multitab.gui;

import static net.wwnpq.multitab.MultiTabText.tr;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.*;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.*;

import java.util.*;
import java.util.function.Consumer;

public final class IconPicker extends Screen {
    private final Screen back;
    private final String current;
    private final Consumer<String> choose;
    private String query = "";
    private List<IconCatalog.Entry> items;
    private final List<Button> cells = new ArrayList<>();
    private static final int TILE = 23, GAP = 2, STEP = TILE + GAP;
    private int page, columns, capacity, gridWidth;
    private Button previous, next;

    public IconPicker(Screen back, String current, Consumer<String> choose) {
        super(tr("icon.pick"));
        this.back = back;
        this.current = current;
        this.choose = choose;
        items = IconCatalog.search("");
    }

    @Override
    protected void init() {
        columns = Math.max(1, (Math.min(300, width - 12) + GAP) / STEP);
        gridWidth = columns * STEP - GAP;
        int w = gridWidth, x = (width - w) / 2;
        capacity = columns * Math.max(1, (height - 98) / STEP);
        cells.clear();
        var search = addRenderableWidget(new EditBox(font, x, 28, w, 20, tr("icon.search")));
        search.setHint(tr("icon.search"));
        search.setValue(query);
        search.setResponder(
                v -> {
                    query = v;
                    items = IconCatalog.search(v);
                    page = 0;
                    updateGrid();
                });
        previous =
                addRenderableWidget(
                        Button.builder(
                                        Component.literal("‹"),
                                        b -> {
                                            page--;
                                            updateGrid();
                                        })
                                .bounds(x, height - 28, 28, 20)
                                .build());
        next =
                addRenderableWidget(
                        Button.builder(
                                        Component.literal("›"),
                                        b -> {
                                            page++;
                                            updateGrid();
                                        })
                                .bounds(x + w - 28, height - 28, 28, 20)
                                .build());
        addRenderableWidget(
                Button.builder(CommonComponents.GUI_BACK, b -> onClose())
                        .bounds(width / 2 - 48, height - 28, 96, 20)
                        .build());
        updateGrid();
    }

    private void updateGrid() {
        for (Button cell : cells) removeWidget(cell);
        cells.clear();
        int pages = Math.max(1, (items.size() + capacity - 1) / capacity);
        page = Math.clamp(page, 0, pages - 1);
        previous.active = page > 0;
        next.active = page + 1 < pages;
        int left = (width - gridWidth) / 2;
        for (int i = page * capacity; i < Math.min(items.size(), (page + 1) * capacity); i++) {
            var item = items.get(i);
            int k = i % capacity;
            var button =
                    new Button(
                            left + (k % columns) * STEP,
                            54 + (k / columns) * STEP,
                            TILE,
                            TILE,
                            item.label(),
                            b -> {
                                choose.accept(item.id());
                                onClose();
                            },
                            supplier -> supplier.get()) {
                        @Override
                        protected void extractContents(
                                GuiGraphicsExtractor g, int mx, int my, float a) {
                            extractDefaultSprite(g);
                            item.draw(g, getX() + 2, getY() + 2, TILE - 4);
                            if (item.id().equals(current)) {
                                g.outline(getX(), getY(), getWidth(), getHeight(), 0xffffd477);
                            }
                        }
                    };
            cells.add(addRenderableWidget(button));
        }
    }

    @Override
    public void onClose() {
        minecraft.gui.setScreen(back);
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g, int mx, int my, float a) {
        super.extractRenderState(g, mx, my, a);
        g.centeredText(font, title, width / 2, 11, -1);
        if (items.isEmpty()) g.centeredText(font, tr("icon.empty"), width / 2, 70, 0xffbbbbbb);
        int pages = Math.max(1, (items.size() + capacity - 1) / capacity);
        g.centeredText(font, (page + 1) + " / " + pages, width / 2, height - 40, 0xffaaaaaa);
    }
}
