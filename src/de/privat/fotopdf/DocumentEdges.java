package de.privat.fotopdf;

import java.util.Arrays;

/** Luminance samples in row-major order. Corners run clockwise from top left. */
final class DocumentEdges {
    static float[] full() { return new float[]{0,0, 1,0, 1,1, 0,1}; }

    static boolean valid(float[] q) {
        for (int i=0; i<8; i+=2) {
            int j=(i+2)%8, k=(i+4)%8;
            float x=q[j]-q[i], y=q[j+1]-q[i+1];
            if (x*(q[k+1]-q[j+1])-y*(q[k]-q[j]) < .006f) return false;
        }
        return true;
    }

    // Otsu threshold, with a contrast floor to reject uniformly lit backgrounds.
    private static int threshold(byte[] gray) {
        int[] hist = new int[256];
        double sum=0, left=0, best=0;
        int cut=-1, n=0;
        for (byte sample : gray) { hist[sample & 255]++; sum += sample & 255; }
        for (int i=0; i<255; i++) {
            n += hist[i];
            left += i*hist[i];
            if (n == 0 || n == gray.length) continue;
            double a=left/n, b=(sum-left)/(gray.length-n);
            double score=(b-a)*(b-a)*n*(gray.length-n);
            if (score > best && b-a >= 26) {
                best=score;
                cut=(int)((a+b)/2);
            }
        }
        return cut;
    }

    static float[] find(byte[] pixels, int w, int h) {
        int cut=threshold(pixels);
        if (cut<0 || w<12 || h<12) return null;
        int[] queue=new int[pixels.length];
        boolean[] seen=new boolean[pixels.length];
        int largest=pixels.length/7;
        float[] best=null;
        int[] offsets={-1,1,-w,w};
        for (int start=0; start<pixels.length; start++) {
            if (seen[start] || (pixels[start]&255)<=cut) continue;
            int size=1, border=0;
            queue[0]=start;
            seen[start]=true;
            int[] extremes={Integer.MIN_VALUE,Integer.MIN_VALUE,Integer.MIN_VALUE,Integer.MIN_VALUE};
            float[] q=new float[8];
            for (int p=0;p<size;p++) {
                int pos=queue[p], x=pos%w, y=pos/w;
                if (x==0 || y==0 || x==w-1 || y==h-1) border++;
                for (int i=0;i<4;i++) {
                    int score=(i==0||i==3 ? -x : x) + (i<2 ? -y : y);
                    if (score>extremes[i]) {
                        extremes[i]=score;
                        q[2*i]=x/(float)(w-1);
                        q[2*i+1]=y/(float)(h-1);
                    }
                    int next=pos+offsets[i];
                    if ((i==0 && x==0) || (i==1 && x==w-1) || next<0 || next>=pixels.length
                            || seen[next] || (pixels[next]&255)<=cut) continue;
                    seen[next]=true;
                    queue[size++]=next;
                }
            }
            if (size<=largest || border>4 || !valid(q)) continue;
            // Check that each proposed paper edge separates paper from background.
            boolean supported=true;
            for (int i=0; i<8; i+=2) {
                int j=(i+2)%8, hits=0;
                float dx=q[j]-q[i], dy=q[j+1]-q[i+1];
                double norm=.025/Math.hypot(dx,dy);
                for (int t=1; t<=12; t++) {
                    float x=q[i]+dx*t/13, y=q[i+1]+dy*t/13;
                    if ((light(pixels,w,h,x-dy*norm,y+dx*norm,cut)
                            || light(pixels,w,h,x-dy*norm*0.5,y+dx*norm*0.5,cut))
                            && !light(pixels,w,h,x+dy*norm,y-dx*norm,cut)) hits++;
                }
                if (hits<7) supported=false;
            }
            if (supported) { largest=size; best=q; }
        }
        return best;
    }

    private static boolean light(byte[] p,int w,int h,double x,double y,int cut) {
        int col=(int)Math.round(x*(w-1)), row=(int)Math.round(y*(h-1));
        return col>=0 && col<w && row>=0 && row<h && (p[row*w+col]&255)>cut;
    }

    static final class Stability {
        private float[] anchor;
        private long since, last;
        boolean ready(float[] q, long now) {
            if (q==null) { anchor=null; return false; }
            boolean stable=anchor!=null && now-last<750;
            if (stable) for (int i=0;i<8;i++) {
                if (Math.abs(anchor[i]-q[i])>.022f) stable=false;
            }
            if (!stable) { anchor=Arrays.copyOf(q,8); since=now; }
            last=now;
            return now-since>=1300;
        }
    }
}
