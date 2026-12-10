package net.wwnpq.multitab.gui;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.resources.Identifier;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;

record CountryFlag(Identifier sheet, int u, int sheetWidth) {
    static final int TEXT_OFFSET = 20;
    private static final int WIDTH = 32;
    private static final int HEIGHT = 24;
    private static final Map<String, CountryFlag> FLAGS = load();

    static CountryFlag get(String code) {
        return FLAGS.get(code);
    }

    void draw(GuiGraphicsExtractor graphics, int x, int y) {
        graphics.blit(RenderPipelines.GUI_TEXTURED, sheet, x, y, u, 0,
                16, 12, WIDTH, HEIGHT, sheetWidth, HEIGHT);
    }

    private static Map<String, CountryFlag> load() {
        var flags = new HashMap<String, CountryFlag>();
        var stream = CountryFlag.class.getResourceAsStream("/assets/multitab/flags.txt");
        try (var in = new BufferedReader(new InputStreamReader(
                Objects.requireNonNull(stream, "Missing country flag index"), StandardCharsets.US_ASCII))) {
            for (String line; (line = in.readLine()) != null; ) {
                String[] codes = line.split(" ");
                var sheet = Identifier.fromNamespaceAndPath("multitab", "textures/flags/" + line.charAt(0) + ".png");
                for (int i = 0; i < codes.length; i++) {
                    flags.put(codes[i].toUpperCase(Locale.ROOT), new CountryFlag(sheet, i * WIDTH, codes.length * WIDTH));
                }
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return Map.copyOf(flags);
    }
}
