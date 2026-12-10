package net.wwnpq.multitab.net;

import java.util.*;
import java.util.concurrent.*;
import java.util.function.*;

final class PingBatch<K, V> {
    @FunctionalInterface
    public interface Query<K, V> {
        V run(K key) throws Exception;
    }

    private final ExecutorService workers;
    private final Executor dispatcher;
    private final Query<K, V> query;
    // Only the client thread touches pending. Workers deliver completions through dispatcher.
    private final Map<K, Job> pending = new HashMap<>();

    private final class Job {
        final List<BiConsumer<V, Exception>> callbacks = new ArrayList<>();
        Future<?> future;
    }

    public PingBatch(ExecutorService workers, Executor dispatcher, Query<K, V> query) {
        this.workers = workers;
        this.dispatcher = dispatcher;
        this.query = query;
    }

    public void request(K key, BiConsumer<V, Exception> callback) {
        var existing = pending.get(key);
        if (existing != null) {
            existing.callbacks.add(callback);
            return;
        }
        var job = new Job();
        pending.put(key, job);
        job.callbacks.add(callback);
        try {
            job.future = workers.submit(() -> execute(key, job));
        } catch (RejectedExecutionException ex) {
            finish(key, job, null, ex);
        }
    }

    private void execute(K key, Job job) {
        V value;
        try {
            value = query.run(key);
        } catch (Exception ex) {
            dispatcher.execute(() -> finish(key, job, null, ex));
            return;
        }
        dispatcher.execute(() -> finish(key, job, value, null));
    }

    private void finish(K key, Job job, V value, Exception error) {
        // A cancelled job can finish after a refresh has submitted the same key again.
        if (pending.remove(key, job)) job.callbacks.forEach(c -> c.accept(value, error));
    }

    public void cancel() {
        for (Job job : pending.values()) job.future.cancel(true);
        pending.clear();
        if (workers instanceof ThreadPoolExecutor pool) pool.purge();
    }
}
