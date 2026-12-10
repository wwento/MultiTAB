package net.wwnpq.multitab;

import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;

public final class MultiTabText {
    private MultiTabText() {}

    public static MutableComponent tr(String key, Object... args) {
        return Component.translatable("tabs." + key, args);
    }
}
