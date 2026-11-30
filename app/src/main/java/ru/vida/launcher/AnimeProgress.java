package ru.vida.launcher;

import android.content.Context;
import android.database.Cursor;
import android.net.Uri;

/** Last episode saved by the Vida Anime app, read through its progress provider. */
final class AnimeProgress {
    static final String PACKAGE = "ru.vida.anime";
    private static final Uri URI = Uri.parse("content://ru.vida.anime.progress/last");

    final String title;
    final int season;
    final int episode;

    private AnimeProgress(String title, int season, int episode) {
        this.title = title;
        this.season = season;
        this.episode = episode;
    }

    /** Null when Anime is missing, older than 0.8 or has no saved episode yet. */
    static AnimeProgress read(Context context) {
        try (Cursor cursor = context.getContentResolver().query(URI, null, null, null, null)) {
            if (cursor == null || !cursor.moveToFirst()) return null;
            int episode = cursor.getColumnIndex("episode");
            if (episode < 0 || cursor.isNull(episode)) return null;
            int title = cursor.getColumnIndex("title");
            int season = cursor.getColumnIndex("season");
            return new AnimeProgress(title < 0 ? "One Piece" : cursor.getString(title),
                    season < 0 ? 1 : cursor.getInt(season), cursor.getInt(episode));
        } catch (RuntimeException unavailable) {
            return null;
        }
    }
}
