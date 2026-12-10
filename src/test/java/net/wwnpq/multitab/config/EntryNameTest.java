package net.wwnpq.multitab.config;

import static net.wwnpq.multitab.config.EntryName.truncate;
import static net.wwnpq.multitab.config.EntryName.validate;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.*;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.*;

class EntryNameTest {
    @ParameterizedTest
    @ValueSource(strings = {"", "   ", "\t", "x\ny", "1234567890123456789012345"})
    void invalidNames(String s) {
        assertThrows(IllegalArgumentException.class, () -> validate(s));
    }

    @Test
    void unicodeBoundary() {
        assertEquals("💎".repeat(24), validate("💎".repeat(24)));
        assertThrows(IllegalArgumentException.class, () -> validate("💎".repeat(25)));
    }

    @Test
    void liveLimitPreservesUnicode() {
        assertEquals("💎".repeat(24), truncate("💎".repeat(25), 24));
    }

    @Test
    void trimSpaces() {
        assertEquals("Друзья", validate("  Друзья  "));
    }
}
