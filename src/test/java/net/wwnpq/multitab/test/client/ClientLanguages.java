package net.wwnpq.multitab.test.client;

import static net.wwnpq.multitab.test.client.Smoke.check;

import com.google.gson.JsonObject;

import net.minecraft.client.resources.language.LanguageManager;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.Component;
import net.minecraft.server.packs.*;
import net.minecraft.server.packs.repository.PackSource;
import net.minecraft.server.packs.resources.MultiPackResourceManager;
import net.wwnpq.multitab.MultiTabText;

import java.nio.file.*;
import java.util.*;

final class ClientLanguages {
    static LanguageManager manager(ClientFixture client) {
        return new LanguageManager(client.mc, "en_us", language -> {});
    }

    static void run(ClientFixture client) throws Exception {
        Map<String, String> labels =
                new HashMap<>(
                        Map.of(
                                "en_us", "All", "ru_ru", "Все", "uk_ua", "Усі", "zh_cn", "全部",
                                "hi_in", "सभी", "es_es", "Todos", "fr_fr", "Tous"));
        for (String code : List.of("es_mx", "es_ar", "es_cl", "es_ec", "es_uy", "es_ve"))
            labels.put(code, "Todos");
        for (String code : List.of("fr_ca", "fr_ch")) labels.put(code, "Tous");
        for (String code : List.of("zh_tw", "zh_hk")) labels.put(code, "全部");
        Path jar = Path.of("mods", System.getProperty("multitab.smoke.jar"));
        // The headless client has no downloaded language index, so the test pack declares the locales.
        Path vanilla = Files.createTempDirectory(client.dir.toPath(), "language-pack");
        Path vanillaEnglish = vanilla.resolve("assets/minecraft/lang/en_us.json");
        Files.createDirectories(vanillaEnglish.getParent());
        try (var in = Language.class.getResourceAsStream("/assets/minecraft/lang/en_us.json")) {
            if (in != null) Files.copy(in, vanillaEnglish);
        }
        var languages = new JsonObject();
        labels.keySet()
                .forEach(
                        code -> {
                            var entry = new JsonObject();
                            entry.addProperty("region", code);
                            entry.addProperty("name", code);
                            entry.addProperty("bidirectional", false);
                            languages.add(code, entry);
                        });
        var metadata = new JsonObject();
        metadata.add("language", languages);
        Files.writeString(vanilla.resolve("pack.mcmeta"), metadata.toString());
        var location =
                new PackLocationInfo(
                        "game",
                        Component.literal("Test pack"),
                        PackSource.BUILT_IN,
                        Optional.empty());
        var original = Language.getInstance();
        try (var zip = FileSystems.newFileSystem(jar);
                var resources =
                        new MultiPackResourceManager(
                                PackType.CLIENT_RESOURCES,
                                List.of(
                                        new PathPackResources(location, vanilla),
                                        new PathPackResources(location, zip.getPath("/"))))) {
            var manager = manager(client);
            for (var entry : labels.entrySet()) {
                manager.setSelected(entry.getKey());
                manager.onResourceManagerReload(resources);
                check(
                        MultiTabText.tr("all").getString().equals(entry.getValue()),
                        "Minecraft language selection loads "
                                + entry.getKey()
                                + " from shipped jar");
            }
        } finally {
            Language.inject(original);
        }
    }
}
