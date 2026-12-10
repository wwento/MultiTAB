package net.wwnpq.multitab.config;

import static org.junit.jupiter.api.Assertions.*;

import net.wwnpq.multitab.proxy.ProxyProfile;
import net.wwnpq.multitab.proxy.ProxyProtocol;

import org.junit.jupiter.api.Test;

import java.util.*;

class FolderIndexTest {
    @Test
    void largeForestMatchesParentWalkAndCounts() {
        var random = new Random(263);
        var folders = new ArrayList<ServerFolder>();
        var parents = new HashMap<String, String>();
        for (int i = 0; i < 2048; i++) {
            String id = new UUID(0, i + 1).toString();
            String parent = i % 8 == 0 ? "" : folders.get(random.nextInt(i)).id();
            folders.add(new ServerFolder(id, "Group " + i, "book", parent, i % 13 == 0));
            parents.put(id, parent);
        }
        Collections.shuffle(folders, random);
        var data = new MultiTabConfig(1, folders, List.of());
        var direct = new HashMap<String, Integer>();
        var expected = new HashMap<String, Integer>();
        for (int i = 0; i < 12_000; i++) {
            String id = folders.get(random.nextInt(folders.size())).id();
            String sought = folders.get(random.nextInt(folders.size())).id();
            boolean found = false;
            direct.merge(id, 1, Integer::sum);
            for (String p = id; !p.isEmpty(); p = parents.get(p)) {
                if (p.equals(sought)) found = true;
                expected.merge(p, 1, Integer::sum);
            }
            assertEquals(found, data.contains(sought, id));
        }
        data.includeSubfolderCounts(direct);
        assertEquals(expected, direct);
        var order =
                folders.stream()
                        .sorted(
                                Comparator.comparing(ServerFolder::pinned)
                                        .reversed()
                                        .thenComparing(data::path, String.CASE_INSENSITIVE_ORDER))
                        .toList();
        assertEquals(order, data.tabs());
        assertSame(data.tabs(), data.tabs());
        var profile =
                new ProxyProfile(
                        UUID.randomUUID().toString(),
                        "Home",
                        ProxyProtocol.HTTP,
                        "localhost",
                        1080,
                        "",
                        "");
        assertSame(data.tabs(), data.put(profile).tabs());
    }

    @Test
    void deepTreesAndDisconnectedCyclesAreHandledWithoutRecursion() {
        var chain = new ArrayList<ServerFolder>();
        String parent = "";
        for (int i = 0; i < 10_000; i++) {
            var next = new ServerFolder(new UUID(0, i + 1).toString(), "F", "book", parent, false);
            chain.add(next);
            parent = next.id();
        }
        var data = new MultiTabConfig(1, chain, List.of());
        assertTrue(data.contains(chain.getFirst().id(), chain.getLast().id()));
        assertFalse(data.contains(chain.getLast().id(), chain.getFirst().id()));
        var root = chain.getFirst();
        chain.set(0, new ServerFolder(root.id(), root.name(), root.icon(), parent, false));
        assertThrows(IllegalArgumentException.class, () -> new MultiTabConfig(1, chain, List.of()));
    }
}
