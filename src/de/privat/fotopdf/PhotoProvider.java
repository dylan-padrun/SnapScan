package de.privat.fotopdf;

import android.content.*;
import android.database.*;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import android.provider.OpenableColumns;
import java.io.*;

public class PhotoProvider extends ContentProvider {
    static final Uri URI = Uri.parse("content://de.privat.fotopdf.photo/capture.jpg");

    static File photo(Context context) {
        return new File(context.getCacheDir(), "capture.jpg");
    }

    static File exports(Context context) { return new File(context.getCacheDir(),"exports"); }

    static Uri shareUri(File file,String title) {
        return new Uri.Builder().scheme("content").authority(URI.getAuthority()).appendPath("export")
            .appendPath(file.getParentFile().getName()).appendPath(file.getName())
            .appendQueryParameter("name",title).build();
    }

    private File resolve(Uri uri) {
        if (URI.equals(uri)) return photo(getContext());
        if (!URI.getAuthority().equals(uri.getAuthority()) || !uri.getPath().matches(
                "/export/[0-9a-f-]{36}/scan[.](pdf|jpg)")) throw new IllegalArgumentException();
        return new File(exports(getContext()),uri.getPath().substring("/export/".length()));
    }

    @Override public boolean onCreate() { return true; }
    @Override public String getType(Uri uri) { return resolve(uri).getName().endsWith(".pdf") ? "application/pdf" : "image/jpeg"; }

    @Override public ParcelFileDescriptor openFile(Uri uri, String mode) throws FileNotFoundException {
        if (!URI.equals(uri) && !"r".equals(mode)) throw new FileNotFoundException();
        return ParcelFileDescriptor.open(resolve(uri), ParcelFileDescriptor.parseMode(mode));
    }

    @Override public Cursor query(Uri uri, String[] columns, String where, String[] args, String order) {
        if (columns == null) columns = new String[]{OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE};
        MatrixCursor cursor = new MatrixCursor(columns);
        MatrixCursor.RowBuilder row = cursor.newRow();
        File file = resolve(uri);
        String title = uri.getQueryParameter("name");
        for (String column : columns) {
            if (OpenableColumns.DISPLAY_NAME.equals(column)) row.add(title==null ? file.getName() : title);
            else if (OpenableColumns.SIZE.equals(column)) row.add(file.length());
            else row.add(null);
        }
        return cursor;
    }

    @Override public Uri insert(Uri uri, ContentValues values) { throw new UnsupportedOperationException(); }
    @Override public int update(Uri uri, ContentValues values, String where, String[] args) { throw new UnsupportedOperationException(); }
    @Override public int delete(Uri uri, String where, String[] args) { throw new UnsupportedOperationException(); }
}
