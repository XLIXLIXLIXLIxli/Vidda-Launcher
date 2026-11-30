package ru.vida.launcher;

import android.content.ContentUris;
import android.content.Context;
import android.content.SharedPreferences;
import android.database.Cursor;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.os.storage.StorageManager;
import android.os.storage.StorageVolume;
import android.provider.DocumentsContract;
import android.provider.MediaStore;
import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

final class UsbVideos {
    private static final Pattern VIDEO_EXTENSION = Pattern.compile(
            ".*\\.(mkv|mp4|m4v|webm|avi|mov|ts|mpg|mpeg|m2ts|wmv)$", Pattern.CASE_INSENSITIVE);
    static final class Video {
        final Uri uri;
        final String name;
        final String folder;

        Video(Uri uri, String name, String folder) {
            this.uri = uri;
            this.name = name;
            this.folder = folder;
        }
    }

    static List<Video> scan(Context context) {
        List<Video> videos = new ArrayList<>();
        SharedPreferences state = state(context);
        String selectedFolder = state.getString("folder", null);
        if (selectedFolder != null) {
            Uri tree = Uri.parse(selectedFolder);
            readFolder(context, tree, DocumentsContract.getTreeDocumentId(tree), "", videos);
        }
        if (Build.VERSION.SDK_INT >= 29) {
            for (String volume : MediaStore.getExternalVolumeNames(context)) {
                if ("external_primary".equals(volume)
                        || (selectedFolder != null && belongsTo(Uri.parse(selectedFolder), volume))) continue;
                Uri collection = MediaStore.Video.Media.getContentUri(volume);
                String[] columns = {"_id", "_display_name", "relative_path"};
                try (Cursor cursor = context.getContentResolver().query(collection, columns, null, null, null)) {
                    if (cursor == null) continue;
                    while (cursor.moveToNext()) {
                        String name = cursor.getString(1);
                        if (name == null) continue;
                        videos.add(new Video(ContentUris.withAppendedId(collection, cursor.getLong(0)),
                                name, volume + "/" + cursor.getString(2)));
                    }
                } catch (SecurityException | IllegalArgumentException ignored) {
                    // The volume can be ejected while it is being indexed.
                }
            }
        }
        if (Build.VERSION.SDK_INT >= 30 && Environment.isExternalStorageManager()) {
            StorageManager storage = context.getSystemService(StorageManager.class);
            if (storage != null) {
                for (StorageVolume volume : storage.getStorageVolumes()) {
                    File directory = volume.getDirectory();
                    if (!volume.isRemovable() || directory == null) continue;
                    String id = directory.getName();
                    if (videos.stream().noneMatch(video -> belongsTo(video.uri, id))) {
                        readDisk(directory, videos);
                    }
                }
            }
        }
        videos.sort((first, second) -> {
            int order = first.folder.compareToIgnoreCase(second.folder);
            if (order == 0) order = first.folder.compareTo(second.folder);
            return order == 0 ? compareNames(first.name, second.name) : order;
        });
        return videos;
    }

    private static void readDisk(File directory, List<Video> videos) {
        try {
            File root = directory.getCanonicalFile();
            String prefix = root.getPath() + File.separator;
            java.util.ArrayDeque<File> directories = new java.util.ArrayDeque<>();
            directories.add(root);
            while (!directories.isEmpty() && !Thread.currentThread().isInterrupted()) {
                File[] entries = directories.removeFirst().listFiles();
                if (entries == null) continue;
                for (File entry : entries) {
                    if (entry.isHidden()) continue;
                    File canonical = entry.getCanonicalFile();
                    if (!entry.equals(canonical) || !canonical.getPath().startsWith(prefix)) continue;
                    if (canonical.isDirectory()) {
                        if (!"Android".equals(canonical.getName())) directories.add(canonical);
                    } else if (canonical.isFile() && VIDEO_EXTENSION.matcher(canonical.getName()).matches()) {
                        videos.add(new Video(Uri.fromFile(canonical), canonical.getName(),
                                canonical.getParent()));
                    }
                }
            }
        } catch (IOException | SecurityException ignored) {
            // The user can eject a disk while its directory is being read.
        }
    }

    private static void readFolder(Context context, Uri tree, String root, String folder, List<Video> videos) {
        // Iterate rather than recursing on the Java stack for deeply nested disks.
        java.util.ArrayDeque<String[]> pending = new java.util.ArrayDeque<>();
        java.util.Set<String> visited = new java.util.HashSet<>();
        pending.add(new String[]{root, folder});
        String[] columns = {DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                DocumentsContract.Document.COLUMN_DISPLAY_NAME, DocumentsContract.Document.COLUMN_MIME_TYPE};
        while (!pending.isEmpty()) {
            String[] directory = pending.removeFirst();
            if (!visited.add(directory[0])) continue;
            Uri children = DocumentsContract.buildChildDocumentsUriUsingTree(tree, directory[0]);
            try (Cursor cursor = context.getContentResolver().query(children, columns, null, null, null)) {
                if (cursor == null) continue;
                while (cursor.moveToNext()) {
                    String id = cursor.getString(0);
                    String name = cursor.getString(1);
                    String mime = cursor.getString(2);
                    if (id == null || name == null) continue;
                    if (DocumentsContract.Document.MIME_TYPE_DIR.equals(mime)) {
                        pending.add(new String[]{id, directory[1] + name + "/"});
                    } else if ((mime != null && mime.startsWith("video/"))
                            || VIDEO_EXTENSION.matcher(name).matches()) {
                        videos.add(new Video(DocumentsContract.buildDocumentUriUsingTree(tree, id),
                                name, directory[1]));
                    }
                }
            } catch (SecurityException | IllegalArgumentException ignored) {
                // Stale folder grants and disconnected drives can be selected again.
            }
        }
    }

    static SharedPreferences state(Context context) {
        return context.getSharedPreferences("usb_videos", Context.MODE_PRIVATE);
    }

    static String folderKey(String volume) {
        return "usbFolder:" + volume.toLowerCase(Locale.ROOT);
    }

    static boolean isInFolder(Video video, String volume, String selected) {
        if (selected.isEmpty()) return true;
        String relative = video.folder;
        if ("file".equals(video.uri.getScheme())) {
            String[] segments = relative.split("/", 4);
            if (segments.length < 4 || !volume.equalsIgnoreCase(segments[2])) return false;
            relative = segments[3];
        } else if ("media".equals(video.uri.getAuthority())) {
            int separator = relative.indexOf('/');
            if (separator < 0) return false;
            relative = relative.substring(separator + 1);
        } else if (DocumentsContract.isTreeUri(video.uri)
                && "com.android.externalstorage.documents".equals(video.uri.getAuthority())) {
            String id = DocumentsContract.getDocumentId(video.uri);
            int separator = id.indexOf(':');
            int lastSlash = id.lastIndexOf('/');
            if (separator < 0 || lastSlash <= separator) return false;
            relative = id.substring(separator + 1, lastSlash);
        } else {
            return false;
        }
        return relative.equals(selected) || relative.startsWith(selected + "/");
    }

    static File[] folders(File root, File directory) {
        try {
            File canonicalRoot = root.getCanonicalFile();
            File canonicalDirectory = directory.getCanonicalFile();
            if (!isInside(canonicalRoot, canonicalDirectory)) return new File[0];
            File[] entries = canonicalDirectory.listFiles();
            if (entries == null) return new File[0];
            List<File> children = new ArrayList<>();
            for (File entry : entries) {
                if (entry.isDirectory() && !entry.isHidden() && !"Android".equals(entry.getName())
                        && entry.equals(entry.getCanonicalFile()) && isInside(canonicalRoot, entry)) {
                    children.add(entry);
                }
            }
            children.sort((first, second) -> compareNames(first.getName(), second.getName()));
            return children.toArray(new File[0]);
        } catch (IOException | SecurityException unavailable) {
            return new File[0];
        }
    }

    private static boolean isInside(File root, File directory) {
        return directory.equals(root) || directory.getPath().startsWith(root.getPath() + File.separator);
    }

    static boolean belongsTo(Uri uri, String volume) {
        if ("file".equals(uri.getScheme())) {
            List<String> segments = uri.getPathSegments();
            return segments.size() >= 2 && "storage".equals(segments.get(0))
                    && volume.equalsIgnoreCase(segments.get(1));
        }
        if ("media".equals(uri.getAuthority())) {
            List<String> segments = uri.getPathSegments();
            return !segments.isEmpty() && volume.equalsIgnoreCase(segments.get(0));
        }
        if (DocumentsContract.isTreeUri(uri)
                && "com.android.externalstorage.documents".equals(uri.getAuthority())) {
            String documentId = DocumentsContract.getTreeDocumentId(uri);
            int separator = documentId.indexOf(':');
            return separator >= 0 && volume.equalsIgnoreCase(documentId.substring(0, separator));
        }
        return false;
    }

    private static int compareNames(String first, String second) {
        if (first == null || second == null) return first == null ? (second == null ? 0 : 1) : -1;
        int left = 0;
        int right = 0;
        while (left < first.length() && right < second.length()) {
            char a = Character.toLowerCase(first.charAt(left));
            char b = Character.toLowerCase(second.charAt(right));
            if (a >= '0' && a <= '9' && b >= '0' && b <= '9') {
                int endLeft = left;
                int endRight = right;
                while (endLeft < first.length() && isDigit(first.charAt(endLeft))) endLeft++;
                while (endRight < second.length() && isDigit(second.charAt(endRight))) endRight++;
                while (left < endLeft - 1 && first.charAt(left) == '0') left++;
                while (right < endRight - 1 && second.charAt(right) == '0') right++;
                if (endLeft - left != endRight - right) return Integer.compare(endLeft - left, endRight - right);
                int digits = first.substring(left, endLeft).compareTo(second.substring(right, endRight));
                if (digits != 0) return digits;
                left = endLeft;
                right = endRight;
            } else {
                if (a != b) return Character.compare(a, b);
                left++;
                right++;
            }
        }
        int remaining = Integer.compare(first.length() - left, second.length() - right);
        return remaining == 0 ? first.compareTo(second) : remaining;
    }

    private static boolean isDigit(char value) {
        return value >= '0' && value <= '9';
    }

    private UsbVideos() {}
}
