package de.privat.fotopdf;

import android.app.Activity;
import android.graphics.*;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.view.*;
import android.widget.*;
import java.io.*;

public final class CropScreen extends LocalizedActivity {
    static File result(Activity activity) { return new File(activity.getCacheDir(),"corrected.jpg"); }
    private Bitmap photo;
    private float[] detected;
    private Corners corners;
    private TextView hint;
    private boolean saving;

    private int dp(int n) { return Math.round(n*getResources().getDisplayMetrics().density); }

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        LinearLayout root=new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setFitsSystemWindows(true);
        root.setBackgroundColor(Brand.INK);
        Brand.back(this,root,true);
        TextView title=new TextView(this);
        title.setText(getString(R.string.crop_page));
        title.setTypeface(Typeface.DEFAULT_BOLD);
        title.setTextSize(23);
        title.setTextColor(Color.WHITE);
        title.setPadding(dp(18),dp(17),0,dp(5));
        root.addView(title);
        hint=new TextView(this);
        hint.setTextSize(14);
        hint.setTextColor(Brand.SURFACE);
        hint.setPadding(dp(18),0,dp(14),dp(6));
        hint.setText(getString(R.string.finding_document));
        root.addView(hint);
        corners=new Corners();
        root.addView(corners,new LinearLayout.LayoutParams(-1,0,1));
        LinearLayout bar=new LinearLayout(this);
        bar.setPadding(dp(9),dp(4),dp(9),dp(14));
        root.addView(bar,-1,-2);
        button(bar,getString(R.string.full_image),false,v -> corners.set(DocumentEdges.full()));
        button(bar,getString(R.string.automatic),false,v -> {
            if (detected!=null) corners.set(detected);
            else hint.setText(getString(R.string.no_edge));
        });
        button(bar,getString(R.string.apply),true,v -> apply());
        setContentView(root);

        String name=getIntent().getStringExtra("name");
        File file=name==null ? PhotoProvider.photo(this) : new File(Draft.folder(this),name);
        int angle=getIntent().getIntExtra("angle",0);
        new Thread(() -> {
            try {
                Bitmap source=Scanner.rotated(file,2400,angle);
                float[] auto=detect(source);
                runOnUiThread(() -> {
                    if (isDestroyed()) return;
                    photo=source;
                    detected=auto;
                    hint.setText(auto==null ? getString(R.string.drag_corners) :
                        getString(R.string.adjust_corners));
                    float[] saved=state==null ? null : state.getFloatArray("points");
                    corners.set(saved!=null ? saved : auto!=null ? auto : DocumentEdges.full());
                });
            } catch (IOException | RuntimeException e) {
                runOnUiThread(() -> { Toast.makeText(this,getString(R.string.image_unreadable),Toast.LENGTH_LONG).show(); finish(); });
            }
        }).start();
    }

    private void button(LinearLayout bar,String text,boolean primary,View.OnClickListener click) {
        Button b=new Button(this);
        b.setAllCaps(false);
        b.setText(text);
        b.setTextSize(13);
        b.setPadding(0,0,0,0);
        b.setTextColor(primary ? Brand.INK : Color.WHITE);
        GradientDrawable bg=new GradientDrawable();
        bg.setCornerRadius(dp(13));
        bg.setColor(primary ? Brand.SELECTED : 0xff284871);
        b.setBackground(bg);
        b.setOnClickListener(v -> { if (photo!=null && !saving) click.onClick(v); });
        LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(0,dp(51),primary?1.2f:1);
        p.setMargins(dp(3),0,dp(3),0);
        bar.addView(b,p);
    }

    @Override protected void onSaveInstanceState(Bundle state) {
        super.onSaveInstanceState(state);
        state.putFloatArray("points",corners.q);
    }

    @Override public void onBackPressed() {
        if (saving) return;
        boolean capture=getIntent().getStringExtra("name")==null;
        if (capture || !java.util.Arrays.equals(corners.q,detected==null ? DocumentEdges.full() : detected)) {
            new android.app.AlertDialog.Builder(this)
                .setTitle(capture ? getString(R.string.discard_capture) : getString(R.string.discard_crop))
                .setNegativeButton(getString(R.string.keep_editing),null)
                .setPositiveButton(getString(R.string.discard),(d,i)->finish()).show();
        } else finish();
    }

    static float[] detect(Bitmap source) {
        double ratio=Math.min(1,360.0/Math.max(source.getWidth(),source.getHeight()));
        int w=Math.max(1,(int)(source.getWidth()*ratio)), h=Math.max(1,(int)(source.getHeight()*ratio));
        Bitmap small=Bitmap.createScaledBitmap(source,w,h,true);
        int[] colors=new int[w*h];
        small.getPixels(colors,0,w,0,0,w,h);
        if (small!=source) small.recycle();
        byte[] gray=new byte[w*h];
        for (int i=0;i<colors.length;i++) {
            int c=colors[i];
            gray[i]=(byte)((77*Color.red(c)+150*Color.green(c)+29*Color.blue(c))>>8);
        }
        return DocumentEdges.find(gray,w,h);
    }

    private static int distance(float[] p,int i,int j) {
        return Math.round((float)Math.hypot(p[i]-p[j],p[i+1]-p[j+1]));
    }

    private void apply() {
        float[] src=corners.q.clone();
        if (java.util.Arrays.equals(src,DocumentEdges.full())) {
            setResult(RESULT_FIRST_USER);
            finish();
            return;
        }
        saving=true;
        hint.setText(getString(R.string.correcting));
        new Thread(() -> {
            try {
                for (int i=0;i<8;i+=2) {
                    src[i]*=photo.getWidth();
                    src[i+1]*=photo.getHeight();
                }
                int w=Math.max(distance(src,0,2),distance(src,4,6));
                int h=Math.max(distance(src,2,4),distance(src,6,0));
                float scale=Math.min(1,2400f/Math.max(w,h));
                w=Math.round(w*scale);
                h=Math.round(h*scale);
                Matrix m=new Matrix();
                if (w<8 || h<8 || !m.setPolyToPoly(src,0,new float[]{0,0,w,0,w,h,0,h},0,4))
                    throw new IOException();
                Bitmap corrected=Bitmap.createBitmap(w,h,Bitmap.Config.ARGB_8888);
                Canvas canvas=new Canvas(corrected);
                canvas.drawColor(Color.WHITE);
                canvas.drawBitmap(photo,m,new Paint(Paint.FILTER_BITMAP_FLAG));
                try (FileOutputStream out=new FileOutputStream(result(this))) {
                    if (!corrected.compress(Bitmap.CompressFormat.JPEG,95,out)) throw new IOException();
                } finally { corrected.recycle(); }
                runOnUiThread(() -> { setResult(RESULT_OK); finish(); });
            } catch (IOException | RuntimeException e) {
                runOnUiThread(() -> { saving=false; hint.setText(getString(R.string.crop_failed)); });
            }
        }).start();
    }

    private final class Corners extends View {
        private final RectF bounds=new RectF();
        private final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG|Paint.FILTER_BITMAP_FLAG);
        private final Path outline=new Path();
        private float[] q;
        private int handle=-1;
        private float lastX,lastY;
        Corners() { super(CropScreen.this); }
        void set(float[] points) { q=points.clone(); invalidate(); }
        float x(int i) { return bounds.left+q[i]*bounds.width(); }
        float y(int i) { return bounds.top+q[i+1]*bounds.height(); }

        @Override protected void onDraw(Canvas canvas) {
            if (photo==null || q==null) return;
            float scale=Math.min((getWidth()-dp(42))/(float)photo.getWidth(),
                (getHeight()-dp(42))/(float)photo.getHeight());
            if (scale<=0) return;
            float w=photo.getWidth()*scale,h=photo.getHeight()*scale;
            bounds.set((getWidth()-w)/2,(getHeight()-h)/2,(getWidth()+w)/2,(getHeight()+h)/2);
            paint.setColor(Color.WHITE);
            canvas.drawBitmap(photo,null,bounds,paint);
            outline.reset();
            outline.moveTo(x(0),y(0));
            for (int i=2;i<8;i+=2) outline.lineTo(x(i),y(i));
            outline.close();
            canvas.save();
            canvas.clipRect(bounds);
            canvas.clipOutPath(outline);
            canvas.drawColor(0x99051d1b);
            canvas.restore();
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(dp(3));
            paint.setColor(0xff8cbaf8);
            canvas.drawPath(outline,paint);
            paint.setStyle(Paint.Style.FILL);
            for (int i=0;i<8;i+=2) {
                paint.setColor(Color.WHITE);
                canvas.drawCircle(x(i),y(i),dp(11),paint);
                paint.setColor(0xffb6d6ff);
                canvas.drawCircle(x(i),y(i),dp(8),paint);
            }
            magnifier(canvas);
        }

        private void magnifier(Canvas canvas) {
            if (handle<0 || photo==null) return;
            float size=Math.min(dp(124),Math.min(getWidth(),getHeight())-dp(16));
            if (size<dp(60)) return;
            float left=x(handle)<getWidth()/2f ? getWidth()-size-dp(8) : dp(8);
            float top=y(handle)<getHeight()/2f ? getHeight()-size-dp(8) : dp(8);
            RectF lens=new RectF(left,top,left+size,top+size);
            Path clip=new Path();
            clip.addRoundRect(lens,dp(12),dp(12),Path.Direction.CW);
            canvas.save();
            canvas.clipPath(clip);
            canvas.drawColor(Brand.INK);
            canvas.translate(lens.centerX(),lens.centerY());
            canvas.scale(3.5f,3.5f);
            canvas.translate(-x(handle),-y(handle));
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(Color.WHITE);
            canvas.drawBitmap(photo,null,bounds,paint);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(dp(1)/3.5f);
            paint.setColor(Brand.SELECTED);
            canvas.drawPath(outline,paint);
            canvas.restore();
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(dp(3));
            paint.setColor(Brand.INK);
            canvas.drawRoundRect(lens,dp(12),dp(12),paint);
            for (int pass=0;pass<2;pass++) {
                paint.setStrokeWidth(dp(pass==0?3:1));
                paint.setColor(pass==0?Color.BLACK:Color.WHITE);
                canvas.drawLine(lens.centerX()-dp(12),lens.centerY(),lens.centerX()+dp(12),lens.centerY(),paint);
                canvas.drawLine(lens.centerX(),lens.centerY()-dp(12),lens.centerX(),lens.centerY()+dp(12),paint);
            }
            paint.setStyle(Paint.Style.FILL);
        }

        @Override public boolean onTouchEvent(MotionEvent e) {
            if (q==null || saving) return false;
            if (e.getActionMasked()==MotionEvent.ACTION_DOWN) {
                double nearest=dp(44);
                handle=-1;
                for (int i=0;i<8;i+=2) {
                    double d=Math.hypot(x(i)-e.getX(),y(i)-e.getY());
                    if (d<nearest) { nearest=d; handle=i; }
                }
                lastX=e.getX();
                lastY=e.getY();
                invalidate();
                return handle>=0;
            }
            if (handle>=0 && e.getActionMasked()==MotionEvent.ACTION_MOVE) {
                float[] next=q.clone();
                next[handle]=Math.min(1,Math.max(0,q[handle]+(e.getX()-lastX)/bounds.width()));
                next[handle+1]=Math.min(1,Math.max(0,q[handle+1]+(e.getY()-lastY)/bounds.height()));
                lastX=e.getX(); lastY=e.getY();
                if (DocumentEdges.valid(next)) { q=next; invalidate(); }
            } else { handle=-1; invalidate(); }
            return true;
        }
    }
}
