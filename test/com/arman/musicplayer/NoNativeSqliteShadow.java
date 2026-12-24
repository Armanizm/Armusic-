package com.arman.musicplayer;

import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteException;
import android.database.sqlite.SQLiteOpenHelper;
import org.robolectric.annotation.Implementation;
import org.robolectric.annotation.Implements;

/**
 * Robolectric's native SQLite has no linux-arm64 build (this build box). The app's key-value Store already
 * survives a database that can't open (memory only), so the UI tests run with SQLite "failing to open".
 */
@Implements(SQLiteOpenHelper.class)
public class NoNativeSqliteShadow {
    @Implementation protected SQLiteDatabase getWritableDatabase() { throw new SQLiteException("no native SQLite in this test JVM"); }
    @Implementation protected SQLiteDatabase getReadableDatabase() { throw new SQLiteException("no native SQLite in this test JVM"); }
}
