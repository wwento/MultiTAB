package net.wwnpq.multitab.gui;

import net.minecraft.network.chat.Component;
import net.wwnpq.multitab.MultiTabText;

import java.util.Set;

final class UiErrors {
    static Component message(Exception e) {
        String key = String.valueOf(e.getMessage());
        if (e instanceof NumberFormatException) key = "port";
        return MultiTabText.tr(
                "error."
                        + (Set.of("port", "name", "parent", "credentials", "duplicate", "host")
                                        .contains(key)
                                ? key
                                : "save"));
    }
}
