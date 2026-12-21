package de.privat.fotopdf;

import java.io.Serializable;
import java.util.*;

/** Page indices are zero-based. A cut belongs to the page before the boundary. */
final class PagePlan implements Serializable {
    private static final long serialVersionUID=1L;
    final int size;
    final BitSet selected=new BitSet(), cuts=new BitSet();
    final Map<Integer,String> names=new HashMap<>();
    int anchor=-1;
    boolean splitting, onlySelected;

    PagePlan(int size) {
        if (size<1) throw new IllegalArgumentException();
        this.size=size;
    }

    void toggle(int page) {
        if (page<0 || page>=size) throw new IllegalArgumentException();
        if (splitting) {
            if (page<size-1) cuts.flip(page);
        } else if (anchor>=0) {
            selected.set(Math.min(anchor,page),Math.max(anchor,page)+1);
            anchor=-1;
        } else selected.flip(page);
        if (selected.isEmpty()) onlySelected=false;
    }

    // Parse into a temporary set so an invalid final range never changes the selection.
    void addRanges(String text) {
        BitSet add=new BitSet();
        for (String part:text.split(",",-1)) {
            String[] bounds=part.trim().split("\\s*-\\s*",-1);
            int first=Integer.parseInt(bounds[0]);
            int last=bounds.length==1 ? first : Integer.parseInt(bounds[1]);
            if (bounds.length>2 || first<1 || last<first || last>size) throw new IllegalArgumentException();
            add.set(first-1,last);
        }
        selected.or(add);
        anchor=-1;
    }

    void every(int step) {
        if (step<1 || step>=size) throw new IllegalArgumentException();
        cuts.clear();
        for (long end=step;end<size;end+=step) cuts.set((int)end-1);
    }

    void parity(boolean even) {
        selected.clear();
        for (int i=even?1:0;i<size;i+=2) selected.set(i);
    }

    int[] starts() {
        int[] result=new int[cuts.cardinality()+1];
        int index=1;
        for (int i=cuts.nextSetBit(0);i>=0;i=cuts.nextSetBit(i+1)) result[index++]=i+1;
        return result;
    }

    String filename(int first,String base,int part) {
        String custom=names.get(first);
        return custom==null ? base+String.format(Locale.ROOT,"_%03d.pdf",part+1) : custom;
    }

    static String cleanName(String text) {
        String name=text.trim().replaceFirst("(?i)\\.pdf$","").trim();
        if (name.isEmpty() || name.equals(".") || name.equals("..") ||
            name.matches(".*[\\\\/:*?\"<>|\\p{Cntrl}].*")) throw new IllegalArgumentException();
        return name+".pdf";
    }
}
