package net.wwnpq.multitab.config;

import java.util.Objects;

public final class EntryName {
    public static final int MAX_LENGTH = 24;

    private EntryName() {}

    public static String validate(String s) {
        s = Objects.requireNonNull(s).strip();
        if (s.isEmpty()
                || s.codePointCount(0, s.length()) > MAX_LENGTH
                || s.codePoints().anyMatch(Character::isISOControl))
            throw new IllegalArgumentException("name");
        return s;
    }

    public static String truncate(String value, int limit) {
        return value.codePointCount(0, value.length()) <= limit
                ? value
                : value.substring(0, value.offsetByCodePoints(0, limit));
    }
}
