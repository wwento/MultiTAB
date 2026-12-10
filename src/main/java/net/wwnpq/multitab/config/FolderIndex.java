package net.wwnpq.multitab.config;

import java.util.*;

final class FolderIndex {
    private static final class Node {
        final ServerFolder folder;
        int first, end;

        Node(ServerFolder folder) {
            this.folder = folder;
        }
    }

    private final Map<String, Node> nodes = new HashMap<>();
    private final List<Node> preorder = new ArrayList<>();
    private List<ServerFolder> tabs;

    FolderIndex(List<ServerFolder> folders) {
        Map<String, List<Node>> children = new HashMap<>();
        Set<String> siblingNames = new HashSet<>();
        for (ServerFolder folder : folders) {
            var node = new Node(folder);
            if (nodes.put(folder.id(), node) != null
                    || !siblingNames.add(
                            folder.parent() + "/" + folder.name().toLowerCase(Locale.ROOT))) {
                throw new IllegalArgumentException("duplicate");
            }
            children.computeIfAbsent(folder.parent(), key -> new ArrayList<>()).add(node);
        }

        var stack = new ArrayDeque<>(children.getOrDefault(ServerFolder.ROOT, List.of()));
        while (!stack.isEmpty()) {
            Node node = stack.pop();
            node.first = preorder.size();
            preorder.add(node);
            for (Node child : children.getOrDefault(node.folder.id(), List.of())) stack.push(child);
        }
        if (preorder.size() != folders.size()) throw new IllegalArgumentException("parent");

        // In preorder each subtree occupies [first, end). Walk backwards so children set the end before their parent.
        for (int i = preorder.size() - 1; i >= 0; i--) {
            Node node = preorder.get(i);
            node.end = Math.max(node.end, i + 1);
            Node parent = nodes.get(node.folder.parent());
            if (parent != null) parent.end = Math.max(parent.end, node.end);
        }
    }

    ServerFolder get(String id) {
        Node node = nodes.get(id);
        return node == null ? null : node.folder;
    }

    boolean contains(String ancestor, String id) {
        if (ServerFolder.ROOT.equals(ancestor)) return true;
        Node parent = nodes.get(ancestor), child = nodes.get(id);
        return parent != null
                && child != null
                && child.first >= parent.first
                && child.first < parent.end;
    }

    String path(ServerFolder folder) {
        var parts = new ArrayDeque<String>();
        while (folder != null) {
            parts.addFirst(folder.name());
            folder = get(folder.parent());
        }
        return String.join(" / ", parts);
    }

    synchronized List<ServerFolder> tabs(List<ServerFolder> folders) {
        if (tabs == null) {
            var sorted = new ArrayList<>(folders);
            var paths = new HashMap<String, String>();
            sorted.sort(
                    Comparator.comparing(ServerFolder::pinned)
                            .reversed()
                            .thenComparing(
                                    folder ->
                                            paths.computeIfAbsent(folder.id(), id -> path(folder)),
                                    String.CASE_INSENSITIVE_ORDER));
            tabs = List.copyOf(sorted);
        }
        return tabs;
    }

    void rollUpCounts(Map<String, Integer> counts) {
        for (int i = preorder.size() - 1; i >= 0; i--) {
            ServerFolder folder = preorder.get(i).folder;
            int count = counts.getOrDefault(folder.id(), 0);
            if (count != 0 && !folder.parent().isEmpty())
                counts.merge(folder.parent(), count, Integer::sum);
        }
    }
}
