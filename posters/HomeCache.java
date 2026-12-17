package ru.vida.launcher;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.drawable.Drawable;
import android.net.Uri;
import android.util.LruCache;
import org.json.JSONArray;
import org.json.JSONException;
import java.util.ArrayList;
import java.util.List;
import ru.vida.launcher.UsbVideos.Video;

public final class HomeCache {
    private static final LruCache<Integer, Drawable.ConstantState> icons = new LruCache<>(6);

    public static Drawable icon(Context context, int id) {
        Drawable.ConstantState state = icons.get(id);
        if (state != null) return state.newDrawable(context.getResources());
        Drawable image = context.getDrawable(id);
        if (image != null && image.getConstantState() != null) icons.put(id, image.getConstantState());
        return image;
    }

    private static SharedPreferences prefs(Context context) {
        return context.getSharedPreferences("usb_videos", Context.MODE_PRIVATE);
    }

    private static String last(SharedPreferences prefs) {
        return prefs.getString("lastToshiba", prefs.getString("last", ""));
    }

    // Only the last item and its immediate successor can appear on the evening card.
    public static List<Video> restore(Context context) {
        SharedPreferences state = prefs(context);
        List<Video> result = new ArrayList<>(2);
        try {
            JSONArray entries = new JSONArray(state.getString("homePair", "[]"));
            for (int i = 0; i < entries.length(); i++) {
                JSONArray row = entries.getJSONArray(i);
                result.add(new Video(Uri.parse(row.getString(0)), row.getString(1), row.getString(2)));
            }
            if (!result.isEmpty() && !result.get(0).uri.toString().equals(last(state))) result.clear();
        } catch (JSONException error) {
            result.clear();
        }
        return result;
    }

    private static int index(List<Video> videos, String uri) {
        for (int i = 0; i < videos.size(); i++) {
            if (videos.get(i).uri.toString().equals(uri)) return i;
        }
        return -1;
    }

    private static Video suggestion(List<Video> videos, int index, boolean done) {
        if (index < 0) return null;
        Video current = videos.get(index);
        if (!done) return current;
        if (index + 1 >= videos.size()) return null;
        Video next = videos.get(index + 1);
        return next.folder.equals(current.folder) ? next : null;
    }

    public static boolean changed(Context context, List<Video> previous, List<Video> scanned) {
        SharedPreferences state = prefs(context);
        String uri = last(state);
        int found = index(scanned, uri);
        JSONArray entries = new JSONArray();
        if (found >= 0) {
            for (int i = found; i < Math.min(found + 2, scanned.size()); i++) {
                Video video = scanned.get(i);
                entries.put(new JSONArray().put(video.uri.toString()).put(video.name).put(video.folder));
            }
        }
        String saved = entries.toString();
        if (!saved.equals(state.getString("homePair", "[]"))) {
            state.edit().putString("homePair", saved).apply();
        }
        boolean done = state.getBoolean("done:" + uri, false);
        Video before = suggestion(previous, index(previous, uri), done);
        Video after = suggestion(scanned, found, done);
        if (before == null || after == null) return before != after;
        return !before.uri.equals(after.uri) || !before.name.equals(after.name)
                || !before.folder.equals(after.folder);
    }
}
