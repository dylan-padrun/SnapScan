package de.privat.fotopdf;

import android.graphics.*;
import android.hardware.Camera;
import android.os.*;
import android.view.*;
import android.widget.*;
import java.io.*;
import java.util.List;
import java.util.concurrent.*;

@SuppressWarnings("deprecation")
public final class CameraScreen extends LocalizedActivity implements SurfaceHolder.Callback {
    private Camera camera;
    private SurfaceView surface;
    private TextView hint;
    private Button shutter,flash,auto;
    private Outline overlay;
    private boolean resumed,shooting,automatic,torch;
    private int rotation;
    private final ExecutorService analysis=Executors.newSingleThreadExecutor();
    private DocumentEdges.Stability stability=new DocumentEdges.Stability();
    private final Runnable next=this::sample;

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        LinearLayout root=new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setFitsSystemWindows(true);
        root.setBackgroundColor(Brand.INK);
        Brand.back(this,root,true);
        hint=new TextView(this);
        hint.setGravity(Gravity.CENTER);
        hint.setTextSize(16);
        hint.setTextColor(Color.WHITE);
        hint.setText(getString(R.string.camera_starting));
        root.addView(hint,-1,dp(60));
        FrameLayout frame=new FrameLayout(this);
        root.addView(frame,new LinearLayout.LayoutParams(-1,0,1));
        surface=new SurfaceView(this);
        surface.getHolder().addCallback(this);
        frame.addView(surface);
        overlay=new Outline();
        frame.addView(overlay);
        LinearLayout bar=new LinearLayout(this);
        bar.setPadding(dp(6),dp(10),dp(6),dp(16));
        root.addView(bar,-1,-2);
        flash=button(bar,getString(R.string.light_off),v -> toggleFlash());
        shutter=button(bar,getString(R.string.capture),v -> capture());
        shutter.setBackgroundColor(Brand.SELECTED);
        shutter.setTextColor(Brand.INK);
        auto=button(bar,getString(R.string.auto_off),v -> {
            automatic=!automatic;
            auto.setText(automatic?getString(R.string.auto_on):getString(R.string.auto_off));
            stability=new DocumentEdges.Stability();
        });
        setContentView(root);
    }

    private int dp(int n) { return Math.round(n*getResources().getDisplayMetrics().density); }

    private Button button(LinearLayout bar,String text,View.OnClickListener listener) {
        Button b=new Button(this);
        b.setText(text);
        b.setTextSize(14);
        b.setAllCaps(false);
        b.setPadding(0,0,0,0);
        b.setBackgroundColor(0xff284871);
        b.setTextColor(Color.WHITE);
        b.setOnClickListener(listener);
        b.setEnabled(false);
        LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(0,dp(56),1);
        p.setMargins(dp(3),0,dp(3),0);
        bar.addView(b,p);
        return b;
    }

    @Override public void surfaceCreated(SurfaceHolder holder) { open(); }
    @Override public void surfaceChanged(SurfaceHolder holder,int format,int w,int h) { }
    @Override public void surfaceDestroyed(SurfaceHolder holder) { release(); }
    @Override protected void onResume() { super.onResume(); resumed=true; open(); }
    @Override protected void onPause() { resumed=false; release(); super.onPause(); }
    @Override protected void onDestroy() { analysis.shutdownNow(); super.onDestroy(); }

    private void release() {
        surface.removeCallbacks(next);
        if (camera!=null) {
            camera.release();
            camera=null;
        }
        torch=false;
        flash.setText(getString(R.string.light_off));
        flash.setEnabled(false);
        shutter.setEnabled(false);
        auto.setEnabled(false);
    }

    private static Camera.Size size(List<Camera.Size> choices,int target,double aspect) {
        Camera.Size best=choices.get(0);
        double score=Double.MAX_VALUE;
        for (Camera.Size s:choices) {
            double cost=Math.abs(s.width-target)/(double)target + 5*Math.abs(s.width/(double)s.height-aspect);
            if (cost<score) { best=s; score=cost; }
        }
        return best;
    }

    private void open() {
        if (!resumed || camera!=null || !surface.getHolder().getSurface().isValid()) return;
        try {
            Camera.CameraInfo info=new Camera.CameraInfo();
            int id=0;
            for (;id<Camera.getNumberOfCameras();id++) {
                Camera.getCameraInfo(id,info);
                if (info.facing==Camera.CameraInfo.CAMERA_FACING_BACK) break;
            }
            camera=Camera.open(id);
            Camera.Parameters p=camera.getParameters();
            rotation=(info.orientation-90*getWindowManager().getDefaultDisplay().getRotation()+360)%360;
            camera.setDisplayOrientation(rotation);
            p.setRotation(rotation);
            Camera.Size pic=size(p.getSupportedPictureSizes(),3264,4.0/3);
            Camera.Size frame=size(p.getSupportedPreviewSizes(),800,pic.width/(double)pic.height);
            p.setPictureSize(pic.width,pic.height);
            p.setPreviewSize(frame.width,frame.height);
            p.setPreviewFormat(ImageFormat.NV21);
            if (p.getSupportedFocusModes().contains(Camera.Parameters.FOCUS_MODE_CONTINUOUS_PICTURE))
                p.setFocusMode(Camera.Parameters.FOCUS_MODE_CONTINUOUS_PICTURE);
            camera.setParameters(p);
            camera.setPreviewDisplay(surface.getHolder());
            int w=rotation%180==0?frame.width:frame.height, h=rotation%180==0?frame.height:frame.width;
            View parent=(View)surface.getParent();
            float scale=Math.min(parent.getWidth()/(float)w,parent.getHeight()/(float)h);
            int width=Math.round(w*scale), height=Math.round(h*scale);
            surface.setLayoutParams(new FrameLayout.LayoutParams(width,height,Gravity.CENTER));
            overlay.setLayoutParams(new FrameLayout.LayoutParams(width,height,Gravity.CENTER));
            camera.startPreview();
            shooting=false;
            shutter.setEnabled(true);
            auto.setEnabled(true);
            List<String> modes=p.getSupportedFlashModes();
            boolean light=modes!=null && modes.contains(Camera.Parameters.FLASH_MODE_TORCH)
                && modes.contains(Camera.Parameters.FLASH_MODE_OFF);
            flash.setEnabled(light);
            if (!light) flash.setText(getString(R.string.no_light));
            stability=new DocumentEdges.Stability();
            hint.setText(getString(R.string.frame_hint));
            sample();
        } catch (IOException | RuntimeException error) {
            release();
            setResult(RESULT_FIRST_USER);
            finish();
        }
    }

    private void toggleFlash() {
        if (camera==null || shooting) return;
        try {
            Camera.Parameters p=camera.getParameters();
            p.setFlashMode(torch?Camera.Parameters.FLASH_MODE_OFF:Camera.Parameters.FLASH_MODE_TORCH);
            camera.setParameters(p);
            torch=!torch;
            flash.setText(torch?getString(R.string.light_on):getString(R.string.light_off));
            stability=new DocumentEdges.Stability();
        } catch (RuntimeException e) { hint.setText(getString(R.string.light_unavailable)); }
    }

    private void sample() {
        if (camera==null || shooting) return;
        camera.setOneShotPreviewCallback((bytes,owner) -> {
            if (camera!=owner || shooting) return;
            if (bytes==null) { surface.postDelayed(next,180); return; }
            Camera.Size frame=owner.getParameters().getPreviewSize();
            int step=Math.max(1,frame.width/240), w=frame.width/step, h=frame.height/step;
            byte[] gray=new byte[w*h];
            for (int y=0;y<h;y++) for (int x=0;x<w;x++)
                gray[y*w+x]=bytes[y*step*frame.width+x*step];
            analysis.execute(() -> {
                float[] points=DocumentEdges.find(gray,w,h);
                runOnUiThread(() -> {
                    if (owner!=camera || shooting) return;
                    overlay.show(points);
                    if (points==null) hint.setText(getString(R.string.frame_hint));
                    else hint.setText(automatic?getString(R.string.hold_still):getString(R.string.edge_found));
                    if (automatic && stability.ready(points,SystemClock.elapsedRealtime())) capture();
                    else surface.postDelayed(next,160);
                });
            });
        });
    }

    private void capture() {
        if (shooting || camera==null) return;
        shooting=true;
        hint.setText(getString(R.string.capturing));
        try {
            camera.takePicture(null,null,(bytes,owner) -> {
                if (camera!=owner) return;
                try (FileOutputStream out=new FileOutputStream(PhotoProvider.photo(this))) {
                    if (bytes==null) throw new IOException();
                    out.write(bytes);
                    setResult(RESULT_OK);
                } catch (IOException e) { setResult(RESULT_FIRST_USER); }
                finish();
            });
        } catch (RuntimeException e) { setResult(RESULT_FIRST_USER); finish(); }
    }

    private final class Outline extends View {
        private final Paint pen=new Paint(Paint.ANTI_ALIAS_FLAG);
        private float[] points;
        Outline() {
            super(CameraScreen.this);
            pen.setStyle(Paint.Style.STROKE);
            pen.setStrokeWidth(dp(3));
            pen.setColor(Brand.SELECTED);
        }
        void show(float[] q) { points=q; invalidate(); }
        @Override protected void onDraw(Canvas canvas) {
            if (points==null) return;
            Path path=new Path();
            for (int i=0;i<8;i+=2) {
                float x=points[i], y=points[i+1];
                for (int angle=0;angle<rotation;angle+=90) {
                    float old=x;
                    x=1-y;
                    y=old;
                }
                if (i==0) path.moveTo(x*getWidth(),y*getHeight());
                else path.lineTo(x*getWidth(),y*getHeight());
            }
            path.close();
            canvas.drawPath(path,pen);
        }
    }
}
