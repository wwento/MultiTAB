package net.wwnpq.multitab.mixin;

import net.minecraft.client.Minecraft;
import net.wwnpq.multitab.net.SessionWeb;

import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.net.Proxy;

@Mixin(Minecraft.class)
abstract class MinecraftMixin {
    @Shadow @Final private Proxy proxy;

    // Authlib captures this proxy at startup. Limit the relay to service construction
    // so the client can still restore the launcher's proxy after a disconnect.
    @Redirect(
            method = "<init>",
            slice = @Slice(
                    from = @At(value = "FIELD", opcode = Opcodes.PUTFIELD, target = "Lnet/minecraft/client/Minecraft;proxy:Ljava/net/Proxy;"),
                    to = @At(value = "FIELD", opcode = Opcodes.PUTFIELD, target = "Lnet/minecraft/client/Minecraft;services:Lnet/minecraft/server/Services;")),
            at = @At(value = "FIELD", opcode = Opcodes.GETFIELD, target = "Lnet/minecraft/client/Minecraft;proxy:Ljava/net/Proxy;"))
    private Proxy tabs$account(Minecraft client) {
        return SessionWeb.accountProxy(proxy);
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
