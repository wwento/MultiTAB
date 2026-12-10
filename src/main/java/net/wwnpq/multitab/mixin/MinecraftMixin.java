package net.wwnpq.multitab.mixin;

import net.minecraft.client.Minecraft;
import net.wwnpq.multitab.net.SessionWeb;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.net.Proxy;

@Mixin(Minecraft.class)
abstract class MinecraftMixin {
    @ModifyArg(
            method = "<init>",
            at =
                    @At(
                            value = "INVOKE",
                            target =
                                    "Lcom/mojang/authlib/services/MinecraftServicesDiscoveryService;create(Ljava/net/Proxy;Z)Lcom/mojang/authlib/services/MinecraftServicesDiscoveryService;"),
            index = 0)
    private Proxy tabs$account(Proxy startup) {
        return SessionWeb.accountProxy(startup);
    }

    @Inject(method = "close", at = @At("HEAD"))
    private void tabs$shutdown(org.spongepowered.asm.mixin.injection.callback.CallbackInfo ci) {
        SessionWeb.shutdown();
    }

    @Inject(method = "getProxy", at = @At("RETURN"), cancellable = true)
    private void tabs$web(CallbackInfoReturnable<Proxy> cir) {
        cir.setReturnValue(SessionWeb.proxy(cir.getReturnValue()));
    }
}
