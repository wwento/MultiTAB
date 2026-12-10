package net.wwnpq.multitab.net;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.*;

import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;

class PingBatchTest {
    final ExecutorService workers = Executors.newFixedThreadPool(2);
    final BlockingQueue<Runnable> main = new LinkedBlockingQueue<>();

    @AfterEach
    void stop() {
        workers.shutdownNow();
    }

    Runnable next() throws Exception {
        return Objects.requireNonNull(main.poll(4, TimeUnit.SECONDS));
    }

    @Test
    void deduplicateAndDispatch() throws Exception {
        var count = new AtomicInteger();
        var batch =
                new PingBatch<String, Integer>(workers, main::add, k -> count.incrementAndGet());
        var seen = new ArrayList<Integer>();
        batch.request("same", (v, e) -> seen.add(v));
        batch.request("same", (v, e) -> seen.add(v));
        next().run();
        assertEquals(List.of(1, 1), seen);
        assertEquals(1, count.get());
    }

    @Test
    void staleCompletionCannotReplaceRefresh() throws Exception {
        var count = new AtomicInteger();
        var seen = new ArrayList<Integer>();
        var batch =
                new PingBatch<String, Integer>(workers, main::add, k -> count.incrementAndGet());
        batch.request("a", (v, e) -> seen.add(v));
        var stale = next();
        batch.cancel();
        batch.request("a", (v, e) -> seen.add(v));
        next().run();
        stale.run();
        assertEquals(List.of(2), seen);
    }

    @Test
    void cancelInterruptsActive() throws Exception {
        var entered = new CountDownLatch(1);
        var exited = new CountDownLatch(1);
        var batch =
                new PingBatch<String, Integer>(
                        workers,
                        main::add,
                        k -> {
                            entered.countDown();
                            try {
                                new CountDownLatch(1).await();
                            } finally {
                                exited.countDown();
                            }
                            return 1;
                        });
        batch.request("a", (v, e) -> fail());
        assertTrue(entered.await(3, TimeUnit.SECONDS));
        batch.cancel();
        assertTrue(exited.await(3, TimeUnit.SECONDS));
        next().run();
    }

    @Test
    void rejectedSubmissionReleasesTheKey() {
        workers.shutdown();
        var batch = new PingBatch<String, Integer>(workers, main::add, key -> 7);
        var rejections = new AtomicInteger();
        for (int i = 0; i < 2; i++) {
            batch.request(
                    "same",
                    (value, error) -> {
                        assertInstanceOf(RejectedExecutionException.class, error);
                        rejections.incrementAndGet();
                    });
        }
        assertEquals(2, rejections.get());
        batch.cancel();
    }

    @Test
    void failureCanRetry() throws Exception {
        var fail = new AtomicBoolean(true);
        var batch =
                new PingBatch<String, Integer>(
                        workers,
                        main::add,
                        k -> {
                            if (fail.getAndSet(false)) throw new java.io.IOException();
                            return 7;
                        });
        batch.request("a", (v, e) -> assertInstanceOf(java.io.IOException.class, e));
        next().run();
        batch.request("a", (v, e) -> assertEquals(7, v));
        next().run();
    }
}
