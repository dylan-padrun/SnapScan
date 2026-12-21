package de.privat.fotopdf;

import android.app.Activity;
import android.graphics.drawable.GradientDrawable;
import android.view.*;
import android.widget.*;

final class Brand {
    static final int INK=0xff142f56, SELECTED=0xffc5dbfa, SURFACE=0xffeff4fb,
        PAPER=0xffffffff, MUTED=0xff566782, LINE=0xffd9e1ed, DELETE=0xffc93646;

    static void tile(View v, int color) {
        float density=v.getResources().getDisplayMetrics().density;
        GradientDrawable face=new GradientDrawable();
        face.setColor(color);
        face.setCornerRadius(11*density);
        if (color==PAPER) face.setStroke(Math.round(density),LINE);
        v.setBackground(face);
        if (v instanceof Button) ((Button)v).setTextColor(color==INK ? PAPER : INK);
    }

    static void back(Activity screen, LinearLayout parent, boolean dark) {
        Button b = new Button(screen);
        b.setText(dark ? screen.getString(R.string.cancel_back) : screen.getString(R.string.back));
        b.setAllCaps(false);
        b.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        b.setBackgroundColor(0);
        b.setTextColor(dark ? PAPER : INK);
        b.setOnClickListener(v -> screen.onBackPressed());
        parent.addView(b,-2,Math.round(48*b.getResources().getDisplayMetrics().density));
    }

    static LinearLayout navigation(Activity screen, int selected, java.util.function.IntConsumer select) {
        LinearLayout bar = new LinearLayout(screen);
        float density = screen.getResources().getDisplayMetrics().density;
        String[] titles = {screen.getString(R.string.home),screen.getString(R.string.documents),screen.getString(R.string.pdf_tools)};
        int[] icons = {R.drawable.home,R.drawable.folder,R.drawable.tools};
        for (int i=0;i<titles.length;i++) {
            final int index=i;
            Button item=new Button(screen);
            item.setAllCaps(false);
            item.setText(titles[i]);
            item.setTextSize(12);
            item.setSelected(selected==i);
            item.setTextColor(selected==i ? INK : MUTED);
            item.setCompoundDrawablesWithIntrinsicBounds(0,icons[i],0,0);
            item.setCompoundDrawablePadding(Math.round(4*density));
            item.setPadding(0,Math.round(9*density),0,Math.round(8*density));
            item.setBackgroundColor(selected==i ? SURFACE : PAPER);
            item.setOnClickListener(v -> select.accept(index));
            bar.addView(item,new LinearLayout.LayoutParams(0,-2,1));
        }
        return bar;
    }
}
