package ru.vida.launcher;

import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.ResolveInfo;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;

public final class UsageOrder {
    private static final String DISK = "source:usb";
    // Scene models live on the UI thread. Titles can change between launches.
    private static final Map<Object,String> keys = new WeakHashMap<>();

    public static void app(Object card, ResolveInfo info) {
        keys.put(card, info.activityInfo.packageName);
    }

    public static void disk(Object card) {
        keys.put(card, DISK);
    }

    public static void file(Object tile, UsbVideos.Video video) {
        keys.put(tile, video.uri.toString());
    }

    private static SharedPreferences counts(Context context) {
        return context.getSharedPreferences("launch_counts", Context.MODE_PRIVATE);
    }

    private static void record(Context context, String... sources) {
        SharedPreferences prefs = counts(context);
        SharedPreferences.Editor edit = prefs.edit();
        for (String source : sources) {
            if (source != null) edit.putLong(source, prefs.getLong(source, 0) + 1);
        }
        edit.apply();
    }

    public static void launched(Context context, String key) {
        record(context, key);
    }

    public static void openedDisk(Context context) {
        launched(context, DISK);
    }

    public static void played(Context context, Intent intent) {
        record(context, DISK, intent.getDataString());
    }

    public static void sort(Context context, List<?> cards) {
        if (cards.size() < 2) return;
        SharedPreferences prefs = counts(context);
        Map<Object, Long> scores = new IdentityHashMap<>(cards.size());
        for (Object card : cards) {
            String key = keys.get(card);
            scores.put(card, key == null ? 0L : prefs.getLong(key, 0));
        }
        // Stable sort keeps the existing next/unfinished/new priority on ties.
        Collections.sort(cards, (a, b) -> Long.compare(scores.get(b), scores.get(a)));
    }
}
