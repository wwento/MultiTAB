package net.wwnpq.multitab.config;

import java.lang.management.ManagementFactory;
import java.util.*;

public final class FolderBenchmark {
    static volatile long checksum;

    public static void main(String[] args) {
        var folders = new ArrayList<ServerFolder>();
        for (int i = 0; i < 180; i++) {
            String id = new UUID(0, i + 1).toString();
            String parent = i % 6 == 0 ? "" : folders.getLast().id();
            folders.add(new ServerFolder(id, "Folder " + i, "book", parent, i % 12 == 0));
        }
        var snapshot = new MultiTabConfig(1, folders, List.of());
        var bean = (com.sun.management.ThreadMXBean) ManagementFactory.getThreadMXBean();
        var times = new long[7];
        var heap = new long[7];
        for (int pass = -3; pass < 7; pass++) {
            long bytes = bean.getCurrentThreadAllocatedBytes(),
                    start = System.nanoTime(),
                    result = 0;
            for (int view = 0; view < 12; view++) {
                String selected = snapshot.tabs().get(view).id();
                for (int row = 0; row < 3000; row++)
                    if (snapshot.contains(selected, folders.get(row % folders.size()).id()))
                        result++;
            }
            checksum = result;
            if (pass >= 0) {
                times[pass] = System.nanoTime() - start;
                heap[pass] = bean.getCurrentThreadAllocatedBytes() - bytes;
            }
        }
        Arrays.sort(times);
        Arrays.sort(heap);
        System.out.printf(
                Locale.ROOT,
                "median=%.2f ms allocated=%.2f MiB checksum=%d%n",
                times[3] / 1e6,
                heap[3] / 1048576d,
                checksum);
    }
}
