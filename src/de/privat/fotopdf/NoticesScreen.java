package de.privat.fotopdf;

import android.os.Bundle;
import android.widget.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;

public final class NoticesScreen extends LocalizedActivity {
    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        LinearLayout root=new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setFitsSystemWindows(true);
        root.setPadding(16,8,16,8);
        root.setBackgroundColor(Brand.PAPER);
        setContentView(root);
        Brand.back(this,root,false);
        String file=getIntent().getStringExtra("file");
        if(file==null) {
            try {
                ArrayList<String> files=new ArrayList<>();
                files.add("THIRD_PARTY_NOTICES.md");
                String[] names=getAssets().list("licenses");
                if(names!=null) for(String n:names) files.add("licenses/"+n);
                ListView list=new ListView(this);
                list.setAdapter(new ArrayAdapter<>(this,android.R.layout.simple_list_item_1,files));
                list.setOnItemClickListener((a,v,i,id)->startActivity(new android.content.Intent(this,NoticesScreen.class).putExtra("file",files.get(i))));
                root.addView(list);
            } catch(IOException e) { finish(); }
        } else {
            ScrollView scroll=new ScrollView(this);
            TextView text=new TextView(this);
            text.setTextColor(Brand.INK);
            text.setTextSize(14);
            text.setTextIsSelectable(true);
            scroll.addView(text);
            root.addView(scroll);
            try(InputStream in=getAssets().open(file); ByteArrayOutputStream out=new ByteArrayOutputStream()) {
                byte[] buffer=new byte[8192]; int n;
                while((n=in.read(buffer))!=-1) out.write(buffer,0,n);
                text.setText(new String(out.toByteArray(),StandardCharsets.UTF_8));
            } catch(IOException e) { finish(); }
        }
    }
}
