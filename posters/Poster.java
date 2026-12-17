package ru.vida.launcher;

import android.graphics.*;
import android.graphics.drawable.*;
import android.view.*;
import android.widget.*;
import android.util.Log;
import org.json.*;
import okhttp3.*;
import java.io.*;
import java.net.*;
import java.util.*;
import java.util.concurrent.*;
import android.util.AtomicFile;
import android.util.LruCache;
import static java.nio.charset.StandardCharsets.UTF_8;

public final class Poster {
    private static final Map<Object,String> folders = new WeakHashMap<>();
    // 1280×720 and 500×281 in ARGB_8888 fit together in 4.5 MiB.
    private static final LruCache<String, Bitmap> images = new LruCache<String, Bitmap>(4608) {
        @Override protected int sizeOf(String key, Bitmap image) {
            return (image.getAllocationByteCount() + 1023) / 1024;
        }
    };
    private static final ExecutorService worker = Executors.newSingleThreadExecutor();
    private static final long MAX_AGE = TimeUnit.DAYS.toMillis(7);
    private static final LruCache<String, Metadata> metadata = new LruCache<>(16);

    private static final class Metadata {
        final JSONObject data;
        final long savedAt;

        Metadata(JSONObject data, long savedAt) {
            this.data = data;
            this.savedAt = savedAt;
        }

        boolean fresh() {
            long age = System.currentTimeMillis() - savedAt;
            return age >= 0 && age < MAX_AGE;
        }
    }

    public static void register(Object card, String folder) {
        folders.put(card, folder);
    }

    public static String tileTitle(String file) {
        return VideoName.tileTitle(file);
    }

    public static void bind(LinearLayout view, Object card) {
        if (!folders.containsKey(card)) return;
        load(view, view.getContentDescription().toString(), folders.get(card), null);
    }

    static void load(LinearLayout view, String fileName, String folder, MorningArt.Info morning) {
        VideoName video = new VideoName(fileName, folder);
        if (!video.searchable()) return;
        String info = video.detail();
        if (morning != null) morning.show(video.title, info, video.year);
        File cache = view.getContext().getCacheDir();
        File token = new File(view.getContext().getNoBackupFilesDir(), "tmdb");
        worker.execute(() -> {
            try {
                JSONObject result = findMetadata(cache, token, video, !info.isEmpty());
                if (result == null) return;
                String size = morning != null && result.optBoolean("wide", true) ? "w1280" : "w500";
                Bitmap image = artwork(cache, size, result.getString("image"));
                String name = result.getString("title");
                view.post(() -> {
                    if (morning == null) draw(view, image, name, info);
                    else morning.apply(image, result, info);
                });
            } catch (IOException | JSONException error) {
                Log.w("VidaPoster", error.getClass().getSimpleName());
            }
        });
    }

    private static JSONObject findMetadata(File cache, File token, VideoName video, boolean series)
            throws IOException, JSONException {
        String key = video.title + "|" + video.year + "|" + series;
        Metadata entry = metadata.get(key);
        if (entry != null && entry.fresh()) return entry.data;

        File file = new File(cache, "tmdb-v2-" + UUID.nameUUIDFromBytes(key.getBytes(UTF_8)));
        if (file.isFile()) {
            try {
                entry = new Metadata(new JSONObject(read(file)), file.lastModified());
                if (entry.fresh() && entry.data.has("image") && entry.data.has("title")) {
                    metadata.put(key, entry);
                    return entry.data;
                }
            } catch (IOException | JSONException ignored) {
                // Rebuild a missing or incomplete cache entry from TMDB.
            }
        }
        JSONObject result = lookup(video.title, video.year, series, read(token).trim());
        if (result != null) {
            metadata.put(key, new Metadata(result, System.currentTimeMillis()));
            save(file, result.toString().getBytes(UTF_8));
        }
        return result;
    }

    private static Bitmap artwork(File cache, String size, String path) throws IOException {
        String key = size + path;
        Bitmap bitmap = images.get(key);
        if (bitmap != null) return bitmap;
        if (!path.matches("/[a-zA-Z0-9._-]+")) throw new IOException("Invalid artwork path");
        File file = new File(cache, "tmdb-" + size + "-" + path.substring(1));
        if (file.isFile()) bitmap = BitmapFactory.decodeFile(file.getPath());
        if (bitmap == null) {
            byte[] data = fetch("https://image.tmdb.org/t/p/" + key, null);
            bitmap = BitmapFactory.decodeByteArray(data, 0, data.length);
            if (bitmap == null) throw new IOException("Invalid image");
            save(file, data);
        }
        images.put(key, bitmap);
        return bitmap;
    }

    private static void save(File file, byte[] data) {
        AtomicFile target = new AtomicFile(file);
        FileOutputStream stream = null;
        try {
            stream = target.startWrite();
            stream.write(data);
            target.finishWrite(stream);
        } catch (IOException error) {
            target.failWrite(stream);
            Log.w("VidaPoster", "Unable to cache artwork or metadata");
        }
    }

    private static String normalized(String s) {
        return s.toLowerCase(Locale.ROOT).replace('ё','е').replaceAll("[^\\p{L}\\p{N}]+"," ").trim();
    }

    private static JSONObject lookup(String query, String yearHint, boolean series, String key) throws IOException, JSONException {
        String url = "https://api.themoviedb.org/3/search/" + (series ? "tv" : "multi")
                + "?language=ru-RU&include_adult=false&query=" + URLEncoder.encode(query,"UTF-8");
        if (key.matches("[a-fA-F0-9]{32}")) { url += "&api_key=" + key; key = null; }
        JSONArray results = new JSONObject(new String(fetch(url,key),"UTF-8")).getJSONArray("results");
        String wanted = normalized(query);
        double best = 0.72;
        JSONObject chosen = null;
        for (int i=0; i<results.length(); i++) {
            JSONObject item = results.getJSONObject(i);
            boolean tv = series || "tv".equals(item.optString("media_type"));
            String field = tv ? "name" : "title";
            String title = item.optString(field,"");
            String image = item.optString("backdrop_path","");
            if (!image.startsWith("/")) image = item.optString("poster_path","");
            if (!image.startsWith("/") || title.isEmpty()) continue;
            String date = item.optString(tv ? "first_air_date" : "release_date","");
            if (!yearHint.isEmpty() && !date.startsWith(yearHint)) continue;
            for (String alternative : new String[]{title,item.optString("original_"+field,"")}) {
                String candidate = normalized(alternative);
                String shorter = candidate.length() < wanted.length() ? candidate : wanted;
                String longer = candidate.length() < wanted.length() ? wanted : candidate;
                if (!candidate.equals(wanted) && (shorter.length()<5 || !(" "+longer+" ").contains(" "+shorter+" "))) continue;
                double score = (double)shorter.length()/longer.length();
                if (score > best) {
                    chosen = new JSONObject().put("title",title).put("image",image)
                            .put("wide", item.optString("backdrop_path","").startsWith("/"))
                            .put("year", date.length() >= 4 ? date.substring(0,4) : "")
                            .put("overview", item.optString("overview",""));
                    best = score;
                }
            }
        }
        return chosen;
    }

    private static byte[] fetch(String url, String key) throws IOException {
        Request.Builder request = new Request.Builder().url(url);
        if (key != null) request.header("Authorization","Bearer " + key);
        try (Response response = Network.client.newCall(request.build()).execute()) {
            if (!response.isSuccessful()) throw new IOException("HTTP " + response.code());
            return bytes(response.body().byteStream());
        }
    }

    private static final class Network {
        static final OkHttpClient client = new OkHttpClient.Builder()
            .followRedirects(false).connectTimeout(5,TimeUnit.SECONDS)
            .readTimeout(8,TimeUnit.SECONDS).callTimeout(16,TimeUnit.SECONDS)
            .dns(Poster::resolve).build();
    }

    private static List<InetAddress> resolve(String host) throws UnknownHostException {
        if (!host.equals("api.themoviedb.org") && !host.equals("image.tmdb.org"))
            return Dns.SYSTEM.lookup(host);
        List<InetAddress> addresses = new ArrayList<>();
        try {
            for (InetAddress address : Dns.SYSTEM.lookup(host)) {
                if (!address.isLoopbackAddress() && !address.isAnyLocalAddress()) addresses.add(address);
            }
        } catch (UnknownHostException ignored) {}
        if (!addresses.isEmpty()) return addresses;
        try {
            URL url = new URL("https://dns.google/resolve?edns_client_subnet=0.0.0.0%2F0&type=A&name=" + host);
            HttpURLConnection dns = (HttpURLConnection)url.openConnection();
            dns.setConnectTimeout(4000);
            dns.setReadTimeout(4000);
            try (InputStream in = dns.getInputStream()) {
                JSONArray answers = new JSONObject(new String(bytes(in),"UTF-8")).getJSONArray("Answer");
                for (int i=0; i<answers.length(); i++) {
                    JSONObject answer = answers.getJSONObject(i);
                    String ip = answer.getString("data");
                    if (answer.getInt("type") == 1 && ip.matches("[0-9.]+")) {
                        InetAddress result = InetAddress.getByName(ip);
                        if (!result.isLoopbackAddress() && !result.isAnyLocalAddress()) addresses.add(result);
                    }
                }
            } finally { dns.disconnect(); }
        } catch (Exception e) { throw new UnknownHostException(host); }
        if (addresses.isEmpty()) throw new UnknownHostException(host);
        return addresses;
    }

    private static byte[] bytes(InputStream in) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] block = new byte[8192];
        int count;
        while ((count=in.read(block)) != -1) {
            if (out.size()+count > 4194304) throw new IOException();
            out.write(block,0,count);
        }
        return out.toByteArray();
    }

    private static String read(File file) throws IOException {
        try (InputStream in = new FileInputStream(file)) { return new String(bytes(in),"UTF-8"); }
    }

    private static void draw(LinearLayout view, Bitmap image, String title, String info) {
        if (view.getWidth()==0 || view.getHeight()==0) {
            view.addOnLayoutChangeListener(new View.OnLayoutChangeListener() {
                public void onLayoutChange(View v, int l, int t, int r, int b, int ol, int ot, int or, int ob) {
                    if (r <= l || b <= t) return;
                    v.removeOnLayoutChangeListener(this);
                    draw(view, image, title, info);
                }
            });
            return;
        }
        float radius = view.getWidth() * 22f / 185f;
        if (android.os.Build.VERSION.SDK_INT >= 24 && view.getBackground() instanceof GradientDrawable) {
            radius = ((GradientDrawable) view.getBackground()).getCornerRadius();
        }
        int width = view.getWidth(), height = view.getHeight();
        float scale = Math.max((float)width/image.getWidth(),(float)height/image.getHeight());
        BitmapShader shader = new BitmapShader(image,Shader.TileMode.CLAMP,Shader.TileMode.CLAMP);
        Matrix matrix = new Matrix();
        matrix.setScale(scale,scale);
        matrix.postTranslate((width-image.getWidth()*scale)/2,(height-image.getHeight()*scale)/2);
        shader.setLocalMatrix(matrix);
        // Round only the artwork so the focus ring can extend outside the card.
        float[] corners = new float[8];
        Arrays.fill(corners, radius);
        ShapeDrawable background = new ShapeDrawable(
                new android.graphics.drawable.shapes.RoundRectShape(corners, null, null));
        background.getPaint().setShader(shader);
        GradientDrawable shade = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{0x660d0820,0x880d0820,0xe60d0820});
        shade.setCornerRadius(radius);
        view.setBackground(new LayerDrawable(new Drawable[]{background,shade}));
        TextView label = (TextView)view.getChildAt(1);
        label.setText(title);
        label.setShadowLayer(5,0,1,Color.BLACK);
        if (!info.isEmpty()) {
            TextView subtitle = (TextView)view.getChildAt(2);
            subtitle.setText(info + "\n" + subtitle.getText());
        }
        Log.i("VidaPoster","Artwork applied");
    }
}
