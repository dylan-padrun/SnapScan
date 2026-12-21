package de.privat.fotopdf;

import android.app.AlertDialog;
import android.content.*;
import android.content.res.Configuration;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.provider.DocumentsContract;
import android.text.*;
import android.view.*;
import android.widget.*;
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader;
import com.tom_roush.pdfbox.pdmodel.PDDocument;
import java.io.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.IntConsumer;

public final class PdfPages extends LocalizedActivity {
    private static final int SINGLE=1, DIRECTORY=2;
    private final ExecutorService io=Executors.newSingleThreadExecutor();
    private final PdfPreviews previews=new PdfPreviews();
    private PagePlan plan;
    private File input;
    private String title,base;
    private LinearLayout body;
    private PageGrid grid;
    private Button position,summary,primary;
    private int columns=3, first, full=-1, beforeFilter;
    private boolean review, ready, saving;
    private volatile boolean cancelled,closed;
    private Uri deferred;
    private int deferredMode;
    private int[] visible, starts;
    private AlertDialog progressDialog;
    private ProgressBar progress;
    private int completed;

    private int dp(int n) { return Math.round(n*getResources().getDisplayMetrics().density); }
    private String s(int id,Object... args) { return getString(id,args); }
    private void notice(int id) { Toast.makeText(this,id,Toast.LENGTH_LONG).show(); }
    private LinearLayout.LayoutParams weight() { return new LinearLayout.LayoutParams(0,-2,1); }
    private LinearLayout.LayoutParams fill() { return new LinearLayout.LayoutParams(-1,0,1); }

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        PDFBoxResourceLoader.init(getApplicationContext());
        title=getIntent().getStringExtra("title");
        if (title==null) title="PDF";
        base=title.replaceFirst("(?i)\\.pdf$","").replaceAll("[\\\\/:*?\"<>|\\p{Cntrl}]","_");
        if (base.isEmpty()) base="PDF";
        if (state!=null) {
            plan=(PagePlan)state.getSerializable("plan");
            columns=state.getInt("columns",3);
            first=state.getInt("first");
            beforeFilter=state.getInt("beforeFilter");
            full=state.getInt("full",-1);
            review=state.getBoolean("review");
        }
        LinearLayout root=column();
        root.setFitsSystemWindows(true);
        root.setBackgroundColor(Brand.PAPER);
        body=column();
        body.setPadding(dp(10),0,dp(10),dp(6));
        root.addView(body,-1,-1);
        setContentView(root);
        Brand.back(this,body,false);
        body.addView(new ProgressBar(this),-1,dp(60));
        body.addView(text(s(R.string.loading_pages),16),-1,-2);
        io.execute(this::open);
    }

    private void open() {
        try {
            input=File.createTempFile("page-preview-", ".pdf",getCacheDir());
            try (InputStream in=getContentResolver().openInputStream(getIntent().getData());
                 OutputStream out=new FileOutputStream(input)) {
                if (in==null) throw new IOException();
                copy(in,out);
            }
            int count=previews.open(input);
            if (count==0) throw new IOException();
            runOnUiThread(() -> {
                if (closed || isFinishing()) return;
                if (plan==null) plan=new PagePlan(count);
                if (plan.size!=count) { notice(R.string.pdf_read_failed); finish(); return; }
                ready=true;
                show();
                if (deferred!=null) export(deferredMode,deferred);
            });
        } catch (IOException | RuntimeException ex) {
            runOnUiThread(() -> {
                if (closed || isFinishing()) return;
                notice(ex instanceof SecurityException ? R.string.protected_pdf : R.string.pdf_read_failed);
                finish();
            });
        }
    }

    @Override public void onSaveInstanceState(Bundle state) {
        super.onSaveInstanceState(state);
        state.putSerializable("plan",plan);
        state.putInt("first",top());
        state.putInt("beforeFilter",beforeFilter);
        state.putInt("columns",columns);
        state.putInt("full",full);
        state.putBoolean("review",review);
    }

    @Override public void onConfigurationChanged(Configuration configuration) {
        super.onConfigurationChanged(configuration);
        if (ready) { first=top(); show(); }
    }

    @Override public void onDestroy() {
        closed=true;
        cancelled=true;
        if (progressDialog!=null) progressDialog.dismiss();
        previews.reset();
        io.execute(() -> {
            previews.close();
            if (input!=null) input.delete();
        });
        io.shutdown();
        super.onDestroy();
    }

    @Override public void onBackPressed() {
        if (saving) { cancelled=true; return; }
        if (!ready) { finish(); return; }
        if (full>=0) full=-1;
        else if (review) review=false;
        else if (plan.anchor>=0) { plan.anchor=-1; first=top(); }
        else if (plan.onlySelected && !plan.splitting) { filter(); return; }
        else if (!plan.selected.isEmpty() || !plan.cuts.isEmpty()) {
            new AlertDialog.Builder(this).setTitle(R.string.discard_selection)
                .setMessage(R.string.selection_info).setNegativeButton(R.string.cancel,null)
                .setPositiveButton(R.string.discard,(d,i)->finish()).show();
            return;
        } else { finish(); return; }
        show();
    }

    private LinearLayout column() {
        LinearLayout view=new LinearLayout(this);
        view.setOrientation(LinearLayout.VERTICAL);
        return view;
    }

    private LinearLayout row(LinearLayout parent) {
        LinearLayout view=new LinearLayout(this);
        view.setGravity(Gravity.CENTER_VERTICAL);
        parent.addView(view,-1,-2);
        return view;
    }

    private TextView text(String value,int size) {
        TextView view=new TextView(this);
        view.setGravity(Gravity.CENTER);
        view.setText(value);
        view.setTextColor(Brand.INK);
        view.setTextSize(size);
        view.setPadding(dp(3),dp(3),dp(3),dp(3));
        return view;
    }

    private Button button(LinearLayout parent,String value,int color,Runnable action) {
        Button b=new Button(this);
        b.setAllCaps(false);
        b.setText(value);
        b.setTextSize(14);
        b.setMinWidth(0);
        b.setMinimumWidth(0);
        b.setPadding(dp(4),0,dp(4),0);
        b.setTextColor(Brand.INK);
        if (color==0) b.setBackgroundColor(0); else Brand.tile(b,color);
        b.setOnClickListener(v -> action.run());
        LinearLayout.LayoutParams slot=parent.getOrientation()==LinearLayout.VERTICAL
            ? new LinearLayout.LayoutParams(-1,-2) : weight();
        slot.setMargins(dp(2),dp(2),dp(2),dp(2));
        parent.addView(b,slot);
        return b;
    }

    private void icon(LinearLayout row,String symbol,int description,Runnable action) {
        Button b=button(row,symbol,0,action);
        b.setTextSize(23);
        b.setContentDescription(s(description));
        b.setLayoutParams(new LinearLayout.LayoutParams(dp(44),dp(46)));
    }

    private int top() {
        if (grid==null || visible==null || visible.length==0) return first;
        return visible[Math.max(0,Math.min(visible.length-1,grid.getFirstVisiblePosition()))];
    }

    private void show() {
        previews.reset();
        body.removeAllViews();
        grid=null;
        starts=plan.starts();
        LinearLayout header=row(body);
        icon(header,"‹",R.string.back_description,this::onBackPressed);
        if (full>=0) { fullscreen(header); return; }
        if (review) { results(header); return; }
        TextView name=text(title,15);
        name.setSingleLine();
        name.setEllipsize(TextUtils.TruncateAt.MIDDLE);
        name.setTypeface(Typeface.DEFAULT_BOLD);
        header.addView(name,weight());
        position=button(header,"",0,this::jump);
        position.setLayoutParams(new LinearLayout.LayoutParams(-2,dp(46)));
        position.setContentDescription(s(R.string.jump));
        if (!plan.splitting) icon(header,"▦",R.string.layout,this::layoutMenu);
        icon(header,"⋮",R.string.more,this::menu);
        boolean compact=getResources().getConfiguration().screenHeightDp<450;
        LinearLayout tabs=row(body);
        button(tabs,s(R.string.select_pages),plan.splitting?Brand.PAPER:Brand.SURFACE,()->mode(false));
        button(tabs,s(R.string.separate_pdf),plan.splitting?Brand.SURFACE:Brand.PAPER,()->mode(true));
        LinearLayout bar=compact ? tabs : row(body);
        if (plan.splitting) {
            button(bar,s(R.string.auto_split),0,this::autoMenu);
            button(bar,s(R.string.reset),0,()->{ first=top(); plan.cuts.clear(); show(); });
        } else if (plan.anchor>=0) {
            bar.addView(text(s(R.string.pick_end,plan.anchor+1),13),weight());
            button(bar,s(R.string.cancel),0,this::onBackPressed);
        } else if (plan.onlySelected) {
            button(bar,s(R.string.show_pages),0,this::filter);
        } else {
            button(bar,s(R.string.select_all),0,()->{ plan.selected.set(0,plan.size); refresh(); });
            button(bar,s(R.string.page_range),0,this::ranges);
        }
        buildGrid();
        LinearLayout footer=row(body);
        summary=button(footer,"",0,()->{ if (!plan.splitting) filter(); });
        if (!plan.splitting) {
            summary.setLayoutParams(new LinearLayout.LayoutParams(0,-2,2));
            button(footer,s(R.string.clear_selection),0,()->{
                plan.selected.clear();
                plan.anchor=-1;
                if (plan.onlySelected) filter(); else { first=top(); show(); }
            });
        } else summary.setClickable(false);
        primary=button(compact?footer:body,"",Brand.INK,()->{
            first=top();
            if (plan.splitting) { review=true; show(); }
            else chooseSingle();
        });
        updateFooter();
    }

    private void mode(boolean split) {
        if (plan.splitting==split) return;
        if (split && plan.size<2) { notice(R.string.need_two); return; }
        first=top();
        plan.splitting=split;
        plan.anchor=-1;
        show();
    }

    private void filter() {
        if (plan.selected.isEmpty() && !plan.onlySelected) return;
        if (!plan.onlySelected) { beforeFilter=top(); first=plan.selected.nextSetBit(0); }
        else first=beforeFilter;
        plan.onlySelected=!plan.onlySelected;
        plan.anchor=-1;
        show();
    }

    private void updateFooter() {
        int n=plan.selected.cardinality();
        if (plan.splitting) {
            summary.setText(getResources().getQuantityString(R.plurals.pdf_count,starts.length,starts.length));
            primary.setText(R.string.review);
        } else {
            summary.setText(s(R.string.selection_count,n,plan.size)+"  ›");
            primary.setText(s(R.string.create_pdf,n));
        }
        primary.setEnabled(plan.splitting ? starts.length>1 : n>0 && plan.anchor<0);
        primary.setAlpha(primary.isEnabled()?1f:.45f);
    }

    private void refresh() {
        if (plan.onlySelected && !plan.splitting) { first=top(); show(); return; }
        starts=plan.starts();
        ((BaseAdapter)grid.getAdapter()).notifyDataSetChanged();
        updateFooter();
    }

    private void buildGrid() {
        boolean filtered=plan.onlySelected && !plan.splitting;
        visible=new int[filtered?plan.selected.cardinality():plan.size];
        int page=0;
        for (int i=0;i<visible.length;i++) {
            if (filtered) page=plan.selected.nextSetBit(page);
            visible[i]=page++;
        }
        int count=plan.splitting?1:columns;
        PageGrid view=new PageGrid();
        grid=view;
        view.setNumColumns(count);
        view.setVerticalSpacing(dp(6));
        view.setHorizontalSpacing(dp(5));
        view.setStretchMode(GridView.STRETCH_COLUMN_WIDTH);
        view.setAdapter(new Tiles());
        view.setFastScrollEnabled(visible.length>20);
        view.setFastScrollAlwaysVisible(visible.length>20);
        view.setScrollBarStyle(View.SCROLLBARS_INSIDE_INSET);
        view.setOnScrollListener(new AbsListView.OnScrollListener() {
            @Override public void onScrollStateChanged(AbsListView list,int state) {
                if (list!=grid) return;
                if (state==SCROLL_STATE_IDLE) {
                    int next=list.getLastVisiblePosition()+1;
                    if (next<visible.length) previews.prefetch(visible[next]);
                    int prev=list.getFirstVisiblePosition()-1;
                    if (prev>=0) previews.prefetch(visible[prev]);
                }
            }
            @Override public void onScroll(AbsListView list,int start,int shown,int total) {
                if (list==grid && start<visible.length) {
                    position.setText((visible[start]+1)+" / "+plan.size);
                    position.setContentDescription(s(R.string.jump)+", "+s(R.string.page_of,visible[start]+1,plan.size));
                }
            }
        });
        body.addView(view,fill());
        int target=Arrays.binarySearch(visible,first);
        if (target<0) target=Math.min(visible.length-1,-target-1);
        view.setSelection(Math.max(0,target));
    }

    private final class PageGrid extends GridView {
        private float scale;
        private boolean scaling;
        private final ScaleGestureDetector detector;
        PageGrid() {
            super(PdfPages.this);
            detector=new ScaleGestureDetector(PdfPages.this,new ScaleGestureDetector.SimpleOnScaleGestureListener(){
                @Override public boolean onScaleBegin(ScaleGestureDetector d) {
                    scale=1;
                    return !plan.splitting;
                }
                @Override public boolean onScale(ScaleGestureDetector d) {
                    scale*=d.getScaleFactor();
                    return true;
                }
                @Override public void onScaleEnd(ScaleGestureDetector d) {
                    int next=scale>1.18f ? Math.max(2,columns-1) : scale<.85f ? Math.min(4,columns+1) : columns;
                    if (next!=columns) post(()->{ if (grid==PageGrid.this) resize(next); });
                }
            });
            detector.setQuickScaleEnabled(false);
        }
        @Override public boolean dispatchTouchEvent(MotionEvent e) {
            if (e.getActionMasked()==MotionEvent.ACTION_DOWN) scaling=false;
            detector.onTouchEvent(e);
            if (e.getPointerCount()>1 && !scaling && !plan.splitting) {
                scaling=true;
                MotionEvent cancel=MotionEvent.obtain(e);
                cancel.setAction(MotionEvent.ACTION_CANCEL);
                super.dispatchTouchEvent(cancel);
                cancel.recycle();
            }
            return scaling || super.dispatchTouchEvent(e);
        }
    }

    private final class Tiles extends BaseAdapter implements SectionIndexer {
        private final int[] pages=visible;
        private final int step=Math.max(1,(pages.length+99)/100);
        private final String[] sections=new String[(pages.length+step-1)/step];
        Tiles() {
            for (int i=0;i<sections.length;i++) sections[i]=String.valueOf(pages[i*step]+1);
        }
        @Override public int getCount() { return pages.length; }
        @Override public Integer getItem(int index) { return pages[index]; }
        @Override public long getItemId(int index) { return pages[index]; }
        @Override public Object[] getSections() { return sections; }
        @Override public int getPositionForSection(int section) { return Math.min(pages.length-1,section*step); }
        @Override public int getSectionForPosition(int index) { return Math.min(sections.length-1,index/step); }
        @Override public View getView(int index,View old,ViewGroup parent) {
            Tile tile=old instanceof Tile ? (Tile)old : new Tile();
            tile.bind(pages[index]);
            return tile;
        }
    }

    private final class Tile extends LinearLayout {
        private final ImageView image=new ImageView(PdfPages.this);
        private final TextView caption=text("",13);
        private final TextView check=text("",16);
        private final Button cut;
        private final ImageButton zoom=new ImageButton(PdfPages.this);
        private int page;
        Tile() {
            super(PdfPages.this);
            boolean list=plan.splitting || columns==1;
            setOrientation(list?HORIZONTAL:VERTICAL);
            setGravity(Gravity.CENTER_VERTICAL);
            setPadding(dp(4),dp(4),dp(4),dp(4));
            FrameLayout frame=new FrameLayout(PdfPages.this);
            int width=getResources().getConfiguration().screenWidthDp;
            int height=list?132:Math.min(270,Math.max(80,(width-58)*13/(columns*10)));
            addView(frame,list?dp(102):-1,dp(height));
            frame.addView(image,-1,-1);
            image.setScaleType(ImageView.ScaleType.FIT_CENTER);
            if (!plan.splitting) {
                check.setTextColor(Brand.PAPER);
                frame.addView(check,new FrameLayout.LayoutParams(dp(26),dp(26),Gravity.TOP|Gravity.END));
            }
            zoom.setImageResource(R.drawable.search);
            zoom.setBackgroundColor(0xe6ffffff);
            zoom.setPadding(dp(8),dp(8),dp(8),dp(8));
            frame.addView(zoom,new FrameLayout.LayoutParams(dp(40),dp(40),Gravity.BOTTOM|Gravity.START));
            LinearLayout detail=column();
            if (list) addView(detail,weight()); else addView(detail,-1,-2);
            detail.addView(caption,-1,-2);
            cut=plan.splitting ? button(detail,"",0,()->toggle(page)) : null;
            zoom.setOnClickListener(v->preview(page));
            setOnClickListener(v->{ if (plan.splitting) preview(page); else toggle(page); });
            if (!plan.splitting) setOnLongClickListener(v->{
                first=top();
                plan.anchor=page;
                plan.onlySelected=false;
                show();
                return true;
            });
        }

        void bind(int index) {
            page=index;
            boolean chosen=plan.selected.get(page);
            boolean boundary=plan.cuts.get(page);
            GradientDrawable border=new GradientDrawable();
            border.setCornerRadius(dp(9));
            boolean active=plan.splitting?boundary:chosen || plan.anchor==page;
            border.setStroke(dp(active?2:1),active?Brand.INK:Brand.LINE);
            border.setColor(active?Brand.SURFACE:Brand.PAPER);
            setBackground(border);
            String label=s(R.string.page,page+1);
            image.setContentDescription(label);
            zoom.setContentDescription(s(R.string.preview_page,page+1));
            if (plan.splitting) {
                int part=Arrays.binarySearch(starts,page);
                part=part<0?-part-1:part+1;
                caption.setText(label+"  ·  "+s(R.string.part,part));
                cut.setVisibility(page==plan.size-1?INVISIBLE:VISIBLE);
                cut.setText(s(boundary?R.string.remove_cut:R.string.cut_after,page+1));
                Brand.tile(cut,boundary?Brand.INK:Brand.PAPER);
            } else {
                caption.setText(columns==1?label:String.valueOf(page+1));
                check.setText(chosen?"✓":"○");
                check.setTextColor(chosen?Brand.PAPER:Brand.INK);
                Brand.tile(check,chosen?Brand.INK:Brand.PAPER);
                setContentDescription(label+", "+s(chosen?R.string.chosen:R.string.not_chosen));
            }
            previews.load(image,page,false);
        }
    }

    private void preview(int page) {
        first=top();
        full=page;
        show();
    }

    private void toggle(int page) {
        boolean rebuild=plan.anchor>=0 || (!plan.splitting && plan.onlySelected);
        plan.toggle(page);
        if (full>=0) {
            if (!plan.splitting && plan.onlySelected && !plan.selected.get(page)) {
                int next=plan.selected.nextSetBit(page);
                full=next<0?plan.selected.previousSetBit(page):next;
            }
            show();
        } else if (rebuild) { first=top(); show(); }
        else refresh();
    }

    private void fullscreen(LinearLayout header) {
        header.addView(text(s(R.string.page_of,full+1,plan.size),17),weight());
        ZoomView page=new ZoomView(this);
        page.setPager(this::turn);
        page.setBackgroundColor(Brand.SURFACE);
        body.addView(page,fill());
        previews.load(page,full,true);
        LinearLayout controls=row(body);
        icon(controls,"‹",R.string.previous_page,()->turn(-1));
        if (plan.splitting) {
            if (full+1<plan.size) button(controls,s(plan.cuts.get(full)?R.string.remove_cut:R.string.cut_after,full+1),
                Brand.INK,()->toggle(full));
            else controls.addView(text(s(R.string.last_page),14),weight());
        } else {
            button(controls,s(plan.selected.get(full)?R.string.page_selected:R.string.select_page),
                Brand.INK,()->toggle(full));
        }
        icon(controls,"›",R.string.next_page,()->turn(1));
    }

    private void turn(int delta) {
        int next=full+delta;
        if (plan.onlySelected && !plan.splitting)
            next=delta>0 ? plan.selected.nextSetBit(next) : plan.selected.previousSetBit(next);
        if (next>=0 && next<plan.size) { full=next; first=next; show(); }
    }

    private void choices(int title,int[] items,IntConsumer select) {
        String[] labels=new String[items.length];
        for (int i=0;i<items.length;i++) labels[i]=s(items[i]);
        new AlertDialog.Builder(this).setTitle(title).setItems(labels,(d,i)->select.accept(i))
            .setNegativeButton(R.string.cancel,null).show();
    }

    private void resize(int count) {
        first=top();
        columns=count;
        show();
    }

    private void layoutMenu() {
        choices(R.string.layout,new int[]{R.string.large,R.string.medium,R.string.small,R.string.page_list},
            i->resize(i==3?1:i+2));
    }

    private void menu() {
        if (plan.splitting) {
            choices(R.string.separate_pdf,new int[]{R.string.jump,R.string.auto_split,R.string.reset},i->{
                if (i==0) jump();
                else if (i==1) autoMenu();
                else { plan.cuts.clear(); refresh(); }
            });
            return;
        }
        choices(R.string.select_pages,new int[]{R.string.select_all,R.string.clear_selection,
            R.string.invert,R.string.ranges,R.string.even,R.string.odd,R.string.jump},i->{
            if (i==6) { jump(); return; }
            if (i==3) { manualRanges(); return; }
            first=top();
            plan.anchor=-1;
            plan.onlySelected=false;
            if (i==0) plan.selected.set(0,plan.size);
            if (i==1) plan.selected.clear();
            if (i==2) plan.selected.flip(0,plan.size);
            if (i==4 || i==5) plan.parity(i==4);
            show();
        });
    }

    private void prompt(int title,String initial,String hint,boolean numeric,int positive,
                        int error,java.util.function.Consumer<String> accept) {
        EditText field=new EditText(this);
        field.setSingleLine();
        if (numeric) field.setInputType(InputType.TYPE_CLASS_NUMBER);
        field.setHint(hint);
        field.setText(initial);
        field.selectAll();
        AlertDialog dialog=new AlertDialog.Builder(this).setTitle(title).setView(field)
            .setNegativeButton(R.string.cancel,null).setPositiveButton(positive,null).show();
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->{
            try {
                accept.accept(field.getText().toString().trim());
                dialog.dismiss();
            } catch (IllegalArgumentException ex) { field.setError(s(error)); }
        });
    }

    private void jump() {
        prompt(R.string.jump,"","1–"+plan.size,true,R.string.go,R.string.invalid_page,value->{
            int page=Integer.parseInt(value);
            if (page<1 || page>plan.size) throw new IllegalArgumentException();
            if (!plan.splitting) plan.onlySelected=false;
            first=page-1;
            show();
        });
    }

    private EditText endpoint(LinearLayout fields,int label) {
        EditText field=new EditText(this);
        field.setSingleLine();
        field.setInputType(InputType.TYPE_CLASS_NUMBER);
        field.setHint(label);
        field.setContentDescription(s(label));
        fields.addView(field,weight());
        return field;
    }

    private void ranges() {
        LinearLayout panel=column();
        panel.setPadding(dp(20),dp(8),dp(20),0);
        LinearLayout fields=row(panel);
        EditText from=endpoint(fields,R.string.start_page);
        EditText to=endpoint(fields,R.string.end_page);
        TextView hint=text(s(R.string.long_press),14);
        panel.addView(hint);
        TextWatcher watcher=new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence text,int start,int count,int after) {}
            @Override public void onTextChanged(CharSequence text,int start,int before,int count) {}
            @Override public void afterTextChanged(Editable text) {
                int length=0;
                try {
                    int a=Integer.parseInt(from.getText().toString());
                    int b=Integer.parseInt(to.getText().toString());
                    if (a>0 && a<=b && b<=plan.size) length=b-a+1;
                } catch (NumberFormatException ignored) {}
                hint.setText(length>0 ? getResources().getQuantityString(R.plurals.page_count,length,length)
                    : s(R.string.long_press));
            }
        };
        from.addTextChangedListener(watcher);
        to.addTextChangedListener(watcher);
        AlertDialog dialog=new AlertDialog.Builder(this).setTitle(R.string.page_range).setView(panel)
            .setNegativeButton(R.string.cancel,null).setNeutralButton(R.string.ranges,(d,i)->manualRanges())
            .setPositiveButton(R.string.add_selection,null).show();
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->{
            try {
                String start=from.getText().toString();
                plan.addRanges(start+"-"+to.getText());
                first=Integer.parseInt(start)-1;
                dialog.dismiss();
                show();
            } catch (IllegalArgumentException e) { to.setError(s(R.string.invalid_page)); }
        });
    }

    private void manualRanges() {
        prompt(R.string.ranges,"",s(R.string.range_hint),false,R.string.add_selection,R.string.invalid_page,value->{
            plan.addRanges(value);
            plan.onlySelected=false;
            first=Integer.parseInt(value.split("[,-]")[0].trim())-1;
            show();
        });
    }

    private void autoMenu() {
        choices(R.string.auto_split,new int[]{R.string.each_page,R.string.every_two,R.string.every_five,R.string.custom_interval},i->{
            if (i==3) prompt(R.string.interval,"","1–"+(plan.size-1),true,R.string.apply,
                R.string.invalid_page,value->interval(Integer.parseInt(value)));
            else interval(new int[]{1,2,5}[i]);
        });
    }

    private void interval(int step) {
        if (step<1 || step>=plan.size) { notice(R.string.invalid_interval); return; }
        Runnable apply=()->{ plan.every(step); refresh(); };
        if (plan.cuts.isEmpty()) apply.run();
        else new AlertDialog.Builder(this).setTitle(R.string.replace_cuts)
            .setNegativeButton(R.string.cancel,null).setPositiveButton(R.string.apply,(d,i)->apply.run()).show();
    }

    private String filename(int part) { return plan.filename(starts[part],base,part); }

    private void results(LinearLayout header) {
        header.addView(text(s(R.string.review),18),weight());
        ListView files=new ListView(this);
        files.setAdapter(new BaseAdapter(){
            @Override public int getCount() { return starts.length; }
            @Override public Object getItem(int i) { return filename(i); }
            @Override public long getItemId(int i) { return i; }
            @Override public View getView(int i,View reuse,ViewGroup parent) {
                TextView name=reuse==null?text("",15):(TextView)reuse;
                int end=i+1<starts.length?starts[i+1]:plan.size;
                int start=starts[i]+1;
                name.setText(filename(i)+"   ✎\n"+(end==start?s(R.string.page,start):s(R.string.from_to,start,end)));
                name.setGravity(Gravity.START);
                name.setPadding(dp(12),dp(16),dp(12),dp(16));
                return name;
            }
        });
        files.setOnItemClickListener((parent,view,i,id)->prompt(R.string.rename,filename(i),
            s(R.string.filename),false,R.string.apply,R.string.invalid_name,value->{
                String name=PagePlan.cleanName(value);
                for (int j=0;j<starts.length;j++)
                    if (i!=j && name.equalsIgnoreCase(filename(j))) throw new IllegalArgumentException();
                plan.names.put(starts[i],name);
                files.invalidateViews();
            }));
        body.addView(files,fill());
        button(body,s(R.string.save_batch,starts.length),Brand.INK,()->{
            Set<String> unique=new TreeSet<>(String.CASE_INSENSITIVE_ORDER);
            for (int i=0;i<starts.length;i++) if (!unique.add(filename(i))) {
                notice(R.string.invalid_name);
                return;
            }
            pick(new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE),DIRECTORY);
        });
    }

    private void chooseSingle() {
        pick(new Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
            .setType("application/pdf").putExtra(Intent.EXTRA_TITLE,base+"_"+s(R.string.pages_filename)),SINGLE);
    }

    private void pick(Intent intent,int mode) {
        try { startActivityForResult(intent,mode); }
        catch (ActivityNotFoundException ex) { notice(R.string.no_picker); }
    }

    @Override protected void onActivityResult(int request,int status,Intent data) {
        super.onActivityResult(request,status,data);
        if (status!=RESULT_OK || data==null || data.getData()==null) return;
        Uri dest=data.getData();
        if (request==SINGLE && isSource(dest)) { notice(R.string.new_filename); return; }
        if (!ready) { deferred=dest; deferredMode=request; }
        else export(request,dest);
    }

    private void checkCancelled() throws InterruptedIOException {
        if (cancelled || closed) throw new InterruptedIOException();
    }

    private void copy(InputStream in,OutputStream out) throws IOException {
        byte[] buffer=new byte[65536];
        int n;
        while ((n=in.read(buffer))!=-1) {
            checkCancelled();
            out.write(buffer,0,n);
        }
    }

    private void export(int mode,Uri dest) {
        if (saving) return;
        saving=true;
        cancelled=false;
        completed=0;
        progress=new ProgressBar(this,null,android.R.attr.progressBarStyleHorizontal);
        progress.setMax(plan.splitting?plan.size:plan.selected.cardinality());
        progressDialog=new AlertDialog.Builder(this).setTitle(R.string.processing_pdf)
            .setView(progress).setCancelable(false).setNegativeButton(R.string.cancel,null).show();
        progressDialog.getButton(AlertDialog.BUTTON_NEGATIVE).setOnClickListener(v->{
            cancelled=true;
            v.setEnabled(false);
        });
        io.execute(()->{
            boolean success=false;
            try {
                PageWriter.write(input,plan,getCacheDir(),new PageWriter.Sink(){
                    @Override public void progress(int done,int total) throws IOException {
                        checkCancelled();
                        if (done%Math.max(1,total/100)==0 || done==total)
                            runOnUiThread(()->{ if (!closed) progress.setProgress(done); });
                    }
                    @Override public void save(PDDocument output,int part) throws IOException {
                        checkCancelled();
                        File staging=File.createTempFile("extract-", ".pdf",getCacheDir());
                        try {
                            output.save(staging);
                            checkCancelled();
                            writeResult(mode,dest,part,staging);
                            completed++;
                        } finally { staging.delete(); }
                    }
                });
                success=true;
            } catch (IOException | RuntimeException failure) {
                // Completed files remain usable. The user can retry without losing the selection.
            }
            boolean saved=success;
            runOnUiThread(()->{
                if (closed) return;
                saving=false;
                progressDialog.dismiss();
                if (saved) {
                    Toast.makeText(this,mode==SINGLE?s(R.string.pdf_saved):s(R.string.saved_batch,completed),
                        Toast.LENGTH_LONG).show();
                    finish();
                } else new AlertDialog.Builder(this)
                    .setTitle(cancelled?R.string.stopped:R.string.pdf_save_error)
                    .setMessage(s(R.string.completed_count,completed,mode==SINGLE?1:starts.length))
                    .setPositiveButton(R.string.ok,null).show();
            });
        });
    }

    private boolean isSource(Uri target) {
        Uri source=getIntent().getData();
        if (target.equals(source)) return true;
        // A tree URI and a document URI may refer to the same provider document.
        return Objects.equals(target.getAuthority(),source.getAuthority())
            && DocumentsContract.isDocumentUri(this,source)
            && DocumentsContract.isDocumentUri(this,target)
            && DocumentsContract.getDocumentId(target).equals(DocumentsContract.getDocumentId(source));
    }

    private void writeResult(int mode,Uri dest,int part,File staging) throws IOException {
        ContentResolver resolver=getContentResolver();
        Uri target=dest;
        if (mode==DIRECTORY) {
            Uri parent=DocumentsContract.buildDocumentUriUsingTree(dest,DocumentsContract.getTreeDocumentId(dest));
            target=DocumentsContract.createDocument(resolver,parent,"application/pdf",filename(part));
        }
        if (target==null || isSource(target)) throw new IOException();
        try (InputStream in=new FileInputStream(staging);
             OutputStream out=resolver.openOutputStream(target,"wt")) {
            if (out==null) throw new IOException();
            copy(in,out);
        } catch (IOException | RuntimeException failure) {
            if (mode==DIRECTORY) {
                try { DocumentsContract.deleteDocument(resolver,target); }
                catch (IOException | RuntimeException ignored) { }
            }
            throw failure;
        }
    }
}
