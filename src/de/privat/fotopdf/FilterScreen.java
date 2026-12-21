package de.privat.fotopdf;

import android.content.Intent;
import android.graphics.*;
import android.os.Bundle;
import android.view.*;
import android.widget.*;
import java.io.*;
import java.util.concurrent.*;

public final class FilterScreen extends LocalizedActivity {
    private static final int DARK=Brand.INK, SELECTED=Brand.SELECTED, SURFACE=Brand.SURFACE;
    private final ExecutorService worker=Executors.newSingleThreadExecutor();
    private final Button[] modes=new Button[4];
    private final SeekBar[] sliders=new SeekBar[3];

    private ImageView preview;
    private TextView status;
    private CheckBox shadow;
    private Bitmap original, result;
    private int mode;
    private volatile int generation;
    private boolean comparing;
    private final Runnable update=this::render;

    private int dp(int n) { return Math.round(n*getResources().getDisplayMetrics().density); }

    private TextView label(String value,int size,boolean bold) {
        TextView view=new TextView(this);
        view.setText(value);
        view.setTextSize(size);
        view.setTextColor(DARK);
        if (bold) view.setTypeface(Typeface.DEFAULT_BOLD);
        return view;
    }

    private LinearLayout row(LinearLayout parent) {
        LinearLayout bar=new LinearLayout(this);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        parent.addView(bar,-1,-2);
        return bar;
    }

    private void style(Button b,boolean active) {
        Brand.tile(b,active ? SELECTED : SURFACE);
        b.setTextColor(DARK);
    }

    private Button button(LinearLayout parent,String text,View.OnClickListener click) {
        Button b=new Button(this);
        b.setText(text);
        b.setAllCaps(false);
        b.setTextSize(13);
        b.setPadding(0,0,0,0);
        b.setOnClickListener(click);
        style(b,false);
        LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(0,dp(48),1);
        p.setMargins(dp(2),dp(3),dp(2),dp(3));
        parent.addView(b,p);
        return b;
    }

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR);
        getWindow().setStatusBarColor(Brand.PAPER);
        LinearLayout root=new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setFitsSystemWindows(true);
        root.setBackgroundColor(Brand.PAPER);
        LinearLayout body=new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(dp(12),dp(6),dp(12),dp(8));
        root.addView(body,-1,-1);
        setContentView(root);

        Brand.back(this,body,false);
        LinearLayout header=row(body);
        header.addView(label(getString(R.string.image_quality),22,true),new LinearLayout.LayoutParams(0,-2,1.65f));
        button(header,getString(R.string.reset),v -> show(Filters.ORIGINAL));
        boolean wide=getResources().getConfiguration().orientation==2;
        LinearLayout work=new LinearLayout(this);
        work.setOrientation(wide ? LinearLayout.HORIZONTAL : LinearLayout.VERTICAL);
        body.addView(work,new LinearLayout.LayoutParams(-1,0,1));
        preview=new ImageView(this);
        preview.setContentDescription(getString(R.string.compare_description));
        preview.setBackgroundColor(Brand.SURFACE);
        preview.setOnTouchListener((v,event) -> {
            if (original==null) return false;
            int action=event.getActionMasked();
            if (action==MotionEvent.ACTION_DOWN) comparing=true;
            if (action==MotionEvent.ACTION_UP || action==MotionEvent.ACTION_CANCEL) comparing=false;
            display();
            return true;
        });
        work.addView(preview,wide ? new LinearLayout.LayoutParams(0,-1,1) : new LinearLayout.LayoutParams(-1,0,1));
        ScrollView scroll=new ScrollView(this);
        work.addView(scroll,wide ? new LinearLayout.LayoutParams(0,-1,1) : new LinearLayout.LayoutParams(-1,
            dp(Math.min(260,getResources().getConfiguration().screenHeightDp/2))));
        LinearLayout panel=new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        scroll.addView(panel);
        status=label(getString(R.string.loading_image),12,false);
        status.setGravity(Gravity.CENTER);
        panel.addView(status,-1,dp(26));
        LinearLayout choices=row(panel);
        String[] titles={getString(R.string.brightness),getString(R.string.contrast),getString(R.string.sharpness)};
        String[] labels={getString(R.string.color),getString(R.string.vivid),getString(R.string.gray),getString(R.string.monochrome)};
        for (int i=0;i<4;i++) {
            final int item=i;
            modes[i]=button(choices,labels[i],v -> select(item));
        }
        for (int i=0;i<3;i++) {
            final int index=i;
            LinearLayout bar=row(panel);
            bar.addView(label(titles[i],14,false),dp(82),-2);
            SeekBar slider=new SeekBar(this);
            slider.setContentDescription(titles[i]);
            sliders[i]=slider;
            slider.setMax(i==2 ? 100 : 160);
            slider.setProgressTintList(android.content.res.ColorStateList.valueOf(DARK));
            slider.setThumbTintList(android.content.res.ColorStateList.valueOf(DARK));
            bar.addView(slider,new LinearLayout.LayoutParams(0,dp(44),1));
            TextView value=label("0",13,true);
            value.setGravity(Gravity.END);
            bar.addView(value,dp(32),-2);
            slider.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
                public void onProgressChanged(SeekBar bar,int progress,boolean user) {
                    value.setText(String.valueOf(progress-(index==2?0:80)));
                    if (user) schedule();
                }
                public void onStartTrackingTouch(SeekBar bar) {}
                public void onStopTrackingTouch(SeekBar bar) {}
            });
        }
        shadow=new CheckBox(this);
        shadow.setText(getString(R.string.shadows));
        shadow.setTextSize(15);
        shadow.setTextColor(DARK);
        shadow.setButtonTintList(android.content.res.ColorStateList.valueOf(DARK));
        shadow.setOnClickListener(v -> schedule());
        panel.addView(shadow,-1,dp(46));
        LinearLayout actions=row(body);
        int count=getIntent().getIntExtra("count",1);
        if (count>1) button(actions,getString(R.string.all_pages,count),v -> apply(true));
        style(button(actions,count>1?getString(R.string.this_page):getString(R.string.apply),v -> apply(false)),true);

        Filters start=(Filters)(state==null ? getIntent().getSerializableExtra("settings") : state.getSerializable("settings"));
        show(start);
        File file=new File(Draft.folder(this),getIntent().getStringExtra("name"));
        int angle=getIntent().getIntExtra("angle",0);
        worker.execute(() -> {
            try {
                Bitmap source=Scanner.rotated(file,960,angle);
                runOnUiThread(() -> {
                    if (isDestroyed()) return;
                    original=source;
                    display();
                    schedule();
                });
            } catch (IOException | RuntimeException e) {
                runOnUiThread(() -> { Toast.makeText(this,getString(R.string.image_unreadable),Toast.LENGTH_LONG).show(); finish(); });
            }
        });
    }

    private void show(Filters f) {
        sliders[0].setProgress(f.brightness+80);
        sliders[1].setProgress(f.contrast+80);
        sliders[2].setProgress(f.sharpness);
        shadow.setChecked(f.shadows);
        select(f.mode);
    }

    private void select(int index) {
        mode=index;
        for (int i=0;i<modes.length;i++) style(modes[i],mode==i);
        schedule();
    }

    private Filters settings() {
        return new Filters(mode,sliders[0].getProgress()-80,sliders[1].getProgress()-80,
            sliders[2].getProgress(),shadow.isChecked());
    }

    @Override public void onBackPressed() {
        Filters initial=(Filters)getIntent().getSerializableExtra("settings");
        if (initial==null || initial.key().equals(settings().key())) { finish(); return; }
        new android.app.AlertDialog.Builder(this).setTitle(getString(R.string.discard_filters))
            .setNegativeButton(getString(R.string.keep_editing),null)
            .setPositiveButton(getString(R.string.discard),(d,i)->finish()).show();
    }

    private void apply(boolean all) {
        if (original==null) return;
        setResult(RESULT_OK,new Intent().putExtra("settings",settings()).putExtra("all",all));
        finish();
    }

    private void schedule() {
        generation++;
        if (original==null) return;
        status.setText(getString(R.string.updating_preview));
        preview.removeCallbacks(update);
        preview.postDelayed(update,90);
    }

    private void render() {
        int version=generation;
        Filters f=settings();
        worker.execute(() -> {
            if (version!=generation) return;
            Bitmap image=filtered(original,f,true);
            runOnUiThread(() -> {
                if (version!=generation) return;
                result=image;
                display();
            });
        });
    }

    private void display() {
        preview.setImageBitmap(comparing || result==null ? original : result);
        status.setText(comparing ? getString(R.string.original) : getString(R.string.compare_hint));
    }

    static Bitmap filtered(Bitmap source,Filters settings,boolean preserve) {
        if (settings.key().equals(Filters.ORIGINAL.key())) return source;
        int w=source.getWidth(),h=source.getHeight();
        int[] pixels=new int[w*h];
        source.getPixels(pixels,0,w,0,0,w,h);
        settings.process(pixels,w,h);
        Bitmap output=!preserve && source.isMutable() ? source : Bitmap.createBitmap(w,h,Bitmap.Config.ARGB_8888);
        output.setPixels(pixels,0,w,0,0,w,h);
        if (!preserve && output!=source) source.recycle();
        return output;
    }

    @Override protected void onSaveInstanceState(Bundle state) {
        super.onSaveInstanceState(state);
        state.putSerializable("settings",settings());
    }

    @Override protected void onDestroy() {
        generation++;
        preview.removeCallbacks(update);
        worker.shutdownNow();
        super.onDestroy();
    }
}
