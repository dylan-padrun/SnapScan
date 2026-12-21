package de.privat.fotopdf;

import java.io.*;
import java.util.*;

public final class DraftBookTest {
    private static DraftBook reload(Object data) throws Exception {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (ObjectOutputStream out = new ObjectOutputStream(bytes)) {
            out.writeObject(data);
        }
        try (ObjectInputStream in = new ObjectInputStream(new ByteArrayInputStream(bytes.toByteArray()))) {
            return DraftBook.read(in, 123);
        }
    }

    public static void main(String[] args) throws Exception {
        assert reload(new Pages()).entries.isEmpty();
        Pages first = new Pages();
        first.append("contract.jpg");
        first.rotate();
        DraftBook book = reload(first);
        assert book.entries.size()==1 && book.current.modified==123;
        assert !book.current.hasCustomTitle();
        book.current.title="Entwurf";
        assert !book.current.hasCustomTitle();
        book.current.rename("Entwurf");
        assert book.current.hasCustomTitle();
        book.current.title="Vertrag";
        first=book.current.pages;
        first.replace("new.jpg");
        first.undo();
        Pages second = new Pages();
        second.append("receipt.jpg");
        book.touch(second);
        book=reload(book);
        assert book.current==book.entries.get(0);
        assert book.entries.size()==2;
        assert book.retained().equals(new HashSet<>(Arrays.asList("contract.jpg","new.jpg","receipt.jpg")));
        second=book.current.pages;
        first=book.entries.get(1).pages;
        book.touch(first);
        assert book.current.title.equals("Vertrag");
        assert first.angle("contract.jpg")==90;
        first.redo();
        assert first.names.get(0).equals("new.jpg");
        first.undo();
        first.rotate();
        assert !first.canRedo() && !book.retained().contains("new.jpg");
        assert second.names.size()==1 && second.angle("receipt.jpg")==0;
        book.discard(book.current);
        assert book.current==null && book.retained().equals(Collections.singleton("receipt.jpg"));
        book.touch(second);
        second.remove();
        book=reload(book);
        second=book.current.pages;
        assert second.names.isEmpty() && second.canUndo();
        second.undo();
        assert second.names.get(0).equals("receipt.jpg");
        second.redo();
        assert second.names.isEmpty();
        second.undo();
        second.undo();
        assert second.names.isEmpty() && second.canRedo();
        assert book.retained().contains("receipt.jpg");
        second.redo();
        assert second.names.get(0).equals("receipt.jpg");
        book.current=null;
        book=reload(book);
        assert book.current==null && book.entries.size()==1;
        try {
            reload("invalid");
            throw new AssertionError("Invalid data accepted");
        } catch (IOException expected) { }
    }
}
