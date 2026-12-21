package de.privat.fotopdf;

import android.app.*;
import android.os.Bundle;
import android.content.Intent;
import android.database.Cursor;
import android.net.Uri;
import android.provider.OpenableColumns;
import android.view.View;
import android.widget.*;
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader;
import com.tom_roush.pdfbox.io.MemoryUsageSetting;
import com.tom_roush.pdfbox.multipdf.PDFMergerUtility;
import com.tom_roush.pdfbox.multipdf.Splitter;
import com.tom_roush.pdfbox.pdmodel.*;
import java.io.*;
import java.util.*;

public class PdfTools extends Activity {
    private final ArrayList<Uri> files = new ArrayList<>();
    private LinearLayout list;
    private EditText range;
    private boolean split, busy;
    private String selection = "", pending;

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        PDFBoxResourceLoader.init(getApplicationContext());
        if (state != null) {
            files.addAll(state.getParcelableArrayList("files"));
            split = state.getBoolean("split");
            selection = state.getString("selection", "");
            pending = state.getString("pending");
        }
        render();
    }

    @Override public void onSaveInstanceState(Bundle state) {
        super.onSaveInstanceState(state);
        state.putParcelableArrayList("files", files);
        state.putBoolean("split", split);
        state.putString("selection", range == null ? selection : range.getText().toString());
        state.putString("pending", pending);
    }

    private int dp(int value) { return Math.round(getResources().getDisplayMetrics().density * value); }

    private void button(LinearLayout row, String title, int color, Runnable click) {
        Button b = new Button(this);
        b.setText(title);
        b.setAllCaps(false);
        Brand.tile(b, color);
        b.setOnClickListener(v -> click.run());
        b.setPadding(dp(5),0,dp(5),0);
        b.setTextSize(13);
        LinearLayout.LayoutParams slot = row==list ? new LinearLayout.LayoutParams(-1,-2)
            : new LinearLayout.LayoutParams(0,-2,1);
        slot.setMargins(dp(2),dp(4),dp(2),dp(4));
        row.addView(b,slot);
    }

    private void label(String message, int size) {
        TextView t = new TextView(this);
        t.setText(message);
        t.setTextColor(Brand.INK);
        t.setTextSize(size);
        t.setPadding(0, dp(10), 0, dp(8));
        list.addView(t);
    }

    private String name(Uri uri) {
        try (Cursor c = getContentResolver().query(uri, new String[]{OpenableColumns.DISPLAY_NAME}, null, null, null)) {
            if (c != null && c.moveToFirst()) return c.getString(0);
        } catch (RuntimeException ignored) {}
        return "PDF";
    }

    private void render() {
        range = null;
        ScrollView scroll = new ScrollView(this);
        scroll.setBackgroundColor(Brand.PAPER);
        LinearLayout root=new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setFitsSystemWindows(true);
        root.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));
        root.addView(Brand.navigation(this,2,index -> {
            if (index!=2) leave(index);
        }));
        list = new LinearLayout(this);
        list.setPadding(dp(16),dp(20),dp(16),dp(16));
        list.setOrientation(LinearLayout.VERTICAL);
        scroll.addView(list);
        setContentView(root);
        Brand.back(this,list,false);
        label("PDF-Tools", 24);
        LinearLayout tabs = new LinearLayout(this);
        list.addView(tabs);
        button(tabs,"Zusammenführen", split ? -1 : Brand.SURFACE, () -> mode(false));
        button(tabs,"Aufteilen", split ? Brand.SURFACE : -1, () -> mode(true));
        label(split ? "Wähle ein PDF und gib die gewünschten Seiten an." :
            "Füge PDFs in der gewünschten Reihenfolge hinzu.", 16);
        for (int i=0; i<files.size(); i++) {
            final int index = i;
            label((i+1) + ". " + name(files.get(i)), 18);
            if (!split) {
                LinearLayout actions = new LinearLayout(this);
                list.addView(actions);
                if (i>0) button(actions,"Nach oben",-1, () -> move(index,-1));
                if (i+1<files.size()) button(actions,"Nach unten",-1, () -> move(index,1));
                button(actions,"Entfernen",-1, () -> { files.remove(index); render(); });
            }
        }
        button(list, split ? "PDF auswählen" : "PDF hinzufügen", Brand.SELECTED, () ->
            startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
                .setType("application/pdf"),1));
        if (split) {
            label("Seiten oder Bereiche",16);
            range = new EditText(this);
            range.setSingleLine();
            range.setHint("z. B. 1, 3-5");
            range.setText(selection);
            list.addView(range);
        }
        if (files.size() >= (split ? 1 : 2))
            button(list,"Neue PDF speichern",Brand.INK,this::prepare);
    }

    private void mode(boolean next) {
        if (split == next) return;
        confirmLeave(() -> {
            split = next;
            files.clear();
            selection = "";
            render();
        });
    }

    @Override public void onBackPressed() { leave(0); }

    private void leave(int index) {
        confirmLeave(() -> {
            setResult(index==1 ? RESULT_OK : RESULT_CANCELED);
            finish();
        });
    }

    private void confirmLeave(Runnable proceed) {
        if (busy) return;
        if (files.isEmpty() && (range==null || range.length()==0)) {
            proceed.run();
            return;
        }
        new AlertDialog.Builder(this).setTitle("Auswahl verwerfen?")
            .setMessage("Die ausgewählten Originaldateien bleiben erhalten.")
            .setNegativeButton("Abbrechen",null)
            .setPositiveButton("Verwerfen",(d,i)->proceed.run()).show();
    }

    private void move(int i,int delta) {
        Collections.swap(files,i,i+delta);
        render();
    }

    private void error(Exception e) {
        new AlertDialog.Builder(this).setTitle("PDF konnte nicht gespeichert werden")
            .setMessage(e.getLocalizedMessage()).setPositiveButton("OK",null).show();
    }

    private BitSet pages(String text,int count) throws IOException {
        BitSet keep = new BitSet();
        for (String part : text.split(",",-1)) {
            String[] ends = part.trim().split("\\s*-\\s*",-1);
            try {
                int a = Integer.parseInt(ends[0]);
                int b = ends.length == 1 ? a : Integer.parseInt(ends[1]);
                if (ends.length>2 || a<1 || b<a || b>count) throw new NumberFormatException();
                keep.set(a-1,b);
            } catch (NumberFormatException e) {
                throw new IOException("Gültige Seiten für dieses PDF: 1 bis " + count + ". Beispiel: 1, 3-5.");
            }
        }
        return keep;
    }

    private void prepare() {
        selection = range == null ? "" : range.getText().toString();
        runJob(() -> {
            File result = File.createTempFile("pdf-edit-", ".pdf", getCacheDir());
            boolean ready = false;
            try {
                MemoryUsageSetting memory = MemoryUsageSetting.setupTempFileOnly().setTempDir(getCacheDir());
                try (PDDocument output = new PDDocument(memory)) {
                    PDFMergerUtility merger = new PDFMergerUtility();
                    for (Uri uri : files) {
                        try (InputStream in = getContentResolver().openInputStream(uri);
                             PDDocument source = PDDocument.load(in,memory)) {
                            if (source.isEncrypted()) throw new IOException("Bitte ein ungeschütztes PDF auswählen.");
                            if (split) {
                                BitSet keep = pages(selection,source.getNumberOfPages());
                                Splitter extractor = new Splitter() {
                                    int index;
                                    @Override protected boolean splitAtPage(int page) { return false; }
                                    @Override protected void processPage(PDPage page) throws IOException {
                                        if (keep.get(index++)) super.processPage(page);
                                    }
                                };
                                extractor.setMemoryUsageSetting(memory);
                                try (PDDocument selected = extractor.split(source).get(0)) { selected.save(result); }
                            } else merger.appendDocument(output,source);
                        }
                    }
                    if (!split) output.save(result);
                }
                ready = true;
                pending = result.getAbsolutePath();
            } finally { if (!ready) result.delete(); }
        }, () -> startActivityForResult(new Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
            .setType("application/pdf").putExtra(Intent.EXTRA_TITLE,split ? "Seiten.pdf" : "Zusammengeführt.pdf"),2));
    }

    interface Job { void run() throws Exception; }

    private void runJob(Job work, Runnable done) {
        if (busy) return;
        busy = true;
        ProgressDialog dialog = ProgressDialog.show(this,"","PDF wird verarbeitet …",true,false);
        new Thread(() -> {
            Exception failure = null;
            try { work.run(); } catch (Exception e) { failure = e; }
            final Exception problem = failure;
            runOnUiThread(() -> {
                busy = false;
                if (isFinishing() || isDestroyed()) return;
                dialog.dismiss();
                if (problem == null) done.run(); else error(problem);
            });
        }).start();
    }

    @Override protected void onActivityResult(int request,int status,Intent data) {
        super.onActivityResult(request,status,data);
        Uri uri = status == RESULT_OK && data != null ? data.getData() : null;
        if (request == 1 && uri != null) {
            if (split) files.clear();
            files.add(uri);
            if (range != null) selection = range.getText().toString();
            render();
        }
        if (request == 2 && pending != null) {
            File result = new File(pending);
            pending = null;
            if (uri == null) { result.delete(); return; }
            if (files.contains(uri)) {
                result.delete();
                error(new IOException("Bitte einen neuen Dateinamen wählen."));
                return;
            }
            runJob(() -> {
                try (InputStream in = new FileInputStream(result);
                     OutputStream out = getContentResolver().openOutputStream(uri,"wt")) {
                    if (out == null) throw new IOException("Speicherziel nicht verfügbar.");
                    byte[] buffer = new byte[32768];
                    int n;
                    while ((n=in.read(buffer)) != -1) out.write(buffer,0,n);
                } finally { result.delete(); }
            }, () -> Toast.makeText(this,"PDF gespeichert.",Toast.LENGTH_LONG).show());
        }
    }
}
