package de.privat.fotopdf;

import android.content.*;
import android.database.Cursor;
import android.net.Uri;
import android.provider.OpenableColumns;
import java.util.*;
import org.json.*;

final class Recent {
    private final Context context;
    private final SharedPreferences prefs;

    Recent(Context context) {
        this.context = context;
        prefs = context.getSharedPreferences("recent", Context.MODE_PRIVATE);
    }

    List<JSONObject> entries() {
        List<JSONObject> result = new ArrayList<>();
        try {
            JSONArray array = new JSONArray(prefs.getString("list", "[]"));
            for (int i = 0; i < array.length(); i++) result.add(array.getJSONObject(i));
        } catch (JSONException ignored) { }
        return result;
    }

    void add(Uri uri, int count, boolean jpg) {
        ContentResolver resolver = context.getContentResolver();
        try {
            resolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION);
        } catch (SecurityException ignored) { }
        String name = uri.getLastPathSegment();
        long size = -1;
        try (Cursor cursor = resolver.query(uri, new String[]{OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE}, null, null, null)) {
            if (cursor != null && cursor.moveToFirst()) {
                name = cursor.getString(0);
                if (!cursor.isNull(1)) size = cursor.getLong(1);
            }
        } catch (RuntimeException ignored) { }
        List<JSONObject> list = entries();
        list.removeIf(entry -> uri.toString().equals(entry.optString("uri")));
        try {
            list.add(0, new JSONObject().put("uri", uri.toString()).put("name", name)
                    .put("size", size).put("jpg", jpg).put("count", count).put("time", System.currentTimeMillis()));
        } catch (JSONException ignored) { return; }
        write(list);
    }

    private void write(List<JSONObject> entries) {
        prefs.edit().putString("list", new JSONArray(entries).toString()).apply();
    }

    void update(JSONObject doc, String field, Object value) {
        List<JSONObject> list = entries();
        for (JSONObject entry : list) {
            if (!entry.optString("uri").equals(doc.optString("uri"))) continue;
            try { entry.put(field, value); } catch (JSONException error) { return; }
            write(list);
            return;
        }
    }

    void forget(JSONObject doc) {
        List<JSONObject> list = entries();
        list.removeIf(entry -> entry.optString("uri").equals(doc.optString("uri")));
        write(list);
        try {
            context.getContentResolver().releasePersistableUriPermission(Uri.parse(doc.optString("uri")),
                Intent.FLAG_GRANT_READ_URI_PERMISSION);
        } catch (SecurityException ignored) { }
    }

    Set<String> folders() {
        return new TreeSet<>(prefs.getStringSet("folders", Collections.emptySet()));
    }

    void addFolder(String folder) {
        Set<String> folders = folders();
        folders.add(folder);
        prefs.edit().putStringSet("folders", folders).apply();
    }
}
