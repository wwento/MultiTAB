package net.wwnpq.multitab.config;

import java.util.Locale;
import java.util.Objects;
import java.util.UUID;

public record ServerFolder(String id, String name, String icon, String parent, boolean pinned) {
    public static final String ROOT = "";

    public ServerFolder {
        id = UUID.fromString(id).toString();
        name = EntryName.validate(name);
        icon = Objects.requireNonNull(icon).toLowerCase(Locale.ROOT);
        if (!icon.matches("[a-z0-9_]{1,96}")) throw new IllegalArgumentException("icon");
        Objects.requireNonNull(parent);
    }
}
