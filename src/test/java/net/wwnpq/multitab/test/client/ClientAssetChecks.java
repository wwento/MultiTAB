package net.wwnpq.multitab.test.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.OptionInstance;
import net.minecraft.client.Options;
import net.minecraft.client.TextureFilteringMethod;
import net.minecraft.client.renderer.texture.SpriteLoader;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.metadata.animation.AnimationMetadataSection;
import net.minecraft.client.renderer.texture.atlas.SpriteSources;
import net.minecraft.data.AtlasIds;
import net.minecraft.network.chat.Component;
import net.minecraft.server.packs.PackLocationInfo;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.PathPackResources;
import net.minecraft.server.packs.VanillaPackResourcesBuilder;
import net.minecraft.server.packs.repository.PackSource;
import net.minecraft.server.packs.resources.MultiPackResourceManager;
import net.wwnpq.multitab.gui.IconCatalog;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.nio.file.Files;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import static net.wwnpq.multitab.test.client.Smoke.check;

final class ClientAssetChecks {
    static void run(ClientFixture client, MultiplayerScreenChecks screens) throws Exception {
        SpriteSources.bootstrap();
        var filtering = new OptionInstance<>("options.textureFiltering", OptionInstance.noTooltip(),
                (label, value) -> value.caption(),
                new OptionInstance.Enum<>(List.of(TextureFilteringMethod.values()), TextureFilteringMethod.LEGACY_CODEC),
                TextureFilteringMethod.NONE, OptionInstance.NO_ACTION);
        ClientFixture.set(Options.class, client.mc.options, "textureFiltering", filtering);
        var location = new PackLocationInfo("items", Component.literal("Items"), PackSource.BUILT_IN, Optional.empty());
        var vanilla = new VanillaPackResourcesBuilder().pushJarResources()
                .pushClasspathResources(PackType.CLIENT_RESOURCES, Minecraft.class)
                .exposeNamespace("minecraft").build(location);
        var pack = Files.createTempDirectory(client.dir.toPath(), "item-pack");
        var diamond = pack.resolve("assets/minecraft/textures/item/diamond.png");
        Files.createDirectories(diamond.getParent());
        ImageIO.write(new BufferedImage(32, 32, BufferedImage.TYPE_INT_ARGB), "png", diamond.toFile());

        try (var resources = new MultiPackResourceManager(PackType.CLIENT_RESOURCES,
                List.of(vanilla.fullResources(), new PathPackResources(location, pack)))) {
            var atlas = new SpriteLoader(TextureAtlas.LOCATION_ITEMS, 8192)
                    .loadAndStitch(resources, AtlasIds.ITEMS, 0, Runnable::run, Set.of(AnimationMetadataSection.TYPE))
                    .join();
            WidgetDrawing.itemSprites = atlas.regions();
            try {
                var drawing = WidgetDrawing.create();
                var icons = IconCatalog.search("");
                for (var icon : icons) icon.draw(drawing, 10, 10, 16);
                check(drawing.images.size() == icons.size(), "every folder icon resolves in the stitched item atlas");
                var icon = drawing.getSprite(IconCatalog.get("diamond").sprite());
                check(icon.contents().width() == 32, "folder icons use the active resource pack");
                screens.run();
            } finally {
                WidgetDrawing.itemSprites = Map.of();
                atlas.regions().values().forEach(TextureAtlasSprite::close);
            }
        }
    }
}
