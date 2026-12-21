package de.privat.fotopdf;

import java.util.Arrays;

public class PagesTest {
    public static void main(String[] args) throws Exception {
        Pages pages = new Pages();
        pages.append("A");
        pages.append("B");
        pages.append("C");
        pages.move(0);
        assert pages.names.equals(Arrays.asList("C", "A", "B"));
        assert pages.index == 0;
        pages.move(1);
        assert pages.names.equals(Arrays.asList("A", "C", "B"));
        assert pages.remove().equals("C");
        assert pages.index == 1;
        assert pages.remove().equals("B");
        assert pages.index == 0;
        assert pages.remove().equals("A");
        assert pages.names.isEmpty() && pages.index == 0;
        pages.append("D");
        assert pages.index == 0;
        pages.rotate();
        pages.appendAll(Arrays.asList("E", "F"));
        pages.move(0);
        assert pages.angle("D") == 90;
        assert pages.names.equals(Arrays.asList("F", "D", "E"));
        pages.undo();
        assert pages.index == 2;
        pages.undo();
        assert pages.names.equals(Arrays.asList("D"));
        pages.replace("G");
        assert pages.retained().contains("D");
        assert pages.angle("G") == 0;
        pages.undo();
        assert pages.angle("D") == 90;
        pages.remove();
        assert pages.names.isEmpty();
        java.io.ByteArrayOutputStream buffer = new java.io.ByteArrayOutputStream();
        new java.io.ObjectOutputStream(buffer).writeObject(pages);
        pages = (Pages) new java.io.ObjectInputStream(
            new java.io.ByteArrayInputStream(buffer.toByteArray())).readObject();
        pages.undo();
        assert pages.names.get(0).equals("D") && pages.angle("D") == 90;
        pages.undo();
        assert pages.angle("D") == 0;
        for (int i=0; i<15; i++) pages.rotate();
        for (int i=0; i<12; i++) pages.undo();
        assert !pages.canUndo() && pages.angle("D") == 270;
    }
}
