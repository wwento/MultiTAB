package net.wwnpq.multitab.config;


import static org.junit.jupiter.api.Assertions.*;

import net.wwnpq.multitab.proxy.ProxyProfile;
import net.wwnpq.multitab.proxy.ProxyProtocol;

import org.junit.jupiter.api.*;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.*;
import java.util.*;

class ConfigStoreTest {
    @TempDir Path temp;
    final String a = UUID.randomUUID().toString(),
            b = UUID.randomUUID().toString(),
            c = UUID.randomUUID().toString();
    final ServerFolder parent = new ServerFolder(a, "Игры", "compass", "", false);
    final ServerFolder child = new ServerFolder(b, "Друзья", "diamond", a, true);
    final MultiTabConfig base = new MultiTabConfig(1, List.of(parent, child), List.of());

    ProxyProfile profile(ProxyProtocol protocol, int port, String u, String pw) {
        return new ProxyProfile(c, "Дом", protocol, "localhost", port, u, pw);
    }

    @Test
    void tabsPinAndPath() {
        assertEquals(child, base.tabs().getFirst());
        assertEquals("Игры / Друзья", base.path(child));
    }

    @Test
    void filterDescendants() {
        assertTrue(base.contains(a, b));
        assertFalse(base.contains(b, a));
        assertTrue(base.contains("", c));
        assertFalse(base.contains(a, c));
    }

    @Test
    void deleteReparents() {
        var d = base.deleteFolder(a);
        assertEquals("", d.folder(b).parent());
        assertNull(d.folder(a));
        assertEquals(1, d.folders().size());
    }

    @Test
    void promotionHandlesSiblingCollision() {
        var d = base.put(new ServerFolder(c, child.name(), "redstone", "", false)).deleteFolder(a);
        assertEquals("Друзья (2)", d.folder(b).name());
        assertEquals("", d.folder(b).parent());
    }

    @Test
    void cycleRejected() {
        assertThrows(
                IllegalArgumentException.class,
                () -> base.put(new ServerFolder(a, "A", "diamond", b, false)));
    }

    @Test
    void missingParentRejected() {
        assertThrows(
                IllegalArgumentException.class,
                () ->
                        base.put(
                                new ServerFolder(
                                        UUID.randomUUID().toString(), "A", "diamond", c, false)));
    }

    @Test
    void siblingDuplicateRejected() {
        assertThrows(
                IllegalArgumentException.class,
                () -> base.put(new ServerFolder(c, "игры", "diamond", "", false)));
    }

    @Test
    void namesCanRepeatInDifferentParents() {
        assertEquals(
                3, base.put(new ServerFolder(c, "Игры", "emerald", a, false)).folders().size());
    }

    @Test
    void renamePreservesKey() {
        assertEquals(
                "New / Друзья",
                base.put(new ServerFolder(a, "New", "redstone", "", true)).path(child));
    }

    @Test
    void missingProfileNeverGoesDirect() {
        var d = base.put(profile(ProxyProtocol.HTTP, 80, "", "")).deleteProfile(c);
        assertThrows(IllegalArgumentException.class, () -> d.profile(c));
        assertNull(d.profile(""));
    }

    @Test
    void duplicateProfileRejected() {
        var d = base.put(profile(ProxyProtocol.HTTP, 80, "", ""));
        assertThrows(
                IllegalArgumentException.class,
                () ->
                        d.put(
                                new ProxyProfile(
                                        a, "дом", ProxyProtocol.SOCKS5, "localhost", 1, "", "")));
    }

    @Test
    void roundTrip() throws Exception {
        Path file = temp.resolve("config/tabs.json");
        var lib = new ConfigStore(file);
        lib.update(d -> base.put(profile(ProxyProtocol.SOCKS5, 1080, "alex", "pw")));
        assertEquals(lib.snapshot(), new ConfigStore(file).snapshot());
        var reopened = new ConfigStore(file);
        reopened.update(d -> d.deleteFolder(a).deleteProfile(c));
        assertEquals("", new ConfigStore(file).snapshot().folder(b).parent());
    }

    @Test
    void invalidMutationIsAtomic() throws Exception {
        Path p = temp.resolve("store.json");
        var lib = new ConfigStore(p);
        lib.update(d -> base);
        String before = Files.readString(p);
        assertThrows(
                IllegalArgumentException.class,
                () -> lib.update(d -> d.put(new ServerFolder(a, "cycle", "compass", b, false))));
        assertEquals(base, lib.snapshot());
        assertEquals(before, Files.readString(p));
    }

    @Test
    void firstLaunchStartsWithAnEmptyCatalogAndWritesTheSelectedProfile() throws Exception {
        Path directory = temp.resolve("config");
        ConfigStore store = ConfigStore.open(directory);
        assertTrue(store.available());
        assertTrue(store.snapshot().folders().isEmpty());
        assertTrue(store.snapshot().profiles().isEmpty());
        assertTrue(store.snapshot().history().isEmpty());
        assertFalse(Files.exists(directory));
        var proxy = new ProxyProfile(c, "Home", ProxyProtocol.HTTP, "localhost", 1080, "", "");
        store.update(config -> config.put(proxy));
        try (var files = Files.list(directory)) {
            assertEquals(List.of(directory.resolve("multitab.json")), files.toList());
        }
        assertEquals(List.of(proxy), ConfigStore.open(directory).snapshot().profiles());
    }

    @Test
    void damagedConfigBlocksWritesAndKeepsOriginalBytes() throws Exception {
        Path file = temp.resolve("multitab.json");
        Files.writeString(file, "{broken");
        ConfigStore store = ConfigStore.open(temp);
        assertFalse(store.available());
        assertThrows(java.io.IOException.class, () -> store.update(config -> base));
        assertEquals("{broken", Files.readString(file));
    }

    @Test
    void editingAnOlderConfigKeepsItsWireFormat() throws Exception {
        Path file = temp.resolve("multitab.json");
        Files.writeString(
                file,
                """
                {
                  "version": 1,
                  "folders": [{"id":"%s","name":"Games","icon":"diamond","parent":"","pinned":true}],
                  "profiles": [{"id":"%s","name":"Home","protocol":"SOCKS5","host":"localhost",
                                "port":1080,"user":"player","password":"test"}],
                  "history": {"%s":[{"at":123,"issue":"OK","tcpMillis":15,"country":"DE"}]}
                }
                """
                        .formatted(a, c, c));
        var store = new ConfigStore(file);
        ProxyProfile profile = store.snapshot().profile(c);
        var renamed =
                new ProxyProfile(
                        c,
                        "Evening",
                        profile.protocol(),
                        profile.host(),
                        profile.port(),
                        profile.user(),
                        profile.password());
        store.update(config -> config.put(renamed));
        var json = com.google.gson.JsonParser.parseString(Files.readString(file)).getAsJsonObject();
        assertEquals(Set.of("version", "folders", "profiles", "history"), json.keySet());
        var reopened = new ConfigStore(file).snapshot();
        assertEquals("Evening", reopened.profile(c).name());
        assertTrue(profile.sameEndpoint(reopened.profile(c)));
        assertTrue(reopened.folder(a).pinned());
        assertEquals(store.snapshot().history(), reopened.history());
        assertEquals("DE", reopened.history().get(c).getFirst().country());
    }

    @Test
    void corruptFilePreserved() throws Exception {
        Path p = temp.resolve("bad.json");
        Files.writeString(p, "broken");
        assertThrows(RuntimeException.class, () -> new ConfigStore(p));
        assertEquals("broken", Files.readString(p));
    }

    @Test
    void readErrorPreventsOverwriteAndDirectFallback() throws Exception {
        Path p = temp.resolve("bad.json");
        Files.writeString(p, "broken");
        var lib = ConfigStore.unavailable(p, new java.io.IOException());
        assertFalse(lib.available());
        assertThrows(IllegalArgumentException.class, () -> lib.snapshot().profile(c));
        assertThrows(java.io.IOException.class, () -> lib.update(d -> base));
        assertEquals("broken", Files.readString(p));
    }

    @Test
    void failedWriteKeepsSnapshot() throws Exception {
        Path p = temp.resolve("sub/db");
        var lib = new ConfigStore(p);
        Files.writeString(p.getParent(), "file");
        assertThrows(java.io.IOException.class, () -> lib.update(d -> base));
        assertTrue(lib.snapshot().folders().isEmpty());
    }

    @Test
    void unknownFormatRejected() {
        assertThrows(
                IllegalArgumentException.class, () -> new MultiTabConfig(2, List.of(), List.of()));
    }
}
