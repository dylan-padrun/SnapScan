package de.privat.fotopdf;

import android.app.*;
import android.content.*;
import android.graphics.*;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.provider.MediaStore;
import android.view.*;
import android.widget.*;
import java.io.*;
import java.util.*;
import java.util.concurrent.*;
import org.json.JSONObject;

public class Scanner extends LocalizedActivity {
    private static final int CAMERA = 1, SAVE = 2, IMPORT = 3, DEVICE = 4, CROP_NEW = 5, CROP_EDIT = 6, FILTER = 7, IMPORT_PDF = 8, TOOLS = 9;
    private static final int GRANTS = Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION;
    private static final int DARK = Brand.INK, SELECTED = Brand.SELECTED, SURFACE = Brand.SURFACE, MUTED = Brand.MUTED;
    private final ExecutorService loader = Executors.newSingleThreadExecutor();
    private final android.util.LruCache<String,Bitmap> thumbs = new android.util.LruCache<>(40);
    private Pages pages = new Pages();
    private boolean grid;
    private boolean replacing, editing, busy;
    private volatile int generation;
    private Recent recent;
    private Draft draft;
    private DraftBook book;
    private boolean settingsVisible, documents, draftsVisible, newDocument, unsaved;
    private String search = "", location = "";
    private boolean trash, favorites;
    private int sort;
    private File folder;
    private LinearLayout root;

    private int dp(int n) { return Math.round(n * getResources().getDisplayMetrics().density); }
    private void toast(String message) { Toast.makeText(this, message, Toast.LENGTH_LONG).show(); }

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        grid=getPreferences(0).getBoolean("grid",true);
        recent = new Recent(this);
        draft = new Draft(this);
        folder = Draft.folder(this);
        folder.mkdirs();
        try {
            book=draft.load();
        } catch (IOException failure) {
            new AlertDialog.Builder(this).setTitle(getString(R.string.drafts_unavailable))
                .setMessage(getString(R.string.drafts_retry))
                .setCancelable(false).setPositiveButton(getString(R.string.close),(d,i)->finish()).show();
            return;
        }
        if (book.current!=null) pages=book.current.pages;
        if (state!=null) {
            replacing=state.getBoolean("replacing");
            editing=state.getBoolean("editing");
            settingsVisible=state.getBoolean("settingsVisible");
            documents=state.getBoolean("documents");
            draftsVisible=state.getBoolean("drafts");
            newDocument=state.getBoolean("new");
            trash=state.getBoolean("trash");
            favorites=state.getBoolean("favorites");
            location=state.getString("folder","");
            search=state.getString("query","");
            sort=state.getInt("sort");
        } else {
            prune();
            PhotoProvider.photo(this).delete();
            CropScreen.result(this).delete();
        }
        getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR);
        getWindow().setStatusBarColor(Brand.PAPER);
        root = column();
        root.setBackgroundColor(Brand.PAPER);
        root.setFitsSystemWindows(true);
        setContentView(root);
        render();
    }

    @Override protected void onSaveInstanceState(Bundle state) {
        state.putBoolean("settingsVisible",settingsVisible);
        state.putBoolean("documents",documents);
        state.putBoolean("drafts",draftsVisible);
        state.putBoolean("new",newDocument);
        state.putBoolean("trash",trash);
        state.putBoolean("favorites",favorites);
        state.putString("folder",location);
        state.putString("query",search);
        state.putInt("sort",sort);
        state.putBoolean("replacing", replacing);
        state.putBoolean("editing", editing);
        super.onSaveInstanceState(state);
    }

    @Override public void onConfigurationChanged(android.content.res.Configuration config) {
        super.onConfigurationChanged(config);
        if (!busy && root!=null) render();
    }

    @Override public void onBackPressed() {
        if (busy) return;
        if (unsaved && !persist()) return;
        if (settingsVisible) settingsVisible=false;
        else if (editing) editing=false;
        else if (draftsVisible) draftsVisible=false;
        else if (!search.isEmpty()) search="";
        else if (!location.isEmpty()) location=location.substring(0,Math.max(0,location.lastIndexOf('/')));
        else if (trash || favorites) trash=favorites=false;
        else if (documents) documents=false;
        else { super.onBackPressed(); return; }
        render();
    }

    private void prune() {
        File[] files = folder.listFiles();
        Set<String> keep = book.retained();
        if (files != null) for (File file : files) if (!keep.contains(file.getName())) file.delete();
    }

    @Override protected void onDestroy() {
        generation++;
        loader.shutdownNow();
        super.onDestroy();
    }

    private LinearLayout column() {
        LinearLayout view = new LinearLayout(this);
        view.setOrientation(LinearLayout.VERTICAL);
        return view;
    }

    private LinearLayout row(LinearLayout parent) {
        LinearLayout bar = new LinearLayout(this);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        parent.addView(bar, -1, -2);
        return bar;
    }

    private TextView label(LinearLayout parent, String value, int size, int color, boolean bold) {
        TextView text = new TextView(this);
        text.setText(value);
        text.setTextSize(size);
        text.setTextColor(color);
        if (bold) text.setTypeface(Typeface.DEFAULT_BOLD);
        text.setPadding(0, dp(5), 0, dp(5));
        parent.addView(text);
        return text;
    }

    private GradientDrawable shape(int color, int radius) {
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(color);
        bg.setCornerRadius(dp(radius));
        return bg;
    }

    private Button action(LinearLayout bar, String title, int color, View.OnClickListener click) {
        Button button = new Button(this);
        button.setText(title);
        button.setAllCaps(false);
        button.setPadding(dp(2),0,dp(2),0);
        button.setTextSize(14);
        button.setTextColor(color == DARK ? Color.WHITE : DARK);
        if (color==0) button.setBackgroundColor(0);
        else Brand.tile(button,color);
        button.setTypeface(Typeface.DEFAULT_BOLD);
        button.setOnClickListener(click);
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, dp(48), 1);
        p.setMargins(dp(3), dp(3), dp(3), dp(3));
        bar.addView(button, p);
        return button;
    }

    private void render() {
        generation++;
        root.removeAllViews();
        LinearLayout content = column();
        content.setPadding(dp(13), dp(6), dp(13), dp(10));
        root.addView(content, -1, -1);
        if (unsaved) {
            Button retry = action(row(content),getString(R.string.save_retry),0,v -> {
                if (persist()) render();
            });
            retry.setTextColor(Brand.DELETE);
        }
        if (settingsVisible) settings(content);
        else if (editing && !pages.names.isEmpty()) editor(content);
        else home(content);
    }

    private void settings(LinearLayout parent) {
        Brand.back(this,parent,false);
        ScrollView scroll=new ScrollView(this);
        parent.addView(scroll,-1,-1);
        LinearLayout body=column();
        body.setPadding(dp(8),dp(6),dp(8),dp(12));
        scroll.addView(body);
        label(body,getString(R.string.settings),24,DARK,true);
        label(body,getString(R.string.general),15,MUTED,true).setPadding(0,dp(28),0,dp(10));

        String[] codes={"","de","en"};
        String[] names={getString(R.string.system_default),Locale.GERMAN.getDisplayLanguage(Locale.GERMAN),
            Locale.ENGLISH.getDisplayLanguage(Locale.ENGLISH)};
        int selected=Math.max(0,Arrays.asList(codes).indexOf(languageChoice()));
        LinearLayout language=row(body);
        language.setBackground(shape(Brand.SURFACE,12));
        language.setPadding(dp(14),dp(14),dp(14),dp(14));
        language.setContentDescription(getString(R.string.language)+", "+names[selected]);
        label(language,getString(R.string.language),16,DARK,true)
            .setLayoutParams(new LinearLayout.LayoutParams(0,-2,1));
        label(language,names[selected]+"   ›",15,DARK,false);
        language.setFocusable(true);
        language.setOnClickListener(v -> new AlertDialog.Builder(this)
            .setTitle(getString(R.string.language))
            .setSingleChoiceItems(names,selected,(dialog,index) -> {
                dialog.dismiss();
                changeLanguage(codes[index]);
            }).setNegativeButton(getString(R.string.cancel),null).show());

        action(row(body),getString(R.string.licenses),Brand.SURFACE,v->legal(false));
        action(row(body),getString(R.string.privacy),Brand.SURFACE,v->legal(true));
        label(body,getString(R.string.about),15,MUTED,true).setPadding(0,dp(28),0,dp(10));
        try {
            String version=getPackageManager().getPackageInfo(getPackageName(),0).versionName;
            label(body,getString(R.string.version,version)+" · Midnight",16,DARK,false);
        } catch (android.content.pm.PackageManager.NameNotFoundException ignored) {
            label(body,"SnapScan",16,DARK,false);
        }
    }

    private void legal(boolean privacy) {
        Intent intent=new Intent(this,NoticesScreen.class);
        if(privacy) intent.putExtra("file","PRIVACY.md");
        startActivity(intent);
    }

    private void sources(LinearLayout parent) {
        LinearLayout bar = row(parent);
        action(bar, getString(R.string.add_camera), SELECTED, v -> takePhoto(false));
        action(bar, getString(R.string.import_files), SURFACE, v -> importMenu());
    }

    private void navigate(int tab) {
        if (tab==2) {
            startActivityForResult(new Intent(this,PdfTools.class),TOOLS);
            return;
        }
        documents = tab==1;
        draftsVisible=false;
        favorites=trash=false;
        search=location="";
        render();
    }

    private void source(Runnable launch) {
        newDocument = false;
        if (editing || book.current==null || pages.names.isEmpty()) {
            newDocument = !editing;
            launch.run();
            return;
        }
        new AlertDialog.Builder(this).setTitle(getString(R.string.open_draft, count(pages.names.size())))
            .setItems(new String[]{getString(R.string.new_document),getString(R.string.append_draft)}, (d,i) -> {
                newDocument = i==0;
                launch.run();
            }).setNegativeButton(getString(R.string.cancel),null).show();
    }

    // Wait until the camera or picker actually delivered usable pages.
    private void append(List<String> files) {
        if (files.isEmpty()) { render(); return; }
        if (newDocument) pages=new Pages();
        newDocument=false;
        pages.appendAll(files);
        changed();
    }

    private void importMenu() {
        new AlertDialog.Builder(this).setTitle(getString(R.string.import_files))
            .setItems(new String[]{getString(R.string.gallery),getString(R.string.import_pdf)}, (d,i) -> {
                if (i==0) source(this::importPhotos);
                else source(this::pickPdf);
            }).setNegativeButton(getString(R.string.cancel),null).show();
    }

    private void draftCard(LinearLayout list, DraftBook.Entry entry) {
        Pages saved=entry.pages;
        LinearLayout card=column();
        card.setPadding(dp(12),dp(8),dp(8),dp(6));
        card.setBackground(shape(Brand.SURFACE,12));
        LinearLayout.LayoutParams slot=new LinearLayout.LayoutParams(-1,-2);
        slot.setMargins(0,dp(8),0,dp(8));
        list.addView(card,slot);
        LinearLayout line=row(card);
        if (!saved.names.isEmpty()) {
            ImageView image=new ImageView(this);
            line.addView(image,dp(48),dp(68));
            load(image,saved.names.get(0),true,saved);
        }
        LinearLayout details=column();
        details.setPadding(dp(10),0,0,0);
        line.addView(details,new LinearLayout.LayoutParams(0,-2,1));
        String title=draftTitle(entry);
        label(details,title,16,DARK,true);
        String stamp=java.text.DateFormat.getDateTimeInstance(java.text.DateFormat.SHORT,java.text.DateFormat.SHORT,uiLocale()).format(new Date(entry.modified));
        label(details,count(saved.names.size())+" · "+stamp,12,MUTED,false);
        Button menu=action(line,"⋮",0,v -> draftMenu(entry));
        menu.setContentDescription(getString(R.string.options,title));
        menu.setTextSize(22);
        menu.setLayoutParams(new LinearLayout.LayoutParams(dp(48),dp(48)));
        String resume=!saved.names.isEmpty() ? getString(R.string.resume_draft) : saved.canUndo() ? getString(R.string.undo_delete) : getString(R.string.redo);
        View.OnClickListener open=v -> {
            pages=saved;
            newDocument=false;
            if (pages.names.isEmpty()) {
                if (pages.canUndo()) pages.undo(); else pages.redo();
            }
            changed();
        };
        line.setOnClickListener(open);
        action(row(card),resume,0,open);
    }

    private String draftTitle(DraftBook.Entry entry) {
        if (entry.hasCustomTitle()) return entry.title;
        return getString(entry==book.current ? R.string.current_draft : R.string.draft);
    }

    private void draftMenu(DraftBook.Entry entry) {
        new AlertDialog.Builder(this).setTitle(draftTitle(entry))
            .setItems(new String[]{getString(R.string.rename),getString(R.string.discard_draft)},(dialog,index) -> {
                if (index==0) {
                    askText(getString(R.string.rename_draft),draftTitle(entry),value -> {
                        if (value.isEmpty()) return;
                        entry.rename(value);
                        persist();
                        render();
                    });
                } else {
                    AlertDialog confirm=new AlertDialog.Builder(this).setTitle(getString(R.string.discard_draft_title))
                        .setMessage(getString(R.string.discard_draft_info))
                        .setPositiveButton(getString(R.string.discard),(d,i) -> {
                            book.discard(entry);
                            if (pages==entry.pages) pages=new Pages();
                            persist();
                            render();
                        }).setNegativeButton(getString(R.string.cancel),null).show();
                    confirm.getButton(AlertDialog.BUTTON_POSITIVE).setTextColor(Brand.DELETE);
                }
            }).setNegativeButton(getString(R.string.cancel),null).show();
    }

    private void showDrafts() {
        documents=true;
        draftsVisible=true;
        render();
    }

    private void home(LinearLayout parent) {
        ScrollView scroll = new ScrollView(this);
        parent.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));
        parent.addView(Brand.navigation(this,documents?1:0,this::navigate));
        LinearLayout list = column();
        list.setPadding(dp(6),dp(8),dp(6),dp(12));
        scroll.addView(list);
        boolean grid=documents && this.grid;
        LinearLayout header=row(list);
        if (documents) {
            Button back=action(header,"‹",0,v->onBackPressed());
            back.setTextSize(28);
            back.setContentDescription(getString(R.string.back_description));
            back.setLayoutParams(new LinearLayout.LayoutParams(dp(48),dp(48)));
        } else {
            ImageView plane=new ImageView(this);
            plane.setImageResource(R.drawable.scanner);
            header.addView(plane,dp(38),dp(38));
        }
        String headingTitle=draftsVisible?getString(R.string.drafts):documents?getString(R.string.documents):"SnapScan";
        TextView word=label(header,headingTitle,23,DARK,true);
        word.setLayoutParams(new LinearLayout.LayoutParams(0,-2,1));
        if (draftsVisible) {
            for (DraftBook.Entry entry : book.entries) draftCard(list,entry);
            if (book.entries.isEmpty()) label(list,getString(R.string.no_drafts),15,MUTED,false);
            return;
        }
        if (documents) {
            Button toggle=action(header,grid?"☰":"▦",0,v -> {
                this.grid=!this.grid;
                getPreferences(0).edit().putBoolean("grid",this.grid).apply();
                render();
            });
            toggle.setTextSize(21);
            toggle.setContentDescription(grid?getString(R.string.list_view):getString(R.string.grid_view));
            toggle.setLayoutParams(new LinearLayout.LayoutParams(dp(48),dp(48)));
            action(row(list),getString(R.string.draft_count,book.entries.size()),Brand.SURFACE,v->showDrafts());
            libraryControls(list);
        } else {
            ImageButton find=new ImageButton(this);
            find.setImageResource(R.drawable.search);
            find.setBackgroundColor(0);
            find.setContentDescription(getString(R.string.search_documents));
            find.setOnClickListener(v -> askText(getString(R.string.search_documents),"",value -> {
                documents=true;
                search=value;
                render();
            }));
            header.addView(find,dp(48),dp(48));
            ImageButton gear=new ImageButton(this);
            gear.setImageResource(R.drawable.settings);
            gear.setBackgroundColor(0);
            gear.setContentDescription(getString(R.string.settings));
            gear.setOnClickListener(v -> {
                if (unsaved && !persist()) return;
                settingsVisible=true;
                render();
            });
            header.addView(gear,dp(48),dp(48));
            LinearLayout actions=row(list);
            actions.setPadding(0,dp(16),0,dp(10));
            Button scan=action(actions,getString(R.string.scan),DARK,v -> source(() -> takePhoto(false)));
            Button add=action(actions,getString(R.string.import_files),Color.WHITE,v -> importMenu());
            scan.setCompoundDrawablesWithIntrinsicBounds(R.drawable.camera,0,0,0);
            add.setCompoundDrawablesWithIntrinsicBounds(R.drawable.import_file,0,0,0);
            for (Button b : new Button[]{scan,add}) {
                b.setPadding(dp(12),0,dp(8),0);
                b.setCompoundDrawablePadding(dp(4));
                b.getLayoutParams().height=dp(56);
                b.setSingleLine();
                b.setAutoSizeTextTypeUniformWithConfiguration(11,16,1,android.util.TypedValue.COMPLEX_UNIT_SP);
            }
            if (book.current!=null) draftCard(list,book.current);
            if (book.entries.size()>(book.current==null?0:1))
                action(row(list),getString(R.string.all_drafts,book.entries.size()),0,v->showDrafts());
        }
        List<JSONObject> all=recent.entries();
        List<JSONObject> docs=library(all);
        if (!documents && docs.size()>3) docs=docs.subList(0,3);
        if (docs.isEmpty()) {
            if (documents) label(list,trash?getString(R.string.trash_empty):getString(R.string.no_results),15,MUTED,false);
            else if (book.entries.isEmpty()) {
                label(list,getString(R.string.first_scan),19,DARK,true);
                label(list,getString(R.string.first_scan_hint),15,MUTED,false);
            }
        } else {
            LinearLayout heading=row(list);
            heading.setPadding(0,dp(12),0,dp(6));
            TextView headingText=label(heading,documents?(trash?getString(R.string.trash):getString(R.string.my_scans)):getString(R.string.recent_scans),17,DARK,true);
            headingText.setLayoutParams(new LinearLayout.LayoutParams(0,-2,1));
            if (!documents) {
                Button more=action(heading,getString(R.string.show_all),0,v->navigate(1));
                more.setTextSize(12);
                more.setLayoutParams(new LinearLayout.LayoutParams(dp(110),dp(48)));
            }
        }
        LinearLayout line=null;
        int columns=grid?2:1;
        for (int i=0;i<docs.size();i++) {
            JSONObject doc=docs.get(i);
            if (i%columns==0) line=row(list);
            LinearLayout card=column();
            LinearLayout document=card;
            if (grid) Brand.tile(card,Color.WHITE);
            else {
                View divider=new View(this);
                divider.setBackgroundColor(Brand.LINE);
                list.addView(divider,-1,dp(1));
            }
            card.setPadding(dp(5),dp(5),dp(8),dp(9));
            LinearLayout.LayoutParams slot=new LinearLayout.LayoutParams(0,-2,1);
            slot.setMargins(dp(4),dp(6),dp(4),dp(6));
            line.addView(card,slot);
            if (grid) thumbnail(card,doc);
            else {
                LinearLayout horizontal=row(card);
                thumbnail(horizontal,doc);
                horizontal.getChildAt(0).setLayoutParams(new LinearLayout.LayoutParams(dp(49),dp(62)));
                card=column();
                card.setPadding(dp(8),0,0,0);
                horizontal.addView(card,new LinearLayout.LayoutParams(0,-2,1));
            }
            LinearLayout titleBar = row(card);
            TextView title=label(titleBar,(doc.optBoolean("favorite") ? "★ " : "") + doc.optString("name").replaceFirst("(?i)[.](pdf|jpg)$",""),15,DARK,true);
            title.setLayoutParams(new LinearLayout.LayoutParams(0, -2, 1));
            Button menu = new Button(this);
            menu.setText("⋮");
            menu.setTextColor(DARK);
            menu.setPadding(0, 0, 0, 0);
            menu.setContentDescription(getString(R.string.options,doc.optString("name")));
            menu.setBackgroundColor(Color.TRANSPARENT);
            menu.setOnClickListener(v -> documentMenu(doc));
            titleBar.addView(menu, dp(44), dp(48));
            title.setSingleLine();
            title.setEllipsize(android.text.TextUtils.TruncateAt.END);
            title.setPadding(dp(6),dp(7),dp(6),dp(3));
            String date = java.text.DateFormat.getDateInstance(java.text.DateFormat.SHORT,uiLocale())
                    .format(new Date(doc.optLong("time")));
            TextView meta=label(card,date+" · "+(doc.optBoolean("jpg")?"JPG":"PDF · "+count(doc.optInt("count"))),12,MUTED,false);
            if (doc.optLong("size", -1) >= 0) meta.append(" · " +
                android.text.format.Formatter.formatFileSize(this, doc.optLong("size")));
            if (!doc.optString("folder").isEmpty()) label(card, doc.optString("folder"), 11, MUTED, false);
            meta.setPadding(dp(6),0,0,dp(2));
            document.setOnClickListener(v -> {
                if (trash) { documentMenu(doc); return; }
                try {
                    startActivity(new Intent(Intent.ACTION_VIEW).setDataAndType(Uri.parse(doc.optString("uri")),
                        doc.optBoolean("jpg") ? "image/jpeg" : "application/pdf").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION));
                } catch (RuntimeException e) { toast(getString(R.string.file_unavailable)); }
            });
            if (grid && i==docs.size()-1 && i%2==0) line.addView(new Space(this),slot);
        }
        label(list,getString(R.string.local_storage),12,MUTED,false).setGravity(Gravity.CENTER);
    }

    private List<JSONObject> library(List<JSONObject> all) {
        List<JSONObject> result = new ArrayList<>();
        if (!documents) {
            for (JSONObject doc : all) if (!doc.optBoolean("trash")) result.add(doc);
            result.sort(Comparator.comparingLong((JSONObject doc) -> doc.optLong("time")).reversed());
            return result;
        }
        String query = search.toLowerCase(Locale.ROOT);
        for (JSONObject doc : all) {
            if (trash != doc.optBoolean("trash")) continue;
            if (!trash && favorites && !doc.optBoolean("favorite")) continue;
            String path = doc.optString("folder");
            if (!trash && !location.isEmpty() && !path.equals(location)
                && !path.startsWith(location + "/")) continue;
            if (!doc.optString("name").toLowerCase(Locale.ROOT).contains(query)) continue;
            result.add(doc);
        }
        if (sort == 1) result.sort(Comparator.comparing(doc -> doc.optString("name"), String.CASE_INSENSITIVE_ORDER));
        else if (sort == 2) result.sort(Comparator.comparingLong((JSONObject doc) -> doc.optLong("size", -1)).reversed());
        else result.sort(Comparator.comparingLong((JSONObject doc) -> doc.optLong("time")).reversed());
        return result;
    }

    private void askText(String title, String current, java.util.function.Consumer<String> accept) {
        EditText input = new EditText(this);
        input.setSingleLine(true);
        input.setText(current);
        input.setSelectAllOnFocus(true);
        AlertDialog dialog = new AlertDialog.Builder(this).setTitle(title).setView(input)
            .setNegativeButton(getString(R.string.cancel), null).setPositiveButton(getString(R.string.ok), (d, i) -> accept.accept(input.getText().toString().trim()))
            .create();
        input.requestFocus();
        dialog.getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE);
        dialog.show();
    }

    private void folders(JSONObject doc) {
        String previous = doc == null ? location : doc.optString("folder");
        List<String> paths = new ArrayList<>(recent.folders());
        paths.add(0, "");
        String[] labels = new String[paths.size() + 1];
        for (int i = 0; i < paths.size(); i++) labels[i] = i == 0 ? getString(R.string.all_scans) : paths.get(i);
        labels[paths.size()] = getString(R.string.new_folder);
        new AlertDialog.Builder(this).setTitle(doc == null ? getString(R.string.show_folder) : getString(R.string.move_to_folder))
            .setItems(labels, (dialog, index) -> {
                if (index < paths.size()) {
                    selectFolder(doc, paths.get(index));
                    return;
                }
                String prefix = previous.isEmpty() ? "" : previous + "/";
                askText(getString(R.string.folder_path), prefix, path -> {
                    if (path.isEmpty() || path.startsWith("/") || path.endsWith("/") || path.contains("//")) {
                        toast(getString(R.string.folder_hint));
                        return;
                    }
                    String parent = "";
                    for (String part : path.split("/")) {
                        parent = parent.isEmpty() ? part : parent + "/" + part;
                        recent.addFolder(parent);
                    }
                    selectFolder(doc, path);
                });
            }).setNegativeButton(getString(R.string.cancel), null).show();
    }

    private void selectFolder(JSONObject doc, String path) {
        if (doc == null) location = path;
        else recent.update(doc, "folder", path);
        render();
    }

    private void documentMenu(JSONObject doc) {
        if (trash) {
            new AlertDialog.Builder(this).setTitle(doc.optString("name"))
                .setItems(new String[]{getString(R.string.restore), getString(R.string.remove_from_list)}, (d, i) -> {
                    if (i == 0) { recent.update(doc, "trash", false); render(); }
                    else new AlertDialog.Builder(this).setTitle(getString(R.string.remove_title))
                        .setMessage(getString(R.string.remove_info))
                        .setNegativeButton(getString(R.string.cancel), null)
                        .setPositiveButton(getString(R.string.remove), (dialog, which) -> { recent.forget(doc); render(); }).show();
                }).show();
            return;
        }
        String[] options = {getString(R.string.change_name), doc.optBoolean("favorite") ? getString(R.string.unfavorite) : getString(R.string.favorite),
            getString(R.string.move_to_folder), getString(R.string.move_to_trash), getString(R.string.edit_pdf_pages)};
        if (doc.optBoolean("jpg")) options = Arrays.copyOf(options, 4);
        new AlertDialog.Builder(this).setTitle(doc.optString("name")).setItems(options, (d, i) -> {
            switch (i) {
                case 0:
                    askText(getString(R.string.display_name), doc.optString("name"), name -> {
                        if (!name.isEmpty()) { recent.update(doc, "name", name); render(); }
                    });
                    break;
                case 1: recent.update(doc, "favorite", !doc.optBoolean("favorite")); render(); break;
                case 2: folders(doc); break;
                case 3: recent.update(doc, "trash", true); render(); break;
                case 4: source(() -> importPdf(Uri.parse(doc.optString("uri")))); break;
            }
        }).show();
    }

    private void libraryControls(LinearLayout list) {
        LinearLayout tools = row(list);
        action(tools, search.isEmpty() ? getString(R.string.search) : getString(R.string.edit_search), SURFACE,
            v -> askText(getString(R.string.search_files), search, query -> { search = query; render(); }));
        action(tools, getString(R.string.folders), Color.WHITE, v -> folders(null));
        action(tools, getString(R.string.sort), Color.WHITE, v -> new AlertDialog.Builder(this).setTitle(getString(R.string.sort))
            .setSingleChoiceItems(new String[]{getString(R.string.newest), getString(R.string.alphabetical), getString(R.string.largest)}, sort, (d, i) -> {
                sort = i;
                d.dismiss();
                render();
            }).setNegativeButton(getString(R.string.cancel), null).show());
        LinearLayout filters = row(list);
        action(filters, getString(R.string.all), !trash && !favorites ? SELECTED : Color.WHITE,
            v -> { trash = favorites = false; search = location = ""; render(); });
        action(filters, getString(R.string.favorites), favorites ? SELECTED : Color.WHITE,
            v -> { trash = false; favorites = !favorites; render(); });
        action(filters, getString(R.string.trash), trash ? SELECTED : Color.WHITE,
            v -> { trash = !trash; favorites = false; search = ""; render(); });
        if (!search.isEmpty() || (!trash && !location.isEmpty())) {
            label(list, (trash ? "" : location + "  ") + (search.isEmpty() ? "" : "„" + search + "“"), 14, MUTED, true);
        }
    }

    private void pickPdf() {
        try {
            startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
                .setType("application/pdf"), IMPORT_PDF);
        } catch (ActivityNotFoundException error) { toast(getString(R.string.no_picker)); }
    }

    private void importPdf(Uri uri) {
        progress(getString(R.string.importing_pdf));
        loader.execute(() -> {
            List<String> added = new ArrayList<>();
            boolean success = false;
            File input = null;
            try {
                input = File.createTempFile("import-", ".pdf", getCacheDir());
                try (InputStream from = getContentResolver().openInputStream(uri);
                     OutputStream to = new FileOutputStream(input)) {
                    if (from == null) throw new IOException();
                    byte[] buffer = new byte[65536];
                    int count;
                    while ((count = from.read(buffer)) != -1) {
                        if (Thread.currentThread().isInterrupted()) throw new InterruptedIOException();
                        to.write(buffer, 0, count);
                    }
                }
                try (android.os.ParcelFileDescriptor fd = android.os.ParcelFileDescriptor.open(input, android.os.ParcelFileDescriptor.MODE_READ_ONLY);
                     android.graphics.pdf.PdfRenderer renderer = new android.graphics.pdf.PdfRenderer(fd)) {
                    for (int i = 0; i < renderer.getPageCount(); i++) {
                        if (Thread.currentThread().isInterrupted()) throw new InterruptedIOException();
                        try (android.graphics.pdf.PdfRenderer.Page page = renderer.openPage(i)) {
                            float scale = 2400f / Math.max(page.getWidth(), page.getHeight());
                            Bitmap bitmap = Bitmap.createBitmap(Math.max(1, Math.round(page.getWidth() * scale)),
                                Math.max(1, Math.round(page.getHeight() * scale)), Bitmap.Config.ARGB_8888);
                            try {
                                bitmap.eraseColor(Color.WHITE);
                                page.render(bitmap, null, null, android.graphics.pdf.PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY);
                                String file = UUID.randomUUID() + ".jpg";
                                added.add(file);
                                try (OutputStream out = new FileOutputStream(new File(folder, file))) {
                                    if (!bitmap.compress(Bitmap.CompressFormat.JPEG, 95, out)) throw new IOException();
                                }
                            } finally { bitmap.recycle(); }
                        }
                    }
                }
                success = !added.isEmpty();
            } catch (IOException | RuntimeException error) {
                for (String name : added) new File(folder, name).delete();
            } finally {
                if (input != null) input.delete();
            }
            boolean imported = success;
            runOnUiThread(() -> {
                if (isDestroyed()) return;
                busy = false;
                if (imported) append(added);
                else { render(); toast(getString(R.string.pdf_read_failed)); }
            });
        });
    }

    private void thumbnail(LinearLayout card,JSONObject doc) {
        FrameLayout frame=new FrameLayout(this);
        frame.setBackground(shape(Brand.SURFACE,8));
        card.addView(frame,-1,dp(102));
        ImageView image=new ImageView(this);
        image.setImageResource(R.drawable.scanner);

        frame.addView(image,new FrameLayout.LayoutParams(-1,-1,Gravity.CENTER));
        String key=doc.optString("uri")+doc.optLong("time");
        Bitmap cached=thumbs.get(key);
        if(cached!=null) { image.setImageBitmap(cached); return; }
        int version=generation;
        loader.execute(() -> {
            if (version!=generation) return;
            Uri uri=Uri.parse(doc.optString("uri"));
            try {
                Bitmap bitmap;
                if (doc.optBoolean("jpg")) {
                    bitmap=ImageDecoder.decodeBitmap(ImageDecoder.createSource(getContentResolver(),uri),
                        (decoder,info,source) -> decoder.setTargetSampleSize(Math.max(1,
                            Math.max(info.getSize().getWidth(),info.getSize().getHeight())/240)));
                } else {
                    try (android.os.ParcelFileDescriptor fd=getContentResolver().openFileDescriptor(uri,"r");
                         android.graphics.pdf.PdfRenderer pdf=new android.graphics.pdf.PdfRenderer(fd);
                         android.graphics.pdf.PdfRenderer.Page page=pdf.openPage(0)) {
                        float scale=240f/Math.max(page.getWidth(),page.getHeight());
                        bitmap=Bitmap.createBitmap(Math.max(1,Math.round(page.getWidth()*scale)),
                            Math.max(1,Math.round(page.getHeight()*scale)),Bitmap.Config.ARGB_8888);
                        bitmap.eraseColor(Color.WHITE);
                        page.render(bitmap,null,null,android.graphics.pdf.PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY);
                    }
                }
                thumbs.put(key,bitmap);
                runOnUiThread(() -> { if(version==generation) image.setImageBitmap(bitmap); });
            } catch (IOException | RuntimeException unavailable) {
                // Keep the app icon as a placeholder if the provider cannot render a preview.
            }
        });
    }

    private String count(int n) { return getResources().getQuantityString(R.plurals.page_count,n,n); }

    private boolean persist() {
        try {
            draft.save(book);
            unsaved=false;
            prune();
            return true;
        } catch (IOException error) {
            unsaved=true;
            toast(getString(R.string.save_error));
            return false;
        }
    }

    private void changed() {
        editing=!pages.names.isEmpty();
        book.touch(pages);
        newDocument=false;
        persist();
        render();
    }

    private void editor(LinearLayout parent) {
        boolean wide = getResources().getConfiguration().orientation == 2;
        LinearLayout body = wide ? row(parent) : parent;
        if (wide) body.getLayoutParams().height = -1;
        LinearLayout main = wide ? column() : parent;
        if (wide) body.addView(main,new LinearLayout.LayoutParams(0,-1,1));
        LinearLayout top = row(main);
        action(top, getString(R.string.editor_back), 0, v -> onBackPressed());
        label(top, getString(R.string.page_of,pages.index+1,pages.names.size()), 15, DARK, true)
            .setGravity(Gravity.CENTER);
        Button undo = action(top, "↶", 0, v -> { pages.undo(); changed(); });
        undo.setContentDescription(getString(R.string.undo));
        undo.setTextSize(23);
        Button redo=action(top,"↷",0,v -> { pages.redo(); changed(); });
        redo.setContentDescription(getString(R.string.redo));
        redo.setTextSize(23);
        redo.setEnabled(pages.canRedo());
        if (!redo.isEnabled()) redo.setAlpha(.4f);
        undo.setEnabled(pages.canUndo());
        if (!undo.isEnabled()) undo.setAlpha(.4f);
        ZoomView preview = new ZoomView(this);
        preview.setBackground(shape(Color.WHITE,12));
        main.addView(preview, new LinearLayout.LayoutParams(-1,0,1));
        load(preview, pages.names.get(pages.index), false);
        LinearLayout panel = parent;
        if (wide) {
            ScrollView scroll = new ScrollView(this);
            body.addView(scroll,new LinearLayout.LayoutParams(0,-1,1));
            panel = column();
            scroll.addView(panel);
        }
        thumbnails(panel);
        LinearLayout tools = row(panel);
        action(tools,getString(R.string.rotate),Color.WHITE,v -> { pages.rotate(); changed(); });
        action(tools,getString(R.string.filter),SURFACE,v -> {
            String name=pages.names.get(pages.index);
            startActivityForResult(new Intent(this,FilterScreen.class).putExtra("name",name)
                .putExtra("angle",pages.angle(name)).putExtra("settings",pages.filter(name))
                .putExtra("count",pages.names.size()),FILTER);
        });
        action(tools,getString(R.string.more),Color.WHITE,v -> new AlertDialog.Builder(this)
            .setTitle(getString(R.string.page,pages.index+1))
            .setItems(new String[]{getString(R.string.crop),getString(R.string.retake),getString(R.string.move),getString(R.string.recognize_text),getString(R.string.delete_page)},(d,i) -> {
                if (i == 0) {
                    String name=pages.names.get(pages.index);
                    startActivityForResult(new Intent(this,CropScreen.class).putExtra("name",name)
                        .putExtra("angle",pages.angle(name)), CROP_EDIT);
                } else if (i == 1) takePhoto(true);
                else if (i == 2) choosePosition();
                else if (i == 3) {
                    String name = pages.names.get(pages.index);
                    startActivity(new Intent(this, OcrScreen.class).putExtra("name", name)
                        .putExtra("angle", pages.angle(name)).putExtra("filters", pages.filter(name)));
                } else confirmDelete();
            }).show());
        sources(panel);
        action(row(panel),getString(R.string.export_count,count(pages.names.size())), DARK, v -> chooseDestination());
    }

    private void thumbnails(LinearLayout parent) {
        HorizontalScrollView scroll = new HorizontalScrollView(this);
        scroll.setHorizontalScrollBarEnabled(false);
        parent.addView(scroll, -1, dp(102));
        LinearLayout strip = new LinearLayout(this);
        scroll.addView(strip);
        for (int i=0; i<pages.names.size(); i++) {
            final int position = i;
            boolean active = i == pages.index;
            LinearLayout tile = column();
            tile.setGravity(Gravity.CENTER);
            tile.setPadding(dp(3),dp(4),dp(3),0);
            tile.setBackground(shape(active ? SELECTED : Color.WHITE,10));
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(dp(64), dp(90));
            p.setMargins(dp(3),dp(6),dp(3),dp(6));
            strip.addView(tile,p);
            ImageView image = new ImageView(this);
            tile.addView(image,-1,dp(59));
            load(image, pages.names.get(i), true);
            label(tile, String.valueOf(i+1),12,active ? DARK : MUTED,true);
            tile.setContentDescription(getString(R.string.move_hint,i+1));
            tile.setOnClickListener(v -> { pages.index = position; persist(); render(); });
            tile.setOnLongClickListener(v -> v.startDragAndDrop(null,new View.DragShadowBuilder(v),position,0));
            tile.setOnDragListener((v,event) -> {
                if (!(event.getLocalState() instanceof Integer)) return false;
                switch (event.getAction()) {
                    case DragEvent.ACTION_DRAG_ENTERED: v.setAlpha(.5f); break;
                    case DragEvent.ACTION_DRAG_EXITED:
                    case DragEvent.ACTION_DRAG_ENDED: v.setAlpha(1); break;
                    case DragEvent.ACTION_DROP:
                        pages.index = (Integer)event.getLocalState();
                        pages.move(position);
                        v.post(this::changed);
                        break;
                }
                return true;
            });
            if (active) scroll.post(() -> scroll.scrollTo(tile.getLeft() - (scroll.getWidth()-tile.getWidth())/2, 0));
        }
    }

    private void load(ImageView target, String name, boolean small) {
        load(target,name,small,pages);
    }

    private void load(ImageView target, String name, boolean small, Pages saved) {
        int angle = saved.angle(name);
        int version = generation;
        Filters settings = saved.filter(name);
        String key = name + ":" + angle + ":" + settings.key();
        Bitmap cached = small ? thumbs.get(key) : null;
        if (cached != null) {
            target.setImageBitmap(cached);
            return;
        }
        loader.execute(() -> {
            if (version != generation) return;
            try {
                Bitmap image = filteredPage(name, small ? 160 : 1800, angle, settings);
                if (small) thumbs.put(key,image);
                runOnUiThread(() -> { if (version == generation) target.setImageBitmap(image); });
            } catch (IOException | RuntimeException e) {
                runOnUiThread(() -> {
                    if (!small && version == generation) toast(getString(R.string.missing_image));
                });
            }
        });
    }

    private Bitmap filteredPage(String name, int limit, int angle, Filters settings) throws IOException {
        return FilterScreen.filtered(rotated(new File(folder,name),limit,angle), settings, false);
    }

    static Bitmap rotated(File file, int limit, int angle) throws IOException {
        Bitmap original = decode(file,limit);
        if (angle == 0) return original;
        Matrix rotation = new Matrix();
        rotation.setRotate(angle);
        Bitmap output = Bitmap.createBitmap(original,0,0,original.getWidth(),original.getHeight(),rotation,true);
        if (output != original) original.recycle();
        return output;
    }

    private void choosePosition() {
        String[] positions = new String[pages.names.size()];
        for (int i = 0; i < positions.length; i++) positions[i] = getString(R.string.position,i+1);
        new AlertDialog.Builder(this).setTitle(getString(R.string.move_page,pages.index+1))
            .setItems(positions, (dialog, target) -> {
                pages.move(target);
                changed();
            }).setNegativeButton(getString(R.string.cancel), null).show();
    }

    private void confirmDelete() {
        new AlertDialog.Builder(this).setTitle(getString(R.string.confirm_delete,pages.index+1))
            .setNegativeButton(getString(R.string.cancel), null).setPositiveButton(getString(R.string.delete), (dialog, which) -> {
                pages.remove();
                changed();
            }).show();
    }
    private void takePhoto(boolean replace) {
        replacing = replace;
        if (checkSelfPermission(android.Manifest.permission.CAMERA) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{android.Manifest.permission.CAMERA}, CAMERA);
            return;
        }
        PhotoProvider.photo(this).delete();
        startActivityForResult(new Intent(this, CameraScreen.class), CAMERA);
    }

    @Override public void onRequestPermissionsResult(int request,String[] permissions,int[] results) {
        super.onRequestPermissionsResult(request,permissions,results);
        if (request!=CAMERA) return;
        if (results.length>0 && results[0]==android.content.pm.PackageManager.PERMISSION_GRANTED) takePhoto(replacing);
        else toast(getString(R.string.camera_denied));
    }

    private void deviceCamera() {
        try {
            File file = PhotoProvider.photo(this);
            file.delete();
            if (!file.createNewFile()) throw new IOException();
            Intent intent = new Intent(MediaStore.ACTION_IMAGE_CAPTURE);
            intent.putExtra(MediaStore.EXTRA_OUTPUT, PhotoProvider.URI);
            intent.setClipData(ClipData.newRawUri(getString(R.string.photo), PhotoProvider.URI));
            startActivityForResult(intent.addFlags(GRANTS), DEVICE);
        } catch (IOException | RuntimeException e) {
            toast(getString(R.string.camera_failed));
        }
    }

    private void chooseDestination() {
        startActivityForResult(new Intent(this,ExportScreen.class).putExtra("pages",pages), SAVE);
    }

    private void importPhotos() {
        try {
            startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT)
                .addCategory(Intent.CATEGORY_OPENABLE).setType("image/*")
                .putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true), IMPORT);
        } catch (ActivityNotFoundException e) { toast(getString(R.string.no_image_picker)); }
    }

    private void progress(String message) {
        busy = true;
        generation++;
        root.removeAllViews();
        root.addView(new ProgressBar(this), -1, dp(100));
        label(root,message,16,DARK,true).setGravity(Gravity.CENTER);
    }

    @Override protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);
        if (request == TOOLS) {
            navigate(result==RESULT_OK ? 1 : 0);
        } else if (request == FILTER) {
            if (result == RESULT_OK && data != null) {
                pages.apply((Filters)data.getSerializableExtra("settings"),data.getBooleanExtra("all",false));
                changed();
            }
        } else if (request == CAMERA || request == DEVICE) {
            if (request == DEVICE) revokeUriPermission(PhotoProvider.URI, GRANTS);
            if (request == CAMERA && result == RESULT_FIRST_USER) {
                toast(getString(R.string.camera_fallback));
                deviceCamera();
            } else if (result == RESULT_OK) {
                startActivityForResult(new Intent(this,CropScreen.class), CROP_NEW);
            } else PhotoProvider.photo(this).delete();
        } else if (request == CROP_NEW || request == CROP_EDIT) {
            File raw=PhotoProvider.photo(this), corrected=CropScreen.result(this);
            try {
                if (result == RESULT_OK || (request == CROP_NEW && result == RESULT_FIRST_USER)) {
                    File output=result == RESULT_OK ? corrected : raw;
                    String name=UUID.randomUUID()+".jpg";
                    if (!output.renameTo(new File(folder,name))) throw new IOException();
                    if (request == CROP_EDIT || replacing) {
                        pages.replace(name);
                        changed();
                    } else append(Collections.singletonList(name));
                }
            } catch (IOException e) {
                toast(getString(R.string.photo_error));
            } finally {
                raw.delete();
                corrected.delete();
            }
        } else if (request == SAVE && result == RESULT_OK) {
            if (data!=null && data.getBooleanExtra("pdf",false)) {
                book.current=null;
                pages=new Pages();
                persist();
            }
            editing=false;
            navigate(0);
        } else if (result == RESULT_OK && data != null) {
            if (request == IMPORT_PDF && data.getData() != null) importPdf(data.getData());
            else if (request == IMPORT) {
                List<Uri> images = new ArrayList<>();
                ClipData clip = data.getClipData();
                if (clip != null) {
                    for (int i=0; i<clip.getItemCount(); i++) images.add(clip.getItemAt(i).getUri());
                } else if (data.getData() != null) images.add(data.getData());
                if (!images.isEmpty()) importImages(images);
            }
        }
    }

    private void importImages(List<Uri> images) {
        progress(getString(R.string.importing_images));
        loader.execute(() -> {
            List<String> added = new ArrayList<>();
            for (Uri uri : images) {
                File file = new File(folder,UUID.randomUUID() + ".img");
                try {
                    try (InputStream in = getContentResolver().openInputStream(uri);
                         OutputStream out = new FileOutputStream(file)) {
                        if (in == null) throw new IOException();
                        byte[] buffer = new byte[65536];
                        int n;
                        while ((n = in.read(buffer)) != -1) out.write(buffer,0,n);
                    }
                    decode(file,160).recycle();
                    added.add(file.getName());
                } catch (IOException | RuntimeException e) { file.delete(); }
            }
            runOnUiThread(() -> {
                if (isDestroyed()) return;
                busy = false;
                if (added.size() < images.size()) toast(getString(R.string.some_images_failed));
                append(added);
            });
        });
    }

    static Bitmap decode(File current, int limit) throws IOException {
        return ImageDecoder.decodeBitmap(ImageDecoder.createSource(current), (decoder, info, source) -> {
            decoder.setAllocator(ImageDecoder.ALLOCATOR_SOFTWARE);
            decoder.setMutableRequired(true);
            int w = info.getSize().getWidth(), h = info.getSize().getHeight();
            double scale = Math.min(1.0, (double) limit / Math.max(w, h));
            decoder.setTargetSize(Math.max(1, (int)(w * scale)), Math.max(1, (int)(h * scale)));
        });
    }
}
