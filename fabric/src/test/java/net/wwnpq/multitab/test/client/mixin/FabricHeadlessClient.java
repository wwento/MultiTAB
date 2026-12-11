package net.wwnpq.multitab.test.client.mixin;

import net.fabricmc.loader.impl.game.minecraft.Hooks;
import net.minecraft.client.main.Main;
import net.wwnpq.multitab.test.client.ClientPackChecks;
import net.wwnpq.multitab.test.client.Smoke;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.io.File;

@Mixin(Main.class)
abstract class FabricHeadlessClient {
    @Inject(method="main", at=@At("HEAD"), cancellable=true)
    private static void runTests(String[] args, CallbackInfo callback) throws Exception {
        Hooks.startClient(new File("."), null);
        Smoke.main(args);
        ClientPackChecks.checkMultiplayerLabels(packs -> {});
        System.out.println("MULTITAB_FABRIC_RESOURCES_OK");
        callback.cancel();
    }
}
