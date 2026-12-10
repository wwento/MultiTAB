package net.wwnpq.multitab.net;

import static org.junit.jupiter.api.Assertions.*;

import net.wwnpq.multitab.config.ConfigStore;
import net.wwnpq.multitab.proxy.ProxyCheckResult;
import net.wwnpq.multitab.proxy.ProxyProfile;
import net.wwnpq.multitab.proxy.ProxyProtocol;

import org.junit.jupiter.api.*;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.*;
import java.util.*;

class HistoryTest {
    @TempDir Path temp;
    final ProxyProfile p =
            new ProxyProfile(
                    UUID.randomUUID().toString(),
                    "A",
                    ProxyProtocol.HTTP,
                    "localhost",
                    1080,
                    "",
                    "");
    final ProxyCheckResult ok = new ProxyCheckResult(123, NetworkIssue.OK, 15, "de");

    ConfigStore library() throws Exception {
        var lib = new ConfigStore(temp.resolve("data.json"));
        lib.update(d -> d.put(p));
        return lib;
    }

    @Test
    void boundedNewestFirstRoundTrip() throws Exception {
        var lib = library();
        for (int i = 0; i < 34; i++) {
            var r = new ProxyCheckResult(i, NetworkIssue.OK, i, "DE");
            lib.update(d -> d.recordCheck(p, r));
        }
        var history = new ConfigStore(temp.resolve("data.json")).snapshot().history().get(p.id());
        assertEquals(30, history.size());
        assertEquals(33, history.getFirst().at());
        assertEquals(4, history.getLast().at());
    }

    @Test
    void renamePreservesHistoryAndChangedRouteIsMarked() throws Exception {
        var lib = library();
        lib.update(d -> d.recordCheck(p, ok));
        var renamed = new ProxyProfile(p.id(), "B", p.protocol(), p.host(), p.port(), "", "");
        lib.update(d -> d.put(renamed));
        assertEquals(List.of(ok), lib.snapshot().history().get(p.id()));
        var moved = new ProxyProfile(p.id(), "B", p.protocol(), p.host(), 8090, "", "");
        lib.update(d -> d.put(moved));
        assertEquals(NetworkIssue.UPDATED, lib.snapshot().history().get(p.id()).getFirst().issue());
        var before = lib.snapshot();
        lib.update(d -> d.recordCheck(renamed, ok));
        assertSame(before, lib.snapshot());
        lib.update(d -> d.deleteProfile(p.id()));
        assertTrue(lib.snapshot().history().isEmpty());
    }

    @Test
    void concurrentChecksShareOneJobAndDeletionStaysDeleted() throws Exception {
        var lib = library();
        var jobs = new ArrayDeque<Runnable>();
        var service = new ProxyCheckService(jobs::add, profile -> ok);
        var first = service.start(lib, p);
        assertTrue(service.busy(p));
        assertSame(first, service.start(lib, p));
        assertEquals(1, jobs.size());
        lib.update(d -> d.deleteProfile(p.id()));
        jobs.remove().run();
        assertEquals(ok, first.join());
        assertFalse(service.busy(p));
        assertTrue(lib.snapshot().history().isEmpty());
    }

    @Test
    void oldFileWithUppercaseIconAndNoHistoryLoads() throws Exception {
        var path = temp.resolve("old.json");
        Files.writeString(
                path,
                "{\"version\":1,\"folders\":[{\"id\":\""
                        + UUID.randomUUID().toString()
                        + "\",\"name\":\"Old\",\"icon\":\"DIAMOND\",\"parent\":\"\",\"pinned\":false}],\"profiles\":[]}");
        var data = new ConfigStore(path).snapshot();
        assertEquals("diamond", data.folders().getFirst().icon());
        assertTrue(data.history().isEmpty());
    }

    @Test
    void anOldCheckCannotClearTheNewEndpointsCheck() throws Exception {
        var lib = library();
        var jobs = new ArrayDeque<Runnable>();
        var checks = new ProxyCheckService(jobs::add, profile -> ok);
        var first = checks.start(lib, p);
        var edited = new ProxyProfile(p.id(), p.name(), p.protocol(), p.host(), 8092, "", "");
        lib.update(d -> d.put(edited));
        assertFalse(checks.busy(edited));
        var second = checks.start(lib, edited);
        assertNotSame(first, second);
        jobs.remove().run();
        assertTrue(checks.busy(edited));
        assertTrue(lib.snapshot().history().isEmpty());
        jobs.remove().run();
        assertFalse(checks.busy(edited));
        assertEquals(List.of(ok), lib.snapshot().history().get(p.id()));
    }

    @Test
    void successfulCheckIsSavedEvenWithoutScreen() throws Exception {
        var lib = library();
        var service = new ProxyCheckService(Runnable::run, profile -> ok);
        assertEquals(ok, service.start(lib, p).get());
        assertEquals(
                "DE",
                new ConfigStore(temp.resolve("data.json"))
                        .snapshot()
                        .history()
                        .get(p.id())
                        .getFirst()
                        .country());
    }
}
