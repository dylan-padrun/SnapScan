package de.privat.fotopdf;

import java.util.*;

public class PagePlanTest {
    public static void main(String[] args) {
        PagePlan p=new PagePlan(180);
        assert !p.splitting && p.selected.isEmpty();
        p.addRanges("2, 17, 38, 46,92,106,174");
        assert p.selected.cardinality()==7 && p.selected.get(173);
        for (String bad:new String[]{"","0","2, 3-181","12-7","12-","2,","1-2-3"}) {
            try { p.addRanges(bad); throw new AssertionError(bad); }
            catch (IllegalArgumentException ok) { assert p.selected.cardinality()==7; }
        }
        p.selected.clear();
        p.anchor=37;
        p.toggle(11);
        assert p.selected.cardinality()==27 && p.anchor==-1;
        p.parity(true);
        assert p.selected.cardinality()==90 && p.selected.get(1) && !p.selected.get(0);
        p.parity(false);
        assert p.selected.get(0) && !p.selected.get(1);
        p.splitting=true;
        p.toggle(0);
        p.toggle(4);
        p.toggle(179);
        assert Arrays.equals(p.starts(),new int[]{0,1,5});
        p.toggle(0);
        assert Arrays.equals(p.starts(),new int[]{0,5});
        p.every(1);
        assert p.starts().length==180;
        p.every(7);
        assert p.starts().length==26 && p.starts()[25]==175;
        assert p.selected.cardinality()==90;
        assert p.filename(0,"Test",0).equals("Test_001.pdf");
        assert PagePlan.cleanName("Invoice.PDF").equals("Invoice.pdf");
        for (String bad:new String[]{"",".pdf","../other","a/b","a\\b"}) {
            try { PagePlan.cleanName(bad); throw new AssertionError(bad); }
            catch (IllegalArgumentException ok) { }
        }
        PagePlan single=new PagePlan(1);
        single.toggle(0);
        single.onlySelected=true;
        single.toggle(0);
        assert !single.onlySelected && single.selected.isEmpty();
    }
}
