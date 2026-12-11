package net.wwnpq.multitab.test.client.mixin;

import net.minecraft.client.main.Main;
import net.minecraftforge.resource.ResourcePackLoader;
import net.wwnpq.multitab.test.client.ClientPackChecks;
import net.wwnpq.multitab.test.client.Smoke;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Main.class)
abstract class HeadlessMain {
    @Inject(method="main",at=@At("HEAD"),cancellable=true)
    private static void runHeadless(String[] args, CallbackInfo ci) throws Exception {
        Smoke.main(args);
        ClientPackChecks.checkMultiplayerLabels(packs -> ResourcePackLoader.loadResourcePacks(packs, true));
        System.out.println("MULTITAB_FORGE_RESOURCES_OK");
        ci.cancel();
    }
}
