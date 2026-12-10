package net.wwnpq.multitab.mixin;

import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.nbt.CompoundTag;
import net.wwnpq.multitab.multiplayer.ServerAssignment;

import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;

@Mixin(ServerData.class)
abstract class ServerDataMixin implements ServerAssignment {
    @Unique private String tabs$folder = "";
    @Unique private String tabs$profile = "";

    public String tabsFolder() {
        return tabs$folder;
    }

    public String tabsProfile() {
        return tabs$profile;
    }

    public void tabsAssign(String folder, String profile) {
        tabs$folder = folder;
        tabs$profile = profile;
    }

    @Inject(method = "write", at = @At("RETURN"))
    private void tabs$write(CallbackInfoReturnable<CompoundTag> ci) {
        if (!tabs$folder.isEmpty()) ci.getReturnValue().putString("multitab_folder", tabs$folder);
        if (!tabs$profile.isEmpty())
            ci.getReturnValue().putString("multitab_proxy", tabs$profile);
    }

    @Inject(method = "read", at = @At("RETURN"))
    private static void tabs$read(CompoundTag tag, CallbackInfoReturnable<ServerData> ci) {
        ServerAssignment.of(ci.getReturnValue())
                .tabsAssign(
                        tag.getStringOr("multitab_folder", ""),
                        tag.getStringOr("multitab_proxy", ""));
    }

    @Inject(method = "copyNameIconFrom", at = @At("TAIL"))
    private void tabs$copy(ServerData other, CallbackInfo ci) {
        tabsCopy(other);
    }
}
