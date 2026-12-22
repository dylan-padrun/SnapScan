package de.privat.fotopdf;

import android.app.Activity;
import android.content.*;
import android.graphics.*;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.print.*;
import android.text.*;
import android.view.*;
import android.widget.*;
import java.io.*;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.concurrent.*;

public final class ExportScreen extends LocalizedActivity {
    private static final int DARK=Brand.INK, SELECTED=Brand.SELECTED, SURFACE=Brand.SURFACE, MUTED=Brand.MUTED;
    private static final int[] LIMITS={1200,1800,2400}, QUALITY={60,82,95};
    private static final int CREATE=1;
    private final ExecutorService worker=Executors.newSingleThreadExecutor();
    private final Button[] levels=new Button[3];
    private final List<File> owned=new ArrayList<>();
    private final Set<File> shared=new HashSet<>();
    private Pages pages;
    private TextView size,description,suffix,detail;
    private EditText name;
    private CheckBox searchable;
    private Button pdf,jpeg,save,share,print;
    private boolean jpg,saving;
    private int level=1;
    private volatile int version;
    private File output;
    // The picker may return before a recreated activity has drawn its first preview.
    // Both preparation and saving run on the same executor, in submission order.
    private File prepared;
    private List<JpegPdf.Page> printPages;
    private String defaultName;

    private int dp(int value) { return Math.round(value*getResources().getDisplayMetrics().density); }
    private void message(String text) { Toast.makeText(this,text,Toast.LENGTH_LONG).show(); }

    private GradientDrawable shape(int color) {
        GradientDrawable bg=new GradientDrawable();
        bg.setCornerRadius(dp(14));
        bg.setColor(color);
        return bg;
    }

    private TextView label(LinearLayout parent,String text,int sp,int color,int top) {
        TextView t=new TextView(this);
        t.setText(text);
        t.setTextSize(sp);
        t.setTextColor(color);
        if (sp>=18 || sp==14) t.setTypeface(Typeface.DEFAULT_BOLD);
        t.setPadding(dp(3),dp(top),dp(3),dp(4));
        parent.addView(t);
        return t;
    }

    private LinearLayout row(LinearLayout parent) {
        LinearLayout bar=new LinearLayout(this);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        parent.addView(bar,-1,-2);
        return bar;
    }

    private void style(Button b,boolean selected) {
        Brand.tile(b,selected ? SELECTED : SURFACE);
        b.setTextColor(DARK);
    }

    private Button action(LinearLayout bar,String text,View.OnClickListener listener) {
        Button b=new Button(this);
        b.setText(text);
        b.setTextSize(14);
        b.setAllCaps(false);
        b.setPadding(0,0,0,0);
        style(b,false);
        b.setOnClickListener(listener);
        LinearLayout.LayoutParams params=new LinearLayout.LayoutParams(0,dp(50),1);
        params.setMargins(dp(3),dp(4),dp(3),dp(4));
        bar.addView(b,params);
        return b;
    }

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        pages=(Pages)getIntent().getSerializableExtra("pages");
        defaultName="Scan_"+LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd_HHmmss",Locale.ROOT));
        if (state!=null) {
            level=state.getInt("level");
            jpg=state.getBoolean("jpg");
            defaultName=state.getString("default");
        }
        getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR);
        getWindow().setStatusBarColor(Brand.PAPER);
        ScrollView root=new ScrollView(this);
        root.setFitsSystemWindows(true);
        root.setBackgroundColor(Brand.PAPER);
        LinearLayout body=new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setFocusableInTouchMode(true);
        body.setPadding(dp(15),dp(10),dp(15),dp(15));
        root.addView(body);
        setContentView(root);
        Brand.back(this,body,false);
        label(body,getString(R.string.export),28,DARK,4);
        label(body,getString(R.string.filename),14,MUTED,12);
        LinearLayout input=row(body);
        input.setBackground(shape(Color.WHITE));
        input.setPadding(dp(10),0,dp(10),0);
        name=new EditText(this);
        name.setSingleLine(true);
        name.setTextSize(16);
        name.setTextColor(DARK);
        name.setBackground(null);
        name.setFilters(new InputFilter[]{new InputFilter.LengthFilter(60)});
        name.setText(state==null ? defaultName : state.getString("name"));
        name.setSelectAllOnFocus(true);
        input.addView(name,new LinearLayout.LayoutParams(0,dp(48),1));
        suffix=label(input,"",15,DARK,3);
        label(body,getString(R.string.file_format),14,MUTED,12);
        LinearLayout formats=row(body);
        pdf=action(formats,"PDF",v -> choose(false,level));
        jpeg=action(formats,"JPG",v -> choose(true,level));
        description=label(body,"",13,MUTED,2);
        label(body,getString(R.string.quality),14,MUTED,12);
        LinearLayout quality=row(body);
        String[] titles={getString(R.string.compact),getString(R.string.standard),getString(R.string.high)};
        for (int i=0;i<3;i++) {
            int selected=i;
            levels[i]=action(quality,titles[i],v -> choose(jpg,selected));
        }
        detail=label(body,"",13,MUTED,2);
        searchable = new CheckBox(this);
        searchable.setText(getString(R.string.searchable_pdf));
        searchable.setChecked(state != null && state.getBoolean("searchable"));
        searchable.setOnCheckedChangeListener((button, checked) -> choose(jpg, level));
        body.addView(searchable);
        LinearLayout card=new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(shape(DARK));
        card.setPadding(dp(13),dp(8),dp(13),dp(10));
        LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(-1,-2);
        p.setMargins(dp(3),dp(14),dp(3),dp(12));
        body.addView(card,p);
        label(card,getString(R.string.file_size),14,Brand.SURFACE,2);
        size=label(card,"",24,Color.WHITE,0);
        save=action(row(body),getString(R.string.save),v -> save());
        Brand.tile(save,Brand.INK);
        LinearLayout actions=row(body);
        share=action(actions,getString(R.string.share),v -> share());
        print=action(actions,getString(R.string.print),v -> print());
        action(row(body),getString(R.string.email),v -> { if (output!=null && !saving) recipients(); });
        worker.execute(this::expire);
        choose(jpg,level);
    }

    @Override protected void onSaveInstanceState(Bundle state) {
        super.onSaveInstanceState(state);
        state.putInt("level",level);
        state.putBoolean("searchable", searchable.isChecked());
        state.putBoolean("jpg",jpg);
        state.putString("default",defaultName);
        state.putString("name",name.getText().toString());
    }

    private String mime() { return jpg?"image/jpeg":"application/pdf"; }
    private String title() {
        String base=name.getText().toString().trim().replaceAll("[\\\\/:*?\"<>|\\p{Cntrl}]","_")
            .replaceFirst("(?i)[.](pdf|jpe?g)$","");
        return (base.isEmpty()?defaultName:base)+(jpg?".jpg":".pdf");
    }

    private void enable(boolean ready) {
        for (Button b:new Button[]{save,share,print}) {
            b.setEnabled(ready);
            b.setAlpha(ready ? 1 : .45f);
        }
    }

    private void choose(boolean asImage,int quality) {
        if (saving) return;
        jpg=asImage;
        level=quality;
        int current=++version;
        int n=pages.names.size();
        style(pdf,!jpg);
        style(jpeg,jpg);
        for (int i=0;i<levels.length;i++) style(levels[i],i==level);
        suffix.setText(jpg?".jpg":".pdf");
        description.setText(jpg ? getString(R.string.only_page,pages.index+1,n) :
            (n==1?getString(R.string.single_page):getString(R.string.all_pages,n))+"  ·  A4");
        detail.setText(getString(R.string.image_details,LIMITS[level],QUALITY[level]));
        searchable.setVisibility(jpg ? View.GONE : View.VISIBLE);
        boolean withText = !asImage && searchable.isChecked();
        size.setText(withText ? getString(R.string.recognizing) : getString(R.string.calculating));
        enable(false);
        File previous=output;
        output=null;
        File dir=new File(PhotoProvider.exports(this),UUID.randomUUID().toString());
        owned.add(dir);
        boolean remove=previous!=null && !shared.contains(previous.getParentFile());
        worker.execute(() -> {
            prepared=null;
            if (remove) clean(previous.getParentFile());
            if (current!=version) return;
            try (Ocr ocr = withText ? new Ocr(this) : null) {
                if (!dir.mkdirs()) throw new IOException();
                List<JpegPdf.Page> files=new ArrayList<>();
                for (int i=0;i<(asImage?1:n);i++) {
                    if (current!=version) { clean(dir); return; }
                    String id=pages.names.get(asImage?pages.index:i);
                    File source=new File(Draft.folder(this),id);
                    Bitmap bitmap=FilterScreen.filtered(Scanner.rotated(source,LIMITS[quality],
                        pages.angle(id)),pages.filter(id),false);
                    File file=new File(dir,asImage?"scan.jpg":i+".jpg");
                    try (OutputStream out=new BufferedOutputStream(new FileOutputStream(file))) {
                        if (!bitmap.compress(Bitmap.CompressFormat.JPEG,QUALITY[quality],out)) throw new IOException();
                        List<JpegPdf.TextLine> text = ocr == null ? Collections.emptyList() : ocr.lines(bitmap);
                        files.add(new JpegPdf.Page(file,bitmap.getWidth(),bitmap.getHeight(),text));
                    } finally { bitmap.recycle(); }
                }
                File result=new File(dir,asImage?"scan.jpg":"scan.pdf");
                if (!asImage) try (OutputStream out=new BufferedOutputStream(new FileOutputStream(result))) {
                    new JpegPdf(out).write(files,0,0,12);
                }
                if (current!=version) { clean(dir); return; }
                long counted = files.stream().filter(page -> !page.lines.isEmpty()).count();
                prepared=result;
                runOnUiThread(() -> {
                    if (current!=version || saving) return;
                    output=result;
                    printPages=files;
                    size.setText(android.text.format.Formatter.formatFileSize(this,result.length()));
                    if (withText) description.append(" · " + getString(R.string.text_pages,counted,n));
                    enable(true);
                });
            } catch (IOException | RuntimeException | LinkageError e) {
                clean(dir);
                runOnUiThread(() -> {
                    if (current==version) size.setText(withText ? getString(R.string.searchable_error) : getString(R.string.export_failed));
                });
            }
        });
    }

    private void save() {
        try {
            startActivityForResult(new Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
                .setType(mime()).putExtra(Intent.EXTRA_TITLE,title()),CREATE);
        } catch (ActivityNotFoundException e) { message(getString(R.string.no_picker)); }
    }

    @Override protected void onActivityResult(int request,int result,Intent data) {
        super.onActivityResult(request,result,data);
        if (request!=CREATE || result!=RESULT_OK || data==null || data.getData()==null) return;
        Uri destination=data.getData();
        saving=true;
        enable(false);
        name.setEnabled(false);
        size.setText(getString(R.string.saving));
        worker.execute(() -> {
            File source=prepared;
            try {
                if (source==null || !source.isFile()) throw new IOException();
                try (InputStream in=new FileInputStream(source);
                     OutputStream out=getContentResolver().openOutputStream(destination,"wt")) {
                    if (out==null) throw new IOException();
                    copy(in,out);
                }
            } catch (IOException | RuntimeException e) {
                runOnUiThread(() -> {
                    if (isDestroyed()) return;
                    saving=false;
                    name.setEnabled(true);
                    message(getString(R.string.saving_failed));
                    choose(jpg,level);
                });
                return;
            }
            new Recent(this).add(destination,jpg?1:pages.names.size(),jpg);
            runOnUiThread(() -> {
                if (isDestroyed()) return;
                message(jpg?getString(R.string.jpg_saved):getString(R.string.pdf_saved));
                setResult(RESULT_OK,new Intent().putExtra("pdf",!jpg));
                finish();
            });
        });
    }

    private static void copy(InputStream in,OutputStream out) throws IOException {
        byte[] block=new byte[65536];
        int n;
        while ((n=in.read(block))!=-1) out.write(block,0,n);
    }

    private void recipients() {
        android.content.SharedPreferences prefs=getSharedPreferences("recipients",MODE_PRIVATE);
        java.util.ArrayList<String> saved=new java.util.ArrayList<>(prefs.getStringSet("emails",new java.util.HashSet<>()));
        java.util.Collections.sort(saved);
        String[] labels=new String[saved.size()+1];
        for(int i=0;i<saved.size();i++) labels[i]=saved.get(i);
        labels[saved.size()]=getString(R.string.add_email);
        new android.app.AlertDialog.Builder(this).setTitle(R.string.email)
            .setItems(labels,(dialog,index)->{
                if(index<saved.size()) { mail(saved.get(index)); return; }
                EditText input=new EditText(this);
                input.setInputType(android.text.InputType.TYPE_CLASS_TEXT|android.text.InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS);
                android.app.AlertDialog add=new android.app.AlertDialog.Builder(this).setTitle(R.string.add_email)
                    .setView(input).setNegativeButton(R.string.cancel,null).setPositiveButton(R.string.save,null).show();
                add.getButton(-1).setOnClickListener(v->{
                    String address=input.getText().toString().trim();
                    if(!android.util.Patterns.EMAIL_ADDRESS.matcher(address).matches()) { input.setError(getString(R.string.invalid_email)); return; }
                    java.util.Set<String> all=new java.util.HashSet<>(saved);
                    all.add(address);
                    prefs.edit().putStringSet("emails",all).apply();
                    add.dismiss();
                    mail(address);
                });
            }).setNeutralButton(R.string.remove,(dialog,index)->{
                if(saved.isEmpty()) return;
                new android.app.AlertDialog.Builder(this).setTitle(R.string.remove)
                    .setItems(saved.toArray(new String[0]),(a,i)->{
                        java.util.Set<String> all=new java.util.HashSet<>(saved);
                        all.remove(saved.get(i));
                        prefs.edit().putStringSet("emails",all).apply();
                    }).setNegativeButton(R.string.cancel,null).show();
            }).setNegativeButton(R.string.cancel,null).show();
    }

    private void mail(String address) {
        if(output==null || saving) return;
        Uri uri=PhotoProvider.shareUri(output,title());
        Intent send=new Intent(Intent.ACTION_SEND).setType(mime())
            .putExtra(Intent.EXTRA_EMAIL,new String[]{address})
            .putExtra(Intent.EXTRA_SUBJECT,title()).putExtra(Intent.EXTRA_STREAM,uri)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        send.setClipData(ClipData.newRawUri(title(),uri));
        try {
            startActivity(Intent.createChooser(send,getString(R.string.email)));
            shared.add(output.getParentFile());
        } catch(RuntimeException ex) { message(getString(R.string.share_failed)); }
    }

    private void share() {
        Uri uri=PhotoProvider.shareUri(output,title());
        Intent send=new Intent(Intent.ACTION_SEND).setType(mime()).putExtra(Intent.EXTRA_STREAM,uri)
            .putExtra(Intent.EXTRA_SUBJECT,title()).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        send.setClipData(ClipData.newRawUri(title(),uri));
        try {
            startActivity(Intent.createChooser(send,getString(R.string.share_via)));
            shared.add(output.getParentFile());
        } catch (RuntimeException e) { message(getString(R.string.share_failed)); }
    }

    private void print() {
        try {
            PrintManager service=(PrintManager)getSystemService(PRINT_SERVICE);
            service.print(title(),new ScanPrint(title(),printPages,getString(R.string.print_data_error)),new PrintAttributes.Builder()
                .setMediaSize(PrintAttributes.MediaSize.ISO_A4).build());
        } catch (RuntimeException e) { message(getString(R.string.print_failed)); }
    }

    private static void clean(File dir) {
        File[] files=dir.listFiles();
        if (files!=null) for (File f:files) f.delete();
        dir.delete();
    }

    private void expire() {
        File[] dirs=PhotoProvider.exports(this).listFiles();
        if (dirs!=null) for (File dir:dirs)
            if (dir.lastModified()<System.currentTimeMillis()-86400000L) clean(dir);
    }

    @Override public void onBackPressed() { if (!saving) super.onBackPressed(); }

    @Override protected void onDestroy() {
        version++;
        worker.execute(() -> {
            for (File dir:owned) if (!shared.contains(dir)) clean(dir);
        });
        worker.shutdown();
        super.onDestroy();
    }
}
