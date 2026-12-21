package de.privat.fotopdf;

import android.content.*;
import android.graphics.Bitmap;
import android.os.Bundle;
import android.view.View;
import android.widget.*;
import java.io.*;

public final class OcrScreen extends LocalizedActivity {
    private String recognized;

    @Override protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        getWindow().setStatusBarColor(Brand.PAPER);
        getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR);
        LinearLayout panel = new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setFitsSystemWindows(true);
        panel.setPadding(dp(20), dp(16), dp(20), dp(12));
        panel.setBackgroundColor(Brand.PAPER);
        setContentView(panel);
        Brand.back(this,panel,false);
        TextView title = new TextView(this);
        title.setText(getString(R.string.ocr));
        title.setTextColor(Brand.INK);
        title.setTextSize(28);
        title.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        panel.addView(title);
        TextView subtitle = new TextView(this);
        subtitle.setText(getString(R.string.ocr_languages));
        subtitle.setPadding(0, dp(4), 0, dp(18));
        panel.addView(subtitle);
        ScrollView scroll = new ScrollView(this);
        panel.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));
        TextView text = new TextView(this);
        text.setTextSize(17);
        text.setTextColor(Brand.INK);
        text.setPadding(dp(12), dp(12), dp(12), dp(12));
        text.setBackgroundColor(android.graphics.Color.WHITE);
        scroll.addView(text);
        Button copy = new Button(this);
        copy.setText(getString(R.string.copy_text));
        copy.setAllCaps(false);
        Brand.tile(copy, Brand.SELECTED);
        panel.addView(copy, -1, dp(54));
        copy.setOnClickListener(v -> {
            ClipboardManager clipboard = (ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
            clipboard.setPrimaryClip(ClipData.newPlainText("SnapScan", recognized));
            if (android.os.Build.VERSION.SDK_INT < 33) Toast.makeText(this, getString(R.string.copied), Toast.LENGTH_SHORT).show();
        });
        recognized = saved == null ? null : saved.getString("text");
        if (recognized != null) { show(text, copy); return; }
        text.setText(getString(R.string.recognizing));
        copy.setEnabled(false);
        String name = getIntent().getStringExtra("name");
        int angle = getIntent().getIntExtra("angle", 0);
        Filters filters = (Filters) getIntent().getSerializableExtra("filters");
        new Thread(() -> {
            try (Ocr ocr = new Ocr(this)) {
                Bitmap image = FilterScreen.filtered(Scanner.rotated(new File(Draft.folder(this), name),
                    2400, angle), filters, false);
                String result;
                try { result = ocr.text(image); } finally { image.recycle(); }
                runOnUiThread(() -> {
                    if (isDestroyed()) return;
                    recognized = result == null ? "" : result.trim();
                    show(text, copy);
                });
            } catch (IOException | RuntimeException | LinkageError error) {
                runOnUiThread(() -> text.setText(getString(R.string.ocr_failed)));
            }
        }, "SnapScan-OCR").start();
    }

    private void show(TextView text, Button copy) {
        text.setTextIsSelectable(!recognized.isEmpty());
        text.setText(recognized.isEmpty() ? getString(R.string.no_text) : recognized);
        copy.setEnabled(!recognized.isEmpty());
    }

    @Override protected void onSaveInstanceState(Bundle state) {
        super.onSaveInstanceState(state);
        state.putString("text", recognized);
    }

    private int dp(int value) { return Math.round(value * getResources().getDisplayMetrics().density); }
}
