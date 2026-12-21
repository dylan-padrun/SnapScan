package de.privat.fotopdf;

import java.util.Arrays;

public class DocumentEdgesTest {
    public static void main(String[] args) {
        int w=200, h=260;
        byte[] pixels=new byte[w*h];
        Arrays.fill(pixels,(byte)70);
        assert DocumentEdges.find(pixels,w,h)==null;
        // A trapezoidal sheet with dark text lines.
        for (int y=20;y<=240;y++) {
            int inset=40-(y-20)/11;
            for (int x=inset;x<w-inset;x++) {
                boolean ink=x>60 && x<135 && y%24<3;
                pixels[y*w+x]=(byte)(ink?25:225);
            }
        }
        float[] found=DocumentEdges.find(pixels,w,h);
        assert found!=null;
        float[] expected={.2f,.077f,.8f,.077f,.9f,.927f,.1f,.927f};
        for (int i=0;i<8;i++) assert Math.abs(found[i]-expected[i])<.01 : Arrays.toString(found);
        assert !DocumentEdges.valid(new float[]{0,0,1,1,1,0,0,1});
        assert DocumentEdges.valid(DocumentEdges.full());
        Arrays.fill(pixels,(byte)240);
        Arrays.fill(pixels,1000,2000,(byte)15);
        assert DocumentEdges.find(pixels,w,h)==null;
        DocumentEdges.Stability s=new DocumentEdges.Stability();
        assert !s.ready(found,0);
        assert !s.ready(found,600);
        assert !s.ready(found,1200);
        assert s.ready(found,1400);
        assert !s.ready(null,1500);
        assert !s.ready(found,1650);
        assert !s.ready(found,2200);
        assert !s.ready(expected,2700);
        expected[0]=.4f;
        assert !s.ready(expected,3100);
        assert !s.ready(expected,4700);
    }
}
