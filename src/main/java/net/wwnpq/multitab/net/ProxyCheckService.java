package net.wwnpq.multitab.net;

import net.wwnpq.multitab.config.ConfigStore;
import net.wwnpq.multitab.platform.PlatformStatus;
import net.wwnpq.multitab.proxy.ProxyCheckResult;
import net.wwnpq.multitab.proxy.ProxyProfile;

import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.*;
import java.util.function.Function;

public final class ProxyCheckService {
    private record Check(ProxyProfile profile, CompletableFuture<ProxyCheckResult> result) {}

    private final Map<String, Check> running = new HashMap<>();
    private final Executor workers;
    private final Function<ProxyProfile, ProxyCheckResult> probe;

    public static final ProxyCheckService CLIENT =
            new ProxyCheckService(
                    Executors.newFixedThreadPool(
                            3,
                            Thread.ofPlatform()
                                    .daemon()
                                    .name("MultiTAB proxy check ", 0)
                                    .factory()),
                    profile -> ProxyCheck.check(profile, PlatformStatus.clientLoops()));

    public ProxyCheckService(Executor workers, Function<ProxyProfile, ProxyCheckResult> probe) {
        this.workers = workers;
        this.probe = probe;
    }

    public synchronized boolean busy(ProxyProfile profile) {
        if (profile == null) return false;
        Check check = running.get(profile.id());
        return check != null && check.profile().equals(profile);
    }

    public synchronized CompletableFuture<ProxyCheckResult> start(
            ConfigStore store, ProxyProfile profile) {
        if (busy(profile)) return running.get(profile.id()).result();
        var check = new Check(profile, new CompletableFuture<>());
        running.put(profile.id(), check);
        try {
            workers.execute(() -> run(store, check));
        } catch (RejectedExecutionException ex) {
            finish(check, null, ex);
        }
        return check.result();
    }

    private void run(ConfigStore store, Check check) {
        try {
            var result = probe.apply(check.profile());
            store.update(data -> data.recordCheck(check.profile(), result));
            finish(check, result, null);
        } catch (Exception ex) {
            finish(check, null, ex);
        }
    }

    private void finish(Check check, ProxyCheckResult value, Exception error) {
        synchronized (this) {
            running.remove(check.profile().id(), check);
        }
        if (error == null) check.result().complete(value);
        else check.result().completeExceptionally(error);
    }
}
