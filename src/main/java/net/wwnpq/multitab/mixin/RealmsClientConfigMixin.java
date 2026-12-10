package net.wwnpq.multitab.mixin;

import com.mojang.realmsclient.client.RealmsClientConfig;

import net.wwnpq.multitab.net.SessionWeb;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.net.Proxy;

@Mixin(RealmsClientConfig.class)
abstract class RealmsClientConfigMixin {
    @ModifyVariable(method = "setProxy", at = @At("HEAD"), argsOnly = true)
    private static Proxy tabs$startup(Proxy candidate) {
        return SessionWeb.forPermanentConfig(candidate);
    }

    @Inject(method = "getProxy", at = @At("RETURN"), cancellable = true)
    private static void tabs$route(CallbackInfoReturnable<Proxy> cir) {
        cir.setReturnValue(SessionWeb.proxy(cir.getReturnValue()));
    }
}
