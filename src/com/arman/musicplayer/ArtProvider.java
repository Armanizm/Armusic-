package com.arman.musicplayer;

import android.content.ContentProvider;
import android.content.ContentUris;
import android.content.ContentValues;
import android.database.Cursor;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.media.MediaMetadataRetriever;
import android.net.Uri;
import android.os.Build;
import android.os.ParcelFileDescriptor;
import android.provider.MediaStore;
import java.io.File;
import java.io.FileNotFoundException;
import java.io.FileOutputStream;

/**
 * v18.5: album art for Android Auto as content:// URIs (content://com.arman.musicplayer.autoart/&lt;audio id&gt;).
 * Not exported: the library session grants read access to the trusted browser (Auto) per URI. Art is read from the
 * song's embedded picture (or the system thumbnail), scaled to 320 px and cached as JPEG in cacheDir/autoart.
 */
public class ArtProvider extends ContentProvider {
    static final int SIZE = 320;

    static String authority(android.content.Context c) { return c.getPackageName() + ".autoart"; }

    /** The MediaStore audio id of a local track URI (content://media/.../audio/media/123), or null. */
    static String audioId(String uri) {
        if (uri == null || !uri.startsWith("content://media/")) return null;
        String id = uri.substring(uri.lastIndexOf('/') + 1);
        if (id.isEmpty() || id.length() > 18) return null;
        for (int i = 0; i < id.length(); i++) if (!Character.isDigit(id.charAt(i))) return null;
        return id;
    }

    @Override public boolean onCreate() { return true; }

    @Override public ParcelFileDescriptor openFile(Uri uri, String mode) throws FileNotFoundException {
        String id = uri.getLastPathSegment();
        if (id == null || audioId("content://media/x/" + id) == null) throw new FileNotFoundException("bad id");
        File dir = new File(getContext().getCacheDir(), "autoart");
        File f = new File(dir, id + ".jpg");
        if (!f.exists()) {
            Bitmap b = load(ContentUris.withAppendedId(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, Long.parseLong(id)));
            if (b == null) throw new FileNotFoundException("no art");
            //noinspection ResultOfMethodCallIgnored
            dir.mkdirs();
            try (FileOutputStream o = new FileOutputStream(f)) { b.compress(Bitmap.CompressFormat.JPEG, 85, o); }
            catch (Exception e) { AppLog.w("ArtProvider/write", e); throw new FileNotFoundException("write failed"); }
        }
        return ParcelFileDescriptor.open(f, ParcelFileDescriptor.MODE_READ_ONLY);
    }

    Bitmap load(Uri audio) {
        MediaMetadataRetriever r = new MediaMetadataRetriever();
        try {
            r.setDataSource(getContext(), audio);
            byte[] pic = r.getEmbeddedPicture();
            if (pic != null) {
                BitmapFactory.Options o = new BitmapFactory.Options();
                o.inJustDecodeBounds = true;
                BitmapFactory.decodeByteArray(pic, 0, pic.length, o);
                int s = 1;
                while (Math.max(o.outWidth, o.outHeight) / (s * 2) >= SIZE) s *= 2;
                o = new BitmapFactory.Options(); o.inSampleSize = s;
                Bitmap b = BitmapFactory.decodeByteArray(pic, 0, pic.length, o);
                if (b != null) return b;
            }
        } catch (Throwable e) { AppLog.w("ArtProvider/embedded", e); }
        finally { try { r.release(); } catch (Throwable ignored) { AppLog.w("ArtProvider/release", ignored); } }
        if (Build.VERSION.SDK_INT >= 29) {
            try { return getContext().getContentResolver().loadThumbnail(audio, new android.util.Size(SIZE, SIZE), null); }
            catch (Throwable e) { AppLog.w("ArtProvider/thumb", e); }
        }
        return null;
    }

    @Override public String getType(Uri uri) { return "image/jpeg"; }
    @Override public Cursor query(Uri u, String[] p, String s, String[] a, String o) { return null; }
    @Override public Uri insert(Uri u, ContentValues v) { return null; }
    @Override public int delete(Uri u, String s, String[] a) { return 0; }
    @Override public int update(Uri u, ContentValues v, String s, String[] a) { return 0; }
}
