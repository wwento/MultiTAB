package net.wwnpq.multitab.gui;

import com.mojang.blaze3d.platform.InputConstants;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.wwnpq.multitab.MultiTabText;

public final class IconTab extends Button {
    private static final int EDIT_WIDTH = 22;
    private final IconCatalog.Entry icon;
    private final boolean selected, pinned;
    private final Runnable edit;
    private final String displayLabel;

    public IconTab(
            int x,
            int y,
            int width,
            Component name,
            IconCatalog.Entry icon,
            boolean selected,
            boolean pinned,
            int count,
            Runnable edit,
            OnPress press) {
        super(
                x,
                y,
                width,
                20,
                count < 0 ? name : name.copy().append(" (" + count + ")"),
                press,
                DEFAULT_NARRATION);
        String countLabel = count < 0 ? "" : " (" + count + ")";
        var font = Minecraft.getInstance().font;
        int space =
                Math.max(
                        0,
                        width
                                - (pinned ? 30 : 22)
                                - (edit == null ? 3 : EDIT_WIDTH + 2)
                                - font.width(countLabel));
        String label = name.getString();
        if (font.width(label) > space)
            label =
                    space < font.width("…")
                            ? ""
                            : font.plainSubstrByWidth(label, space - font.width("…")) + "…";
        displayLabel = label + countLabel;
        this.icon = icon;
        this.selected = selected;
        this.pinned = pinned;
        this.edit = edit;
    }

    @Override
    public void onClick(MouseButtonEvent event, boolean twice) {
        if (edit != null && event.x() >= getRight() - EDIT_WIDTH) edit.run();
        else super.onClick(event, twice);
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        if (edit != null && isActive() && event.key() == InputConstants.KEY_F2) {
            edit.run();
            return true;
        }
        return super.keyPressed(event);
    }

    @Override
    protected MutableComponent createNarrationMessage() {
        var label = super.createNarrationMessage();
        if (pinned) label.append(", ").append(MultiTabText.tr("pinned"));
        if (edit != null) label.append(", ").append(MultiTabText.tr("folder.edit.key"));
        return label;
    }

    @Override
    protected void extractContents(GuiGraphicsExtractor g, int mx, int my, float delta) {
        extractDefaultSprite(g);
        int x = getX(), y = getY(), right = getRight(), bottom = getBottom();
        int itemX = x + (pinned ? 12 : 4);
        icon.draw(g, itemX, y + 2, 16);
        if (pinned) {
            int px = x + 3, py = y + (getHeight() - 8) / 2;
            g.fill(px, py, px + 7, py + 8, 0xff46361c);
            g.fill(px + 1, py + 1, px + 6, py + 6, 0xffffd477);
            g.fill(px + 1, py + 6, px + 3, py + 8, 0xffdca942);
            g.fill(px + 4, py + 6, px + 6, py + 8, 0xffdca942);
        }
        g.text(Minecraft.getInstance().font, displayLabel, itemX + 18, y + 6, 0xffffffff);
        if (selected)
            g.fill(
                    x + 2,
                    bottom - 3,
                    edit == null ? right - 2 : right - EDIT_WIDTH,
                    bottom - 1,
                    0xff96c9e6);
        if (edit != null) {
            int edge = right - EDIT_WIDTH;
            if (mx >= edge && mx < right && my >= y && my < bottom)
                g.fill(edge, y + 2, right - 2, bottom - 3, 0x30ffffff);
            g.fill(edge, y + 1, edge + 1, bottom - 1, 0xff242424);
            g.fill(edge + 1, y + 1, edge + 2, bottom - 1, 0xffb5b5b5);
            IconCatalog.get("writable_book").draw(g, edge + 4, y + 2, 16);
        }
    }
}
