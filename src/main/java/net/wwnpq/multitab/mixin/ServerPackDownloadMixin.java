package net.wwnpq.multitab.mixin;

import net.wwnpq.multitab.net.SessionWeb;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;

import java.net.Proxy;

@Mixin(targets = "net.minecraft.client.resources.server.DownloadedPackSource$4")
abstract class ServerPackDownloadMixin {
    @ModifyArg(
            method = "download",
            at =
                    @At(
                            value = "INVOKE",
                            target =
                                    "Lnet/minecraft/server/packs/DownloadQueue$BatchConfig;<init>(Lcom/google/common/hash/HashFunction;ILjava/util/Map;Ljava/net/Proxy;Lnet/minecraft/util/HttpUtil$DownloadProgressListener;)V"),
            index = 3)
    private Proxy tabs$pack(Proxy startup) {
        return SessionWeb.packProxy(startup);
    }
}
