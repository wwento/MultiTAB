package net.wwnpq.multitab.mixin;

import static net.wwnpq.multitab.MultiTabText.tr;

import it.unimi.dsi.fastutil.booleans.BooleanConsumer;

import net.minecraft.client.gui.components.*;
import net.minecraft.client.gui.screens.*;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.network.chat.Component;
import net.wwnpq.multitab.config.EntryName;
import net.wwnpq.multitab.gui.EditProxyScreen;
import net.wwnpq.multitab.gui.NameField;
import net.wwnpq.multitab.multiplayer.MultiplayerState;
import net.wwnpq.multitab.multiplayer.ServerAssignment;

import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;

import java.util.*;

@Mixin(ManageServerScreen.class)
abstract class ManageServerScreenMixin extends Screen {
    @Shadow @Final private ServerData serverData;
    @Shadow private EditBox nameEdit;
    @Shadow private EditBox ipEdit;

    @Shadow
    protected abstract void updateAddButtonStatus();

    @Unique private static final int tabs$serverNameLimit = 32;
    @Unique private String tabs$name, tabs$ip;

    protected ManageServerScreenMixin(Component title) {
        super(title);
    }

    @Inject(method = "<init>", at = @At("RETURN"))
    private void tabs$default(
            Screen back,
            Component title,
            BooleanConsumer callback,
            ServerData data,
            CallbackInfo ci) {
        if (data.name.isEmpty() && data.ip.isEmpty())
            ServerAssignment.of(data).tabsAssign(MultiplayerState.selectedFolderId, "");
    }

    @Inject(method = "init", at = @At("HEAD"))
    private void tabs$remember(CallbackInfo ci) {
        if (nameEdit != null) {
            tabs$name = nameEdit.getValue();
            tabs$ip = ipEdit.getValue();
        }
    }

    @Inject(method = "init", at = @At("TAIL"))
    private void tabs$selectors(CallbackInfo ci) {
        NameField.limit(nameEdit, tabs$serverNameLimit, ignored -> updateAddButtonStatus());
        nameEdit.setValue(
                EntryName.truncate(
                        tabs$name == null ? serverData.name : tabs$name, tabs$serverNameLimit));
        if (tabs$ip != null) ipEdit.setValue(tabs$ip);
        var a = ServerAssignment.of(serverData);
        var data = MultiplayerState.store().snapshot();
        List<String> folders = new ArrayList<>(List.of(""));
        data.tabs().forEach(f -> folders.add(f.id()));
        String folder = data.folder(a.tabsFolder()) == null ? "" : a.tabsFolder();
        List<String> profiles = new ArrayList<>(List.of(""));
        data.profiles().forEach(p -> profiles.add(p.id()));
        if (!profiles.contains(a.tabsProfile())) profiles.add(a.tabsProfile());
        int x = width / 2 - 100, y = height / 4 + 94;
        addRenderableWidget(
                CycleButton.<String>builder(
                                s ->
                                        s.isEmpty()
                                                ? tr("root")
                                                : Component.literal(data.path(data.folder(s))),
                                folder)
                        .withValues(folders)
                        .create(
                                x,
                                y,
                                87,
                                18,
                                tr("folder"),
                                (b, v) -> a.tabsAssign(v, a.tabsProfile())));
        addRenderableWidget(
                CycleButton.<String>builder(
                                s -> {
                                    if (s.isEmpty()) return tr("direct");
                                    return data.profiles().stream()
                                            .filter(p -> p.id().equals(s))
                                            .findFirst()
                                            .<Component>map(p -> Component.literal(p.name()))
                                            .orElse(tr("missing"));
                                },
                                a.tabsProfile())
                        .withValues(profiles)
                        .create(
                                x + 89,
                                y,
                                89,
                                18,
                                tr("proxy"),
                                (b, v) -> a.tabsAssign(a.tabsFolder(), v)));
        addRenderableWidget(
                Button.builder(
                                Component.literal("+"),
                                b ->
                                        minecraft.gui.setScreen(
                                                new EditProxyScreen(
                                                        this,
                                                        p -> a.tabsAssign(a.tabsFolder(), p.id()))))
                        .bounds(x + 180, y, 20, 18)
                        .build());
    }

    @Inject(method = "extractRenderState", at = @At("TAIL"))
    private void tabs$count(
            net.minecraft.client.gui.GuiGraphicsExtractor graphics,
            int mouseX,
            int mouseY,
            float delta,
            CallbackInfo ci) {
        String s = nameEdit.getValue();
        String count = s.codePointCount(0, s.length()) + "/" + tabs$serverNameLimit;
        graphics.text(font, count, width / 2 + 99 - font.width(count), 53, 0xffaaaaaa);
    }
}
