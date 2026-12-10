package net.wwnpq.multitab.gui;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.client.resources.model.sprite.SpriteId;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;

public final class IconCatalog {
    public record Entry(String id, SpriteId sprite) {
        public void draw(GuiGraphicsExtractor graphics, int x, int y, int size) {
            graphics.blitSprite(RenderPipelines.GUI_TEXTURED, graphics.getSprite(sprite), x, y, size, size);
        }

        public Component label() {
            String key = "item.minecraft." + id;
            if (Language.getInstance().has(key)) return Component.translatable(key);
            key = "block.minecraft." + id;
            if (Language.getInstance().has(key)) return Component.translatable(key);
            return Component.literal(id.replace('_', ' '));
        }
    }

    private static final Map<String, Entry> ITEMS = load();
    private static final List<Entry> ALL = List.copyOf(ITEMS.values());

    private static Map<String, Entry> load() {
        var entries = new LinkedHashMap<String, Entry>();
        var stream = IconCatalog.class.getResourceAsStream("/assets/multitab/icons.txt");
        try (var in = new BufferedReader(new InputStreamReader(
                Objects.requireNonNull(stream, "Missing folder icon catalog"), StandardCharsets.UTF_8))) {
            for (String line; (line = in.readLine()) != null; ) {
                String[] names = line.split(" ", 2);
                String id = names[0];
                String texture = names.length == 2 ? names[1] : id;
                var sprite = new SpriteId(TextureAtlas.LOCATION_ITEMS, Identifier.withDefaultNamespace("item/" + texture));
                entries.put(id, new Entry(id, sprite));
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return Collections.unmodifiableMap(entries);
    }

    public static Entry get(String id) {
        return ITEMS.getOrDefault(id, ITEMS.get("compass"));
    }

    private static Language indexedLanguage;
    private static final String[] searchNames = new String[ALL.size()];

    public static List<Entry> search(String term) {
        String q = term.strip().toLowerCase(Locale.ROOT);
        if (q.isEmpty()) return ALL;
        String idQuery = q.replace(' ', '_');
        Language current = Language.getInstance();
        if (indexedLanguage != current) {
            for (int i = 0; i < ALL.size(); i++)
                searchNames[i] = ALL.get(i).label().getString().toLowerCase(Locale.ROOT);
            indexedLanguage = current;
        }
        var matches = new ArrayList<Entry>();
        for (int i = 0; i < ALL.size(); i++) {
            var entry = ALL.get(i);
            if (entry.id.contains(idQuery) || searchNames[i].contains(q)) matches.add(entry);
        }
        return matches;
    }
}
