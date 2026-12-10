package net.wwnpq.multitab;

import net.fabricmc.api.ClientModInitializer;
import net.wwnpq.multitab.net.SessionWeb;

public final class MultiTab implements ClientModInitializer {
    @Override
    public void onInitializeClient() {
        SessionWeb.installSelector();
    }
}
