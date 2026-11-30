package ru.vida.anime;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.content.SharedPreferences;
import android.database.Cursor;
import android.database.MatrixCursor;
import android.net.Uri;

/**
 * Read-only progress for Vida Launcher: the title and the last episode opened here.
 * The episode column is null until the user has opened an episode. Nothing else is shared.
 */
public final class ProgressProvider extends ContentProvider {
    @Override public boolean onCreate() {
        return true;
    }

    @Override public Cursor query(Uri uri, String[] projection, String selection, String[] arguments, String order) {
        if (!"/last".equals(uri.getPath())) return null;
        SharedPreferences prefs = getContext().getSharedPreferences("watch", android.content.Context.MODE_PRIVATE);
        MatrixCursor cursor = new MatrixCursor(new String[]{"title", "season", "episode"}, 1);
        cursor.addRow(new Object[]{"One Piece", 1,
                prefs.contains("episode") ? prefs.getInt("episode", 0) : null});
        return cursor;
    }

    @Override public String getType(Uri uri) {
        return "vnd.android.cursor.item/vnd.ru.vida.anime.progress";
    }

    @Override public Uri insert(Uri uri, ContentValues values) {
        throw new UnsupportedOperationException("Read only");
    }

    @Override public int delete(Uri uri, String selection, String[] arguments) {
        throw new UnsupportedOperationException("Read only");
    }

    @Override public int update(Uri uri, ContentValues values, String selection, String[] arguments) {
        throw new UnsupportedOperationException("Read only");
    }
}
