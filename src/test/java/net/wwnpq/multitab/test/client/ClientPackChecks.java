package net.wwnpq.multitab.test.client;

import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.multiplayer.JoinMultiplayerScreen;
import net.minecraft.client.resources.ClientPackSource;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.repository.PackRepository;
import net.minecraft.server.packs.resources.MultiPackResourceManager;
import net.minecraft.world.level.validation.DirectoryValidator;

import java.nio.file.Files;
import java.util.List;
import java.util.function.Consumer;

public final class ClientPackChecks {
    public static void checkMultiplayerLabels(Consumer<PackRepository> registerPacks) throws Exception {
        var fixture = new ClientFixture();
        var assets = Files.createDirectory(fixture.dir.toPath().resolve("assets"));
        // A headless game has no downloaded vanilla language index.
        Files.writeString(assets.resolve("pack.mcmeta"),
                "{\"language\":{\"ru_ru\":{\"region\":\"RU\",\"name\":\"Russian\",\"bidirectional\":false}}}");
        var packs = new PackRepository(new ClientPackSource(assets, new DirectoryValidator(path -> false)));
        registerPacks.accept(packs);
        packs.reload();
        packs.setSelected(List.of());
        try (var resources = new MultiPackResourceManager(PackType.CLIENT_RESOURCES, packs.openAllSelected())) {
            var languages = ClientLanguages.manager(fixture);
            for (String code : List.of("en_us", "ru_ru")) {
                languages.setSelected(code);
                languages.onResourceManagerReload(resources);
                var screen = new JoinMultiplayerScreen(null);
                fixture.gui.setScreen(screen);
                var labels = ClientFixture.widgets(screen, Button.class).stream()
                        .map(button -> button.getMessage().getString()).toList();
                var expected = code.equals("en_us") ? List.of("+ Folder", "All", "Proxies")
                        : List.of("+ Папка", "Все", "Прокси");
                Smoke.check(labels.containsAll(expected), "multiplayer labels in " + code + ": " + labels
                        + " (selected packs " + packs.getSelectedIds() + ")");
                fixture.gui.setScreen(null);
            }
            Smoke.check(resources.getResource(Identifier.fromNamespaceAndPath("multitab", "textures/flags/u.png"))
                    .isPresent(), "country flags available through the client resource manager");
        }
    }
}
