package net.wwnpq.multitab.config;

import net.wwnpq.multitab.net.NetworkIssue;
import net.wwnpq.multitab.proxy.ProxyCheckResult;
import net.wwnpq.multitab.proxy.ProxyProfile;

import java.util.*;

public final class MultiTabConfig {
    private static final int HISTORY_LIMIT = 30;

    private final int version;
    private final List<ServerFolder> folders;
    private final List<ProxyProfile> profiles;
    private final Map<String, List<ProxyCheckResult>> history;
    private final transient FolderIndex index;

    public MultiTabConfig(int version, List<ServerFolder> folders, List<ProxyProfile> profiles) {
        this(version, folders, profiles, Map.of());
    }

    public MultiTabConfig(
            int version,
            List<ServerFolder> folders,
            List<ProxyProfile> profiles,
            Map<String, List<ProxyCheckResult>> history) {
        this(version, folders, profiles, history, null);
    }

    private MultiTabConfig(
            int version,
            List<ServerFolder> folders,
            List<ProxyProfile> profiles,
            Map<String, List<ProxyCheckResult>> history,
            FolderIndex existingIndex) {
        if (version != 1) throw new IllegalArgumentException("format");
        this.version = version;
        this.folders = List.copyOf(folders);
        this.index = existingIndex == null ? new FolderIndex(this.folders) : existingIndex;
        this.profiles = List.copyOf(profiles);
        Map<String, List<ProxyCheckResult>> snapshots = new HashMap<>();
        Set<String> ids = new HashSet<>();
        Set<String> names = new HashSet<>();
        for (ProxyProfile profile : this.profiles) {
            if (!ids.add(profile.id()) || !names.add(profile.name().toLowerCase(Locale.ROOT))) {
                throw new IllegalArgumentException("duplicate");
            }
            if (history != null && history.containsKey(profile.id())) {
                var checks = history.get(profile.id());
                int count = Math.min(HISTORY_LIMIT, checks.size());
                snapshots.put(profile.id(), List.copyOf(checks.subList(0, count)));
            }
        }
        this.history = Map.copyOf(snapshots);
    }

    public int version() {
        return version;
    }

    public List<ServerFolder> folders() {
        return folders;
    }

    public List<ProxyProfile> profiles() {
        return profiles;
    }

    public Map<String, List<ProxyCheckResult>> history() {
        return history;
    }

    @Override
    public boolean equals(Object other) {
        return other instanceof MultiTabConfig d
                && folders.equals(d.folders)
                && profiles.equals(d.profiles)
                && history.equals(d.history);
    }

    @Override
    public int hashCode() {
        return Objects.hash(folders, profiles, history);
    }

    public ServerFolder folder(String id) {
        return index.get(id);
    }

    public ProxyProfile profile(String id) {
        if (ServerFolder.ROOT.equals(id)) return null;
        return profiles.stream()
                .filter(p -> p.id().equals(id))
                .findFirst()
                .orElseThrow(() -> new IllegalArgumentException("missing"));
    }

    public boolean contains(String ancestor, String id) {
        return index.contains(ancestor, id);
    }

    public String path(ServerFolder folder) {
        return index.path(folder);
    }

    public List<ServerFolder> tabs() {
        return index.tabs(folders);
    }

    public void includeSubfolderCounts(Map<String, Integer> counts) {
        index.rollUpCounts(counts);
    }

    public MultiTabConfig put(ServerFolder folder) {
        var updated = new ArrayList<>(folders);
        updated.removeIf(previous -> previous.id().equals(folder.id()));
        updated.add(folder);
        return new MultiTabConfig(version, updated, profiles, history);
    }

    public MultiTabConfig put(ProxyProfile profile) {
        var updated = new ArrayList<>(profiles);
        updated.removeIf(previous -> previous.id().equals(profile.id()));
        updated.add(profile);

        var checks = history;
        if (history.containsKey(profile.id())) {
            ProxyProfile previous = profile(profile.id());
            if (!previous.sameEndpoint(profile)) {
                var changed = new ProxyCheckResult(System.currentTimeMillis(), NetworkIssue.UPDATED, -1, "");
                checks = withCheck(profile.id(), changed);
            }
        }
        return new MultiTabConfig(version, folders, updated, checks, index);
    }

    public MultiTabConfig recordCheck(ProxyProfile tested, ProxyCheckResult result) {
        if (!profiles.contains(tested)) return this;
        return new MultiTabConfig(version, folders, profiles, withCheck(tested.id(), result), index);
    }

    private Map<String, List<ProxyCheckResult>> withCheck(String profileId, ProxyCheckResult result) {
        var checks = new ArrayList<>(history.getOrDefault(profileId, List.of()));
        checks.addFirst(result);
        var updated = new HashMap<>(history);
        updated.put(profileId, checks);
        return updated;
    }

    public MultiTabConfig deleteFolder(String id) {
        ServerFolder removed = Objects.requireNonNull(folder(id));
        var remaining = new ArrayList<ServerFolder>();
        Set<String> occupied = new HashSet<>();
        for (ServerFolder folder : folders)
            if (!folder.id().equals(id) && folder.parent().equals(removed.parent()))
                occupied.add(folder.name().toLowerCase(Locale.ROOT));
        for (ServerFolder folder : folders) {
            if (folder.id().equals(id)) continue;
            if (!folder.parent().equals(id)) {
                remaining.add(folder);
                continue;
            }
            String name = folder.name();
            for (int i = 2; !occupied.add(name.toLowerCase(Locale.ROOT)); i++) {
                String suffix = " (" + i + ")";
                name = EntryName.truncate(folder.name(), EntryName.MAX_LENGTH - suffix.length()) + suffix;
            }
            remaining.add(new ServerFolder(folder.id(), name, folder.icon(), removed.parent(), folder.pinned()));
        }
        return new MultiTabConfig(version, remaining, profiles, history);
    }

    public MultiTabConfig deleteProfile(String id) {
        return new MultiTabConfig(
                1,
                folders,
                profiles.stream().filter(p -> !p.id().equals(id)).toList(),
                history,
                index);
    }
}
