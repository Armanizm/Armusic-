package com.arman.musicplayer;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.database.Cursor;
import android.database.MatrixCursor;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import android.provider.OpenableColumns;
import java.io.File;
import java.io.FileNotFoundException;

/**
 * v18.8: hands the one problem-report file (cacheDir/report/armusic-report.txt) to the app the user shares it with.
 * Not exported; read access is granted per share (FLAG_GRANT_READ_URI_PERMISSION). Any other path is refused.
 */
public class ReportProvider extends ContentProvider {
    static final String DIR = "report", NAME = "armusic-report.txt";

    static Uri uri(android.content.Context c) { return Uri.parse("content://" + c.getPackageName() + ".report/" + NAME); }

    File file() {
        android.content.Context c = getContext();
        return c == null ? null : new File(new File(c.getCacheDir(), DIR), NAME);
    }

    @Override public boolean onCreate() { return true; }

    @Override public ParcelFileDescriptor openFile(Uri uri, String mode) throws FileNotFoundException {
        File f = file();
        if (f == null || !NAME.equals(uri.getLastPathSegment()) || !f.isFile()) throw new FileNotFoundException(String.valueOf(uri));
        return ParcelFileDescriptor.open(f, ParcelFileDescriptor.MODE_READ_ONLY);
    }

    @Override public Cursor query(Uri uri, String[] projection, String selection, String[] selectionArgs, String sortOrder) {
        File f = file();
        if (f == null || !NAME.equals(uri.getLastPathSegment())) return null;
        String[] cols = projection == null ? new String[]{OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE} : projection;
        MatrixCursor c = new MatrixCursor(cols, 1);
        Object[] row = new Object[cols.length];
        for (int i = 0; i < cols.length; i++) {
            if (OpenableColumns.DISPLAY_NAME.equals(cols[i])) row[i] = NAME;
            else if (OpenableColumns.SIZE.equals(cols[i])) row[i] = f.length();
        }
        c.addRow(row);
        return c;
    }

    @Override public String getType(Uri uri) { return "text/plain"; }
    @Override public Uri insert(Uri uri, ContentValues values) { return null; }
    @Override public int delete(Uri uri, String selection, String[] selectionArgs) { return 0; }
    @Override public int update(Uri uri, ContentValues values, String selection, String[] selectionArgs) { return 0; }
}
