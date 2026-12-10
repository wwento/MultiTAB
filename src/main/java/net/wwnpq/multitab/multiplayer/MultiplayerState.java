package net.wwnpq.multitab.multiplayer;

import net.minecraft.client.Minecraft;
import net.wwnpq.multitab.config.ConfigStore;
import net.wwnpq.multitab.config.ServerFolder;

public final class MultiplayerState {
    private static ConfigStore store;
    public static String selectedFolderId = ServerFolder.ROOT;

    public static synchronized ConfigStore store() {
        if (store == null) {
            var directory = Minecraft.getInstance().gameDirectory.toPath().resolve("config");
            store = ConfigStore.open(directory);
        }
        return store;
    }
}
