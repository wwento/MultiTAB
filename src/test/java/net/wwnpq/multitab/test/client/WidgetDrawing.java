package net.wwnpq.multitab.test.client;

import com.mojang.renderpearl.api.pipeline.RenderPipeline;

import net.minecraft.client.gui.ActiveTextCollector;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.TextAlignment;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.model.sprite.SpriteId;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.util.FormattedCharSequence;
import net.minecraftforge.unsafe.UnsafeHacks;

import java.util.*;

final class WidgetDrawing extends GuiGraphicsExtractor {
    record Box(int x, int y, int w, int h, int color) {}

    record Region(Identifier texture, float u, float v, int width, int height,
                  int sourceWidth, int sourceHeight, int sheetWidth, int sheetHeight) {}

    static Map<Identifier, TextureAtlasSprite> itemSprites = Map.of();
    List<Region> regions;
    List<Box> outlines, fills, images;
    List<String> statusTexts;
    List<String> plainTexts;

    private WidgetDrawing() {
        super(null, null, 0, 0);
    }

    static WidgetDrawing create() {
        var g = UnsafeHacks.newInstance(WidgetDrawing.class);
        g.outlines = new ArrayList<>();
        g.fills = new ArrayList<>();
        g.images = new ArrayList<>();
        g.regions = new ArrayList<>();
        g.statusTexts = new ArrayList<>();
        g.plainTexts = new ArrayList<>();
        return g;
    }

    static WidgetDrawing read(Button button) throws Exception {
        var g = create();
        var draw =
                button.getClass()
                        .getDeclaredMethod(
                                "extractContents",
                                GuiGraphicsExtractor.class,
                                int.class,
                                int.class,
                                float.class);
        UnsafeHacks.setAccessible(draw);
        draw.invoke(button, g, -1, -1, 0f);
        return g;
    }

    boolean color(int color) {
        return fills.stream().anyMatch(box -> box.color == color);
    }

    @Override
    public void fill(int x, int y, int right, int bottom, int color) {
        fills.add(new Box(x, y, right - x, bottom - y, color));
    }

    @Override
    public void outline(int x, int y, int w, int h, int color) {
        outlines.add(new Box(x, y, w, h, color));
    }

    @Override
    public void text(Font font, String text, int x, int y, int color) {
        plainTexts.add(text);
    }

    @Override
    public boolean containsPointInScissor(int x, int y) {
        return x >= 0 && y >= 0;
    }

    @Override
    public ActiveTextCollector textRendererForWidget(
            AbstractWidget widget, HoveredTextEffects effects) {
        return new ActiveTextCollector() {
            private Parameters params = new Parameters(new org.joml.Matrix3x2f());

            public Parameters defaultParameters() {
                return params;
            }

            public void defaultParameters(Parameters value) {
                params = value;
            }

            public void accept(
                    TextAlignment align, int x, int y, Parameters p, FormattedCharSequence text) {
                var line = new StringBuilder();
                text.accept(
                        (index, style, codePoint) -> {
                            line.appendCodePoint(codePoint);
                            return true;
                        });
                plainTexts.add(line.toString());
            }

            public void acceptScrolling(
                    Component text,
                    int left,
                    int right,
                    int top,
                    int bottom,
                    int center,
                    Parameters p) {
                statusTexts.add(text.getString());
            }
        };
    }

    @Override
    public void text(
            Font font, net.minecraft.util.FormattedCharSequence text, int x, int y, int color) {}

    @Override
    public void text(
            Font font, net.minecraft.network.chat.Component text, int x, int y, int color) {
        statusTexts.add(text.getString());
    }

    @Override
    public void centeredText(
            Font font, net.minecraft.network.chat.Component text, int x, int y, int color) {
        statusTexts.add(text.getString());
    }

    @Override
    public TextureAtlasSprite getSprite(SpriteId id) {
        if (!TextureAtlas.LOCATION_ITEMS.equals(id.atlasLocation())) throw new AssertionError(id);
        return Objects.requireNonNull(itemSprites.get(id.texture()), id.toString());
    }

    @Override
    public void blitSprite(RenderPipeline pipeline, TextureAtlasSprite sprite, int x, int y, int w, int h) {
        images.add(new Box(x, y, w, h, 0));
    }

    @Override
    public void blitSprite(
            RenderPipeline pipeline, Identifier sprite, int x, int y, int w, int h) {}

    @Override
    public void blit(
            RenderPipeline pipeline,
            Identifier image,
            int x,
            int y,
            float u,
            float v,
            int w,
            int h,
            int tw,
            int th) {
        images.add(new Box(x, y, w, h, 0));
    }

    @Override
    public void blitSprite(
            RenderPipeline pipeline, Identifier sprite, int x, int y, int w, int h, int color) {}

    @Override
    public void blit(
            RenderPipeline pipeline,
            Identifier image,
            int x,
            int y,
            float u,
            float v,
            int w,
            int h,
            int sw,
            int sh,
            int tw,
            int th) {
        regions.add(new Region(image, u, v, w, h, sw, sh, tw, th));
        images.add(new Box(x, y, w, h, 0));
    }
}
