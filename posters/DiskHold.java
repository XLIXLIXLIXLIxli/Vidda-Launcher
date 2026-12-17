package ru.vida.launcher;

import android.content.Context;
import android.net.Uri;
import android.os.Build;
import android.os.storage.StorageManager;
import android.os.storage.StorageVolume;
import android.view.View;

public final class DiskHold {
    public interface Library {
        void browseVolume(String volume);
    }

    public static void bind(View view, Runnable browse) {
        if (browse == null) return;
        view.setOnLongClickListener(button -> {
            browse.run();
            return true;
        });
    }

    // Resolve the volume only on long press, even when the card came from cache.
    public static Runnable forVideo(Context context, UsbVideos.Video video) {
        Uri uri = video.uri;
        return () -> ((Library) context).browseVolume(volume(context, uri));
    }

    private static String volume(Context context, Uri uri) {
        StorageManager manager = context.getSystemService(StorageManager.class);
        if (manager == null || Build.VERSION.SDK_INT < 24) return null;
        for (StorageVolume drive : manager.getStorageVolumes()) {
            if (!drive.isRemovable()) continue;
            String id = Build.VERSION.SDK_INT >= 30 ? drive.getMediaStoreVolumeName() : drive.getUuid();
            if (id != null && UsbVideos.belongsTo(uri, id)) return id;
        }
        return null;
    }
}
