package net.wwnpq.multitab.test.client;


import static net.wwnpq.multitab.test.LocalNetwork.*;
import static net.wwnpq.multitab.test.client.Smoke.check;

import net.minecraft.client.*;
import net.minecraft.client.gui.*;
import net.minecraft.client.gui.components.*;
import net.minecraft.client.gui.screens.*;
import net.minecraft.client.gui.screens.multiplayer.*;
import net.minecraft.client.multiplayer.*;
import net.minecraft.client.resources.server.*;
import net.minecraft.network.chat.*;
import net.minecraft.util.FormattedCharSequence;
import net.minecraftforge.unsafe.UnsafeHacks;
import net.wwnpq.multitab.gui.IconCatalog;
import net.wwnpq.multitab.test.LocalNetwork.*;

import java.io.*;
import java.lang.reflect.*;
import java.nio.file.*;
import java.util.*;

final class ClientFixture {
    final Minecraft mc = UnsafeHacks.newInstance(TestClient.class);
    static final java.util.concurrent.ConcurrentLinkedQueue<Runnable> tasks =
            new java.util.concurrent.ConcurrentLinkedQueue<>();

    static class TestClient extends Minecraft {
        TestClient() {
            super(null);
        }

        @Override
        public void onTextInputFocusChange(
                net.minecraft.client.gui.components.events.GuiEventListener ignored,
                boolean focused) {}

        @Override
        public boolean hasShiftDown() {
            return false;
        }

        @Override
        public void execute(Runnable task) {
            tasks.add(task);
        }
    }

    final TestGui gui = UnsafeHacks.newInstance(TestGui.class);
    final File dir = Files.createTempDirectory(Path.of("."), "game-").toFile();

    static class TestGui extends Gui {
        private Screen current;

        TestGui() {
            super(null, null, null);
        }

        @Override
        public Screen screen() {
            return current;
        }

        @Override
        public void setScreen(Screen next) {
            if (current != null) current.removed();
            current = next;
            if (next != null) {
                next.added();
                next.init(360, 240);
            }
        }
    }

    static class QuietToasts extends net.minecraft.client.gui.components.toasts.ToastManager {
        QuietToasts() {
            super(null, null);
        }

        @Override
        public <T extends net.minecraft.client.gui.components.toasts.Toast> T getToast(
                Class<? extends T> cls, Object key) {
            return null;
        }

        @Override
        public void addToast(net.minecraft.client.gui.components.toasts.Toast toast) {}
    }

    static class QuietNarrator extends GameNarrator {
        QuietNarrator() {
            super(null);
        }

        @Override
        public boolean isActive() {
            return false;
        }
    }

    static class Metrics extends Font {
        Metrics() throws Exception {
            super(null);
            set(Font.class, this, "splitter", new StringSplitter((codePoint, style) -> 6f));
        }

        @Override
        public int width(String text) {
            return text.length() * 6;
        }

        @Override
        public int width(FormattedText text) {
            return width(text.getString());
        }

        @Override
        public int width(FormattedCharSequence text) {
            return 6;
        }

        @Override
        public List<FormattedText> splitIgnoringLanguage(FormattedText text, int width) {
            return List.of(text);
        }

        @Override
        public String plainSubstrByWidth(String text, int width) {
            return text.substring(0, Math.clamp(width / 6, 0, text.length()));
        }

        @Override
        public String plainSubstrByWidth(String text, int width, boolean reverse) {
            return plainSubstrByWidth(text, width);
        }
    }

    static void set(Class<?> owner, Object instance, String name, Object value) throws Exception {
        Field f = owner.getDeclaredField(name);
        UnsafeHacks.setAccessible(f);
        f.set(instance, value);
    }

    static final net.minecraft.locale.Language base = net.minecraft.locale.Language.getInstance();

    static void useBundledLabels(String locale) throws Exception {
        var labels = new HashMap<String, String>();
        try (var in =
                IconCatalog.class.getResourceAsStream(
                        "/assets/multitab/lang/" + locale + ".json")) {
            net.minecraft.locale.Language.loadFromJson(Objects.requireNonNull(in), labels::put);
        }
        net.minecraft.locale.Language.inject(
                new net.minecraft.locale.Language() {
                    public String getOrDefault(String key, String fallback) {
                        return labels.getOrDefault(key, base.getOrDefault(key, fallback));
                    }

                    public boolean has(String key) {
                        return labels.containsKey(key) || base.has(key);
                    }

                    public boolean isDefaultRightToLeft() {
                        return false;
                    }

                    public FormattedCharSequence getVisualOrder(FormattedText text) {
                        return base.getVisualOrder(text);
                    }
                });
    }

    ClientFixture() throws Exception {
        useBundledLabels("ru_ru");
        set(Minecraft.class, null, "instance", mc);
        set(Minecraft.class, mc, "gameDirectory", dir);
        set(Minecraft.class, mc, "gui", gui);
        set(Minecraft.class, mc, "font", new Metrics());
        set(Minecraft.class, mc, "narrator", UnsafeHacks.newInstance(QuietNarrator.class));
        set(Minecraft.class, mc, "gameThread", Thread.currentThread());
        set(Minecraft.class, mc, "options", UnsafeHacks.newInstance(Options.class));
        set(
                Minecraft.class,
                mc,
                "user",
                new User(
                        "TestPlayer",
                        UUID.randomUUID(),
                        "offline",
                        Optional.empty(),
                        Optional.empty()));
        mc.setLastInputType(InputType.NONE);
        var hud = UnsafeHacks.newInstance(Hud.class);
        set(Gui.class, gui, "hud", hud);
        var debug = UnsafeHacks.newInstance(DebugScreenOverlay.class);
        set(
                DebugScreenOverlay.class,
                debug,
                "bandwidthLogger",
                new net.minecraft.util.debugchart.LocalSampleLogger(1));
        set(Hud.class, hud, "debugOverlay", debug);
        var pack = UnsafeHacks.newInstance(DownloadedPackSource.class);
        set(
                DownloadedPackSource.class,
                pack,
                "manager",
                UnsafeHacks.newInstance(ServerPackManager.class));
        set(Minecraft.class, mc, "downloadedPackSource", pack);
    }

    static <T> List<T> widgets(Screen screen, Class<T> cls) {
        return screen.children().stream().filter(cls::isInstance).map(cls::cast).toList();
    }

    static void press(Screen screen, String title) {
        var b =
                widgets(screen, Button.class).stream()
                        .filter(w -> w.getMessage().getString().equals(title))
                        .findFirst()
                        .orElseThrow(
                                () ->
                                        new AssertionError(
                                                title
                                                        + " "
                                                        + widgets(screen, Button.class).stream()
                                                                .map(
                                                                        w ->
                                                                                w.getMessage()
                                                                                        .getString())
                                                                .toList()));
        check(b.active, "enabled " + title);
        b.onPress(null);
    }

    static boolean hasButton(Screen screen, Component name) {
        return widgets(screen, Button.class).stream().anyMatch(b -> b.getMessage().equals(name));
    }

    static void drain() {
        Runnable job;
        while ((job = tasks.poll()) != null) job.run();
    }
}
