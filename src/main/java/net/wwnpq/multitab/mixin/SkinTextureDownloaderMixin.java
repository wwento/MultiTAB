package net.wwnpq.multitab.mixin;

import net.minecraft.client.renderer.texture.SkinTextureDownloader;
import net.wwnpq.multitab.net.SessionWeb;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;

import java.net.Proxy;

@Mixin(SkinTextureDownloader.class)
abstract class SkinTextureDownloaderMixin {
    @ModifyArg(
            method = "downloadSkin",
            at =
                    @At(
                            value = "INVOKE",
                            target =
                                    "Ljava/net/URL;openConnection(Ljava/net/Proxy;)Ljava/net/URLConnection;"),
            index = 0)
    private Proxy tabs$skin(Proxy startup) {
        return SessionWeb.proxy(startup);
    }
}
