package dev.motedeck.remote;

import android.content.*;
import android.database.Cursor;
import android.database.MatrixCursor;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import android.provider.OpenableColumns;
import java.io.File;
import java.io.FileNotFoundException;

/** Exposes a single, read-only APK to the system installer through a temporary URI grant. */
public final class UpdateProvider extends ContentProvider {
    static final String MIME="application/vnd.android.package-archive";
    static Uri uri(Context context) { return Uri.parse("content://"+context.getPackageName()+".updates/MoteDeck.apk"); }
    static File apk(Context context) { return new File(context.getCacheDir(),"verified-update.apk"); }
    @Override public boolean onCreate() { return true; }
    @Override public String getType(Uri uri) { return uri(getContext()).equals(uri) ? MIME : null; }
    @Override public ParcelFileDescriptor openFile(Uri uri,String mode) throws FileNotFoundException {
        if (!"r".equals(mode) || getType(uri)==null) throw new FileNotFoundException();
        return ParcelFileDescriptor.open(apk(getContext()),ParcelFileDescriptor.MODE_READ_ONLY);
    }
    @Override public Cursor query(Uri uri,String[] columns,String selection,String[] args,String sort) {
        if (getType(uri)==null) return null;
        if (columns==null) columns=new String[]{OpenableColumns.DISPLAY_NAME,OpenableColumns.SIZE};
        MatrixCursor cursor=new MatrixCursor(columns);
        MatrixCursor.RowBuilder row=cursor.newRow();
        for (String column : columns) {
            if (OpenableColumns.DISPLAY_NAME.equals(column)) row.add("MoteDeck.apk");
            else if (OpenableColumns.SIZE.equals(column)) row.add(apk(getContext()).length());
            else row.add(null);
        }
        return cursor;
    }
    @Override public Uri insert(Uri uri,ContentValues values) { throw new UnsupportedOperationException(); }
    @Override public int delete(Uri uri,String selection,String[] args) { throw new UnsupportedOperationException(); }
    @Override public int update(Uri uri,ContentValues values,String selection,String[] args) { throw new UnsupportedOperationException(); }
}
