package de.privat.fotopdf;

import java.io.*;
import java.util.*;

final class DraftBook implements Serializable {
    private static final long serialVersionUID = 1L;
    static final class Entry implements Serializable {
        private static final long serialVersionUID = 1L;
        final Pages pages;
        String title;
        boolean renamed;

        boolean hasCustomTitle() {
            // Version 1.0 stored a German label even for unnamed drafts.
            return title != null && (renamed || !"Entwurf".equals(title));
        }

        void rename(String value) {
            title=value;
            renamed=true;
        }

        long modified;
        Entry(Pages pages) { this.pages = pages; }
    }

    final ArrayList<Entry> entries = new ArrayList<>();
    Entry current;

    void touch(Pages pages) {
        Entry selected = null;
        for (Entry entry : entries) {
            if (entry.pages == pages) { selected = entry; break; }
        }
        if (selected==null) {
            selected = new Entry(pages);
        } else entries.remove(selected);
        selected.modified = System.currentTimeMillis();
        entries.add(0, selected);
        current = selected;
    }

    void discard(Entry entry) {
        entries.remove(entry);
        if (current == entry) current = null;
    }

    Set<String> retained() {
        Set<String> keep = new HashSet<>();
        for (Entry e : entries) keep.addAll(e.pages.retained());
        return keep;
    }

    static DraftBook read(ObjectInputStream input, long modified) throws IOException, ClassNotFoundException {
        Object data = input.readObject();
        if (data instanceof DraftBook) return (DraftBook)data;
        if (!(data instanceof Pages)) throw new IOException("Unbekanntes Entwurfsformat");
        Pages old = (Pages)data;
        DraftBook book = new DraftBook();
        if (!old.names.isEmpty() || old.canUndo()) {
            book.touch(old);
            book.current.modified = modified;
        }
        return book;
    }
}
