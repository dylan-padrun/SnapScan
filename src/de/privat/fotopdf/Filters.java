package de.privat.fotopdf;

import java.io.Serializable;

/** Immutable adjustments. All channels are 8-bit, with an opaque white paper background. */
final class Filters implements Serializable {
    private static final long serialVersionUID = 1L;
    static final int COLOR=0, ENHANCE=1, GRAY=2, MONO=3;
    static final Filters ORIGINAL=new Filters(COLOR,0,0,0,false);
    final int mode, brightness, contrast, sharpness;
    final boolean shadows;

    Filters(int mode, int brightness, int contrast, int sharpness, boolean shadows) {
        this.mode=mode;
        this.brightness=brightness;
        this.contrast=contrast;
        this.sharpness=sharpness;
        this.shadows=shadows;
    }

    String key() {
        return mode+":"+brightness+":"+contrast+":"+sharpness+":"+shadows;
    }

    private static int clamp(int value) { return Math.min(255, Math.max(0,value)); }
    private static int light(int color) {
        return (77*((color>>16)&255)+150*((color>>8)&255)+29*(color&255))>>8;
    }

    // Estimate the local paper tone from bright samples in each tile. Interpolation
    // avoids hard borders between tiles. Limit the gain in dark illustrations.
    private static int[] paper(int[] pixels,int w,int h,int step) {
        int cols=(w+step-1)/step, rows=(h+step-1)/step;
        int[] grid=new int[cols*rows];
        int[] histogram=new int[256];
        for (int j=0;j<rows;j++) for (int i=0;i<cols;i++) {
            java.util.Arrays.fill(histogram,0);
            int count=0;
            for (int y=j*step;y<Math.min(h,(j+1)*step);y+=2)
                for (int x=i*step;x<Math.min(w,(i+1)*step);x+=2) {
                    histogram[light(pixels[y*w+x])]++;
                    count++;
                }
            int remaining=count*85/100, tone=0;
            while (tone<255 && remaining>=histogram[tone]) remaining-=histogram[tone++];
            grid[j*cols+i]=Math.max(105,tone);
        }
        // A sharp jump is usually a page boundary or printed block. Extend the
        // brighter estimate across it while preserving gradual illumination changes.
        for (int pass=0; pass<Math.max(rows,cols); pass++) {
            int[] next=grid.clone();
            boolean changed=false;
            for (int i=0;i<grid.length;i++) {
                int bright=grid[i];
                if (i%cols>0) bright=Math.max(bright,grid[i-1]);
                if (i%cols<cols-1) bright=Math.max(bright,grid[i+1]);
                if (i>=cols) bright=Math.max(bright,grid[i-cols]);
                if (i+cols<grid.length) bright=Math.max(bright,grid[i+cols]);
                if (bright-grid[i]>45) {
                    next[i]=bright;
                    changed=true;
                }
            }
            grid=next;
            if (!changed) break;
        }
        return grid;
    }

    void process(int[] pixels,int w,int h) {
        if (ORIGINAL.key().equals(key())) return;
        int step=Math.max(8,Math.max(w,h)/16);
        int cols=(w+step-1)/step, rows=(h+step-1)/step;
        int[] grid=shadows || mode==MONO ? paper(pixels,w,h,step) : null;
        byte[] luma=sharpness>0 ? new byte[pixels.length] : null;
        if (luma!=null) for (int i=0;i<pixels.length;i++) luma[i]=(byte)light(pixels[i]);
        int radius=Math.max(1,Math.max(w,h)/1000);
        float gain=(100+contrast)/100f*(mode==ENHANCE ? 1.13f : 1);
        for (int y=0;y<h;y++) {
            float gy=Math.min(rows-1,Math.max(0,(y+.5f)/step-.5f));
            int row=(int)gy*cols, nextRow=Math.min(row+cols,(rows-1)*cols);
            float dy=gy-(int)gy;
            for (int x=0;x<w;x++) {
                int i=y*w+x, c=pixels[i], gray=light(c);
                float white=255;
                if (grid!=null) {
                    float gx=Math.min(cols-1,Math.max(0,(x+.5f)/step-.5f));
                    int a=(int)gx,b=Math.min(cols-1,a+1);
                    float f=gx-a;
                    float upper=grid[row+a]*(1-f)+grid[row+b]*f;
                    float lower=grid[nextRow+a]*(1-f)+grid[nextRow+b]*f;
                    white=upper+(lower-upper)*dy;
                }
                float detail=0;
                if (luma!=null && x>=radius && x<w-radius && y>=radius && y<h-radius) {
                    int sum=(luma[i-radius]&255)+(luma[i+radius]&255)
                           +(luma[i-w*radius]&255)+(luma[i+w*radius]&255);
                    detail=(gray-sum*.25f)*sharpness*.02f;
                }
                float factor=shadows ? 255f/white : 1;
                float pivot=mode==MONO ? (shadows ? 255 : white)*.78f : 128;
                float tone=((gray+detail)*factor-128)*gain+128+brightness;
                if (mode==MONO) {
                    pixels[i]=tone>=pivot ? 0xffffffff : 0xff000000;
                } else if (mode==GRAY) {
                    pixels[i]=0xff000000 | (clamp(Math.round(tone))*0x010101);
                } else {
                    float sat=factor*gain*(mode==ENHANCE ? 1.22f : 1);
                    int r=clamp(Math.round(tone+(((c>>16)&255)-gray)*sat));
                    int g=clamp(Math.round(tone+(((c>>8)&255)-gray)*sat));
                    int b=clamp(Math.round(tone+((c&255)-gray)*sat));
                    pixels[i]=0xff000000|(r<<16)|(g<<8)|b;
                }
            }
        }
    }
}
