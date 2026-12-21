package de.privat.fotopdf;

import java.util.Arrays;

public final class FiltersTest {
    private static int color(int level) { return 0xff000000 | level*0x10101; }
    private static int first(Filters f,int color) {
        int[] p={color};
        f.process(p,1,1);
        return p[0];
    }

    public static void main(String[] args) {
        int ink=0xff226699;
        assert first(Filters.ORIGINAL,ink)==ink;
        Filters gray=new Filters(Filters.GRAY,0,0,0,false);
        int g=first(gray,ink);
        assert g==color(g&255);
        int enhanced=first(new Filters(Filters.ENHANCE,0,0,0,false),ink);
        assert (enhanced&255)>(ink&255) && ((enhanced>>16)&255)<((ink>>16)&255);
        assert first(new Filters(0,30,0,0,false),color(120))==color(150);
        assert first(new Filters(0,0,50,0,false),color(100))==color(86);
        int[] soft=new int[25];
        Arrays.fill(soft,color(150));
        soft[12]=color(120);
        new Filters(0,0,0,50,false).process(soft,5,5);
        assert soft[12]==color(90);

        int[] page=new int[128*64];
        for (int i=0;i<page.length;i++) page[i]=color(130+i%128*9/10);
        for (int x=5;x<118;x++) page[30*128+x]=color(25);
        int[] fixed=page.clone();
        new Filters(0,0,0,0,true).process(fixed,128,64);
        assert (fixed[8]&255)>240 && (fixed[30*128+7]&255)<60;
        Filters mono=new Filters(Filters.MONO,0,0,0,false);
        mono.process(page,128,64);
        for (int i=0;i<page.length;i++) {
            assert page[i]==(i>=30*128+5 && i<30*128+118 ? ColorBlack : ColorWhite);
        }

        int[] framed=new int[128*128];
        Arrays.fill(framed,color(140));
        for (int y=22;y<106;y++) Arrays.fill(framed,y*128+22,y*128+106,color(255));
        new Filters(0,0,0,0,true).process(framed,128,128);
        assert framed[0]==color(140) && framed[20*128+50]==color(140);

        Pages pages=new Pages();
        pages.appendAll(Arrays.asList("A","B"));
        pages.apply(gray,false);
        assert pages.filter("A")==Filters.ORIGINAL && pages.filter("B")==gray;
        pages.apply(mono,true);
        assert pages.filter("A")==mono && pages.filter("B")==mono;
        pages.undo();
        assert pages.filter("A")==Filters.ORIGINAL && pages.filter("B")==gray;
        pages.move(0);
        pages.rotate();
        pages.replace("C");
        assert pages.filter("C")==gray;
        pages.remove();
        pages.undo();
        assert pages.filter("C")==gray;
        pages.apply(Filters.ORIGINAL,true);
        assert pages.filter("C")==Filters.ORIGINAL;
    }

    private static final int ColorBlack=0xff000000, ColorWhite=0xffffffff;
}
