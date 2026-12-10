package net.wwnpq.multitab.config;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.mojang.logging.LogUtils;

import net.wwnpq.multitab.proxy.ProxyCheckResult;
import net.wwnpq.multitab.proxy.ProxyProfile;

import java.io.IOException;
import java.nio.file.*;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.UnaryOperator;

public final class ConfigStore {
    private static final Gson JSON =
            new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();

    private record StoredData(
            int version,
            List<ServerFolder> folders,
            List<ProxyProfile> profiles,
            Map<String, List<ProxyCheckResult>> history) {
        StoredData(MultiTabConfig snapshot) {
            this(snapshot.version(), snapshot.folders(), snapshot.profiles(), snapshot.history());
        }

        MultiTabConfig snapshot() {
            return new MultiTabConfig(version, folders, profiles, history);
        }
    }

    private final Path file;
    private final IOException readError;
    private volatile MultiTabConfig data;

    public static ConfigStore open(Path directory) {
        Path file = directory.resolve("multitab.json");
        try {
            return new ConfigStore(file);
        } catch (Exception ex) {
            LogUtils.getLogger().error("Could not open MultiTAB configuration at {}", file, ex);
            return unavailable(file, ex);
        }
    }

    public static ConfigStore unavailable(Path file, Exception cause) {
        return new ConfigStore(file, new IOException("Cannot open " + file, cause));
    }

    private ConfigStore(Path file, IOException readError) {
        this.file = file;
        this.readError = readError;
        data = new MultiTabConfig(1, List.of(), List.of());
    }

    public ConfigStore(Path file) throws IOException {
        this(file, null);
        if (!Files.notExists(file)) data = read(file);
    }

    private static MultiTabConfig read(Path file) throws IOException {
        StoredData stored = JSON.fromJson(Files.readString(file), StoredData.class);
        return Objects.requireNonNull(stored, "Empty MultiTAB config").snapshot();
    }

    public MultiTabConfig snapshot() {
        return data;
    }

    public boolean available() {
        return readError == null;
    }

    public synchronized void update(UnaryOperator<MultiTabConfig> operation) throws IOException {
        if (readError != null) throw readError;
        MultiTabConfig next = operation.apply(data);
        if (next == data) return;
        Files.createDirectories(file.getParent());
        Path tmp = Files.createTempFile(file.getParent(), "multitab-", ".tmp");
        try {
            Files.writeString(tmp, JSON.toJson(new StoredData(next)));
            try {
                Files.move(
                        tmp,
                        file,
                        StandardCopyOption.ATOMIC_MOVE,
                        StandardCopyOption.REPLACE_EXISTING);
            } catch (AtomicMoveNotSupportedException e) {
                Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING);
            }
            data = next;
        } finally {
            Files.deleteIfExists(tmp);
        }
    }
}
