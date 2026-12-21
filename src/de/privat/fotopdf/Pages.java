package de.privat.fotopdf;

import java.io.Serializable;
import java.util.*;

final class Pages implements Serializable {
    private static final long serialVersionUID = 1L;
    private static final class Snapshot implements Serializable {
        final ArrayList<String> names;
        final HashMap<String,Integer> angles;
        final HashMap<String,Filters> filters;
        final int index;

        Snapshot(Pages pages) {
            names = new ArrayList<>(pages.names);
            angles = new HashMap<>(pages.angles);
            filters = new HashMap<>(pages.filters);
            index = pages.index;
        }
    }

    final ArrayList<String> names = new ArrayList<>();
    private final HashMap<String,Integer> angles = new HashMap<>();
    private final HashMap<String,Filters> filters = new HashMap<>();
    private final ArrayDeque<Snapshot> history = new ArrayDeque<>();
    private ArrayDeque<Snapshot> future = new ArrayDeque<>();
    int index;

    private void remember() {
        if (future != null) future.clear();
        if (history.size() >= 12) history.removeFirst();
        history.addLast(new Snapshot(this));
    }

    boolean canUndo() { return !history.isEmpty(); }

    void undo() {
        if (!canUndo()) return;
        if (future == null) future = new ArrayDeque<>();
        future.addLast(new Snapshot(this));
        restore(history.removeLast());
    }

    boolean canRedo() { return future != null && !future.isEmpty(); }

    void redo() {
        if (!canRedo()) return;
        history.addLast(new Snapshot(this));
        restore(future.removeLast());
    }

    private void restore(Snapshot old) {
        names.clear();
        names.addAll(old.names);
        angles.clear();
        angles.putAll(old.angles);
        filters.clear();
        filters.putAll(old.filters);
        index = old.index;
    }

    Set<String> retained() {
        Set<String> files = new HashSet<>(names);
        for (Snapshot old : history) files.addAll(old.names);
        if (future != null) for (Snapshot next : future) files.addAll(next.names);
        return files;
    }

    void append(String name) { appendAll(Collections.singletonList(name)); }

    void appendAll(List<String> added) {
        if (added.isEmpty()) return;
        remember();
        names.addAll(added);
        index = names.size() - 1;
    }

    void replace(String name) {
        remember();
        String old = names.set(index, name);
        angles.remove(old);
        if (filters.containsKey(old)) filters.put(name, filters.remove(old));
    }

    Filters filter(String name) { return filters.getOrDefault(name, Filters.ORIGINAL); }

    void apply(Filters settings, boolean all) {
        List<String> targets = all ? names : Collections.singletonList(names.get(index));
        boolean changed = false;
        for (String name : targets) {
            if (filter(name).key().equals(settings.key())) continue;
            if (!changed) remember();
            changed = true;
            if (settings.key().equals(Filters.ORIGINAL.key())) filters.remove(name);
            else filters.put(name, settings);
        }
    }

    int angle(String name) { return angles.getOrDefault(name, 0); }

    void rotate() {
        remember();
        String name = names.get(index);
        angles.put(name, (angle(name) + 90) % 360);
    }

    void move(int destination) {
        if (destination < 0 || destination >= names.size() || destination == index) return;
        remember();
        names.add(destination, names.remove(index));
        index = destination;
    }

    String remove() {
        remember();
        String old = names.remove(index);
        angles.remove(old);
        index = Math.max(0, Math.min(index, names.size() - 1));
        filters.remove(old);
        return old;
    }
}
