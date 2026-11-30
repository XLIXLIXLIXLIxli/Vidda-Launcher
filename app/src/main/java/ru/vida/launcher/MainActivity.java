package ru.vida.launcher;

import android.app.Activity;
import android.app.AlertDialog;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.net.Uri;
import android.media.tv.TvContract;
import android.media.tv.TvInputInfo;
import android.media.tv.TvInputManager;
import android.os.storage.StorageManager;
import android.os.storage.StorageVolume;
import java.io.*;
import android.app.role.RoleManager;
import android.content.*;
import android.content.pm.*;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.os.*;
import android.provider.Settings;
import android.view.*;
import android.widget.*;
import java.text.Collator;
import java.util.*;

public final class MainActivity extends Activity {
    private final List<ResolveInfo> apps = new ArrayList<>();
    private TextView sceneDate;
    private Ui ui;
    private SceneView sceneView;
    private VideoBackground video;
    private View overlay;
    private ScrollView pageScroll;
    private FrameLayout scenePage;
    private View sceneFocus;
    private Scene currentScene;
    private Scene sceneOverride;
    private long overrideUntil;
    private List<UsbVideos.Video> usbVideos = Collections.emptyList();
    private boolean darkTheme;
    private final Handler dateHandler = new Handler(Looper.getMainLooper());
    private final Runnable updateDate = new Runnable() {
        @Override public void run() {
            if (pickScene() != currentScene) renderScene();
            else SceneView.updateDate(sceneDate);
            dateHandler.postDelayed(this, 30000);
        }
    };
    private GridLayout grid;
    private SharedPreferences preferences;
    private ImageView wallpaper;
    private FrameLayout surface;
    private final Set<String> hidden = new HashSet<>();
    private final List<String> order = new ArrayList<>();
    private int tileSize;
    private static final int PICK_BACKGROUND = 20;
    private static final int PICK_USB_FOLDER = 21;
    private static final int READ_USB_VIDEOS = 22;
    private static final int READ_UNINDEXED_USB = 23;
    private final java.util.concurrent.ExecutorService usbScanner =
            java.util.concurrent.Executors.newSingleThreadExecutor();
    private TvInputManager tvInputs;
    private String usbLibraryVolume;
    private int usbScanGeneration;
    private boolean showUsbLibraryAfterScan;
    private final BroadcastReceiver storageEvents = new BroadcastReceiver() {
        @Override public void onReceive(Context context, Intent intent) {
            if (currentScene == Scene.DAY) renderScene();
            scanUsbVideos(false);
        }
    };
    private final TvInputManager.TvInputCallback inputEvents = new TvInputManager.TvInputCallback() {
        @Override public void onInputAdded(String inputId) {}
        @Override public void onInputRemoved(String inputId) {}
        @Override public void onInputUpdated(String inputId) {}
        @Override public void onInputStateChanged(String inputId, int state) {}
    };
    private static final String HISENSE_INPUT_PACKAGE = "com.hisense.tv.tiletransition";
    private static final String HISENSE_SWITCH_INPUT = "com.jamdeo.tv.policy.SILO_SWITCH_EVENT";
    private static final int HISENSE_HDMI_1 = 1281;
    private static final int HISENSE_HDMI_4 = 1284;
    private String selectedPackage;
    private final int background = Color.rgb(20, 23, 28);
    private int accent;

    @Override public void onCreate(Bundle state) {
        preferences = getPreferences(0);
        darkTheme = shouldUseDarkTheme();
        setTheme(darkTheme ? R.style.AppTheme : R.style.LightTheme);
        super.onCreate(state);
        accent = Ui.LAVENDER;
        hidden.addAll(preferences.getStringSet("hidden", Collections.emptySet()));
        String savedOrder = preferences.getString("order", "");
        if (!savedOrder.isEmpty()) order.addAll(Arrays.asList(savedOrder.split(",")));
        tileSize = preferences.getInt("tileSize", 0);
        selectedPackage = preferences.getString("selected", null);
        getWindow().getDecorView().setSystemUiVisibility(
                View.SYSTEM_UI_FLAG_FULLSCREEN | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY);
        ui = new Ui(this);
        sceneView = new SceneView(this, ui, new SceneView.Host() {
            @Override public void openHdmi() { MainActivity.this.openHdmi(); }
            @Override public void openAllApps() { showAllApps(); }
            @Override public void openSettings() { showSettings(); }
        });
        surface = new FrameLayout(this);
        surface.setBackgroundColor(Ui.NIGHT);
        video = new VideoBackground(this, R.raw.snow_night);
        surface.addView(video, new FrameLayout.LayoutParams(-1, -1));
        wallpaper = new ImageView(this);
        wallpaper.setScaleType(ImageView.ScaleType.CENTER_CROP);
        surface.addView(wallpaper, new FrameLayout.LayoutParams(-1, -1));
        overlay = new View(this);
        surface.addView(overlay, new FrameLayout.LayoutParams(-1, -1));

        int screenHeight = getResources().getDisplayMetrics().heightPixels;
        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        scenePage = new FrameLayout(this);
        scenePage.setClipChildren(false);
        page.addView(scenePage, new LinearLayout.LayoutParams(-1, screenHeight));
        LinearLayout appsSection = new LinearLayout(this);
        appsSection.setOrientation(LinearLayout.VERTICAL);
        appsSection.setBackgroundColor(0xCC0C0820);
        appsSection.setPadding(ui.px(56), ui.px(40), ui.px(56), ui.px(48));
        LinearLayout appsHeader = new LinearLayout(this);
        appsHeader.setGravity(Gravity.CENTER_VERTICAL);
        appsHeader.addView(ui.line("Все приложения", 28, Ui.EXTRABOLD, Ui.INK),
                new LinearLayout.LayoutParams(0, -2, 1));
        ImageView up = new ImageView(this);
        up.setImageResource(R.drawable.ic_arrow_up);
        up.setColorFilter(Ui.MUTED);
        appsHeader.addView(up, new LinearLayout.LayoutParams(ui.px(24), ui.px(24)));
        appsHeader.addView(ui.line("на первом ряду — назад к сцене", 15, Ui.REGULAR, Ui.MUTED));
        appsSection.addView(appsHeader);
        grid = new GridLayout(this);
        grid.setPadding(0, ui.px(24), 0, 0);
        grid.setClipChildren(false);
        appsSection.addView(grid, new LinearLayout.LayoutParams(-1, -2));
        page.addView(appsSection, new LinearLayout.LayoutParams(-1, -2));
        page.setMinimumHeight(screenHeight);
        pageScroll = new ScrollView(this);
        pageScroll.setVerticalScrollBarEnabled(false);
        pageScroll.setFillViewport(true);
        pageScroll.addView(page, new ScrollView.LayoutParams(-1, -2));
        surface.addView(pageScroll, new FrameLayout.LayoutParams(-1, -1));
        pageScroll.getViewTreeObserver().addOnGlobalFocusChangeListener((before, now) -> {
            // Run after ScrollView has scrolled the focused card into view, so the scene shows whole.
            if (now != null && isInside(now, scenePage)) pageScroll.post(() -> pageScroll.smoothScrollTo(0, 0));
        });
        tvInputs = getSystemService(TvInputManager.class);
        applyBackground();
        setContentView(surface);

        if (!preferences.getBoolean("homePromptSeen", false) && !isHome()) {
            new AlertDialog.Builder(this)
                    .setTitle("Сделать домашним экраном?")
                    .setMessage("Выберите Vida Launcher, чтобы открывать его кнопкой Home на пульте.")
                    .setPositiveButton("Настроить", (dialog, which) -> chooseHome())
                    .setNegativeButton("Позже", null)
                    .setOnDismissListener(dialog ->
                            preferences.edit().putBoolean("homePromptSeen", true).apply())
                    .show();
        }
    }

    @Override protected void onResume() {
        super.onResume();
        dateHandler.removeCallbacks(updateDate);
        updateDate.run();
        refreshApps();
        renderScene();
        focusScene();
        scanUsbVideos(false);
        if (preferences.getInt("backgroundMode", 0) == 0) video.play();
    }

    @Override protected void onStart() {
        super.onStart();
        IntentFilter filter = new IntentFilter(Intent.ACTION_MEDIA_MOUNTED);
        filter.addAction(Intent.ACTION_MEDIA_UNMOUNTED);
        filter.addAction(Intent.ACTION_MEDIA_EJECT);
        filter.addAction(Intent.ACTION_MEDIA_REMOVED);
        filter.addDataScheme("file");
        if (Build.VERSION.SDK_INT >= 33) registerReceiver(storageEvents, filter, Context.RECEIVER_NOT_EXPORTED);
        else registerReceiver(storageEvents, filter);
        if (tvInputs != null) tvInputs.registerCallback(inputEvents, dateHandler);
    }

    @Override protected void onStop() {
        video.release();
        unregisterReceiver(storageEvents);
        if (tvInputs != null) tvInputs.unregisterCallback(inputEvents);
        super.onStop();
    }

    /** HDMI button of the top bar: the only input switches at once, several open a chooser. */
    private void openHdmi() {
        List<TvInputInfo> inputs = new ArrayList<>();
        if (tvInputs != null) {
            for (TvInputInfo input : tvInputs.getTvInputList()) {
                if (input.isPassthroughInput() && tvInputs.getInputState(input.getId())
                        != TvInputManager.INPUT_STATE_DISCONNECTED) inputs.add(input);
            }
        }
        if (inputs.isEmpty()) {
            if (hasHisenseDirectInput()) openHisenseHdmi();
            else showInputsUnavailable();
            return;
        }
        if (inputs.size() == 1) {
            openTvInput(inputs.get(0));
            return;
        }
        String[] labels = new String[inputs.size()];
        for (int i = 0; i < inputs.size(); i++) {
            TvInputInfo input = inputs.get(i);
            CharSequence label = input.loadCustomLabel(this);
            if (label == null || label.length() == 0) label = input.loadLabel(this);
            if (label == null || label.length() == 0) label = input.getType() == TvInputInfo.TYPE_HDMI ? "HDMI" : "Видеовход";
            labels[i] = label.toString();
        }
        new AlertDialog.Builder(this).setTitle("Источник")
                .setItems(labels, (dialog, which) -> openTvInput(inputs.get(which))).show();
    }

    private Intent hisenseInputIntent() {
        return new Intent(HISENSE_SWITCH_INPUT).setPackage(HISENSE_INPUT_PACKAGE);
    }

    private boolean hasHisenseDirectInput() {
        for (ResolveInfo resolved : getPackageManager().queryBroadcastReceivers(hisenseInputIntent(), 0)) {
            ActivityInfo receiver = resolved.activityInfo;
            if (receiver != null && receiver.exported && (receiver.permission == null
                    || checkSelfPermission(receiver.permission) == PackageManager.PERMISSION_GRANTED)) return true;
        }
        return false;
    }

    private void openHisenseHdmi() {
        new Thread(() -> {
            int input = preferences.getInt("lastHdmi", HISENSE_HDMI_1);
            try {
                java.lang.Process helper = new ProcessBuilder("/system/bin/getprop", "persist.sys.last_source").start();
                try (BufferedReader output = new BufferedReader(new InputStreamReader(helper.getInputStream()))) {
                    String value = output.readLine();
                    if (value != null) {
                        int last = Integer.parseInt(value.trim());
                        if (last >= HISENSE_HDMI_1 && last <= HISENSE_HDMI_4) input = last;
                    }
                } finally {
                    helper.destroy();
                }
            } catch (IOException | NumberFormatException ignored) {
                // Other firmware builds may hide this property from apps.
            }
            int target = input;
            runOnUiThread(() -> {
                if (isDestroyed() || isFinishing()) return;
                try {
                    sendOrderedBroadcast(hisenseInputIntent()
                            .addFlags(Intent.FLAG_RECEIVER_FOREGROUND)
                            .putExtra("silo_input_src_id", target), null);
                    preferences.edit().putInt("lastHdmi", target).apply();
                } catch (SecurityException unavailable) {
                    showInputsUnavailable();
                }
            });
        }, "vidaa-hdmi").start();
    }

    private void openTvInput(TvInputInfo input) {
        Intent intent = new Intent(Intent.ACTION_VIEW, TvContract.buildChannelUriForPassthroughInput(input.getId()));
        try {
            startActivity(intent);
        } catch (ActivityNotFoundException | SecurityException unavailable) {
            if (input.getType() == TvInputInfo.TYPE_HDMI && hasHisenseDirectInput()) openHisenseHdmi();
            else showInputsUnavailable();
        }
    }

    private void showInputsUnavailable() {
        Toast.makeText(this, "Откройте меню источников кнопкой Input на пульте", Toast.LENGTH_LONG).show();
    }

    private String usbPermission() {
        return Build.VERSION.SDK_INT >= 33 ? android.Manifest.permission.READ_MEDIA_VIDEO
                : android.Manifest.permission.READ_EXTERNAL_STORAGE;
    }

    private void openUsbLibrary(String volume) {
        usbLibraryVolume = volume;
        String folder = UsbVideos.state(this).getString("folder", null);
        if (Build.VERSION.SDK_INT >= 29
                && (folder == null || (volume != null && !UsbVideos.belongsTo(Uri.parse(folder), volume)))
                && checkSelfPermission(usbPermission()) != PackageManager.PERMISSION_GRANTED) {
            new AlertDialog.Builder(this).setTitle("Видео с USB")
                    .setItems(new String[]{"Найти видео на диске", "Выбрать папку"}, (dialog, which) -> {
                        if (which == 0) requestPermissions(new String[]{usbPermission()}, READ_USB_VIDEOS);
                        else pickUsbFolder();
                    }).show();
        } else {
            scanUsbVideos(true);
        }
    }

    @Override public void onRequestPermissionsResult(int request, String[] permissions, int[] results) {
        super.onRequestPermissionsResult(request, permissions, results);
        if (request != READ_USB_VIDEOS) return;
        if (results.length > 0 && results[0] == PackageManager.PERMISSION_GRANTED) {
            scanUsbVideos(true);
        } else {
            new AlertDialog.Builder(this).setMessage("Можно открыть видео, выбрав папку на диске.")
                    .setPositiveButton("Выбрать папку", (dialog, which) -> pickUsbFolder())
                    .setNegativeButton("Закрыть", null).show();
        }
    }

    private void pickUsbFolder() {
        if (Build.VERSION.SDK_INT >= 30 && Environment.isExternalStorageManager()) {
            StorageManager storage = getSystemService(StorageManager.class);
            List<File> roots = new ArrayList<>();
            List<String> labels = new ArrayList<>();
            if (storage != null) {
                for (StorageVolume volume : storage.getStorageVolumes()) {
                    File root = volume.getDirectory();
                    if (!volume.isRemovable() || root == null) continue;
                    String id = volume.getMediaStoreVolumeName();
                    if (usbLibraryVolume != null && (usbLibraryVolume.equalsIgnoreCase(root.getName())
                            || usbLibraryVolume.equalsIgnoreCase(id))) {
                        browseUsbFolder(root, root, volume.getDescription(this));
                        return;
                    }
                    roots.add(root);
                    labels.add(volume.getDescription(this));
                }
            }
            if (roots.size() == 1) {
                browseUsbFolder(roots.get(0), roots.get(0), labels.get(0));
                return;
            }
            if (!roots.isEmpty()) {
                new AlertDialog.Builder(this).setTitle("Выбрать диск")
                        .setItems(labels.toArray(new String[0]), (dialog, index) ->
                                browseUsbFolder(roots.get(index), roots.get(index), labels.get(index)))
                        .setNegativeButton("Закрыть", null).show();
                return;
            }
        }
        Intent picker = new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE)
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);
        try {
            startActivityForResult(picker, PICK_USB_FOLDER);
        } catch (ActivityNotFoundException | SecurityException unavailable) {
            if (Build.VERSION.SDK_INT >= 30 && !Environment.isExternalStorageManager()) {
                requestUnindexedUsbAccess();
            } else {
                Toast.makeText(this, "Подключите USB-диск и повторите выбор папки", Toast.LENGTH_LONG).show();
            }
        }
    }

    private void browseUsbFolder(File root, File directory, String diskName) {
        usbScanner.execute(() -> {
            File[] children = UsbVideos.folders(root, directory);
            runOnUiThread(() -> {
                if (isFinishing() || isDestroyed()) return;
                boolean atRoot = directory.equals(root);
                String relative = atRoot ? "" : directory.getPath().substring(root.getPath().length() + 1);
                String[] labels = new String[children.length];
                for (int i = 0; i < children.length; i++) labels[i] = children[i].getName();
                AlertDialog.Builder dialog = new AlertDialog.Builder(this)
                        .setTitle(atRoot ? diskName : diskName + " / " + relative)
                        .setPositiveButton("Выбрать эту папку", (d, which) -> {
                            usbLibraryVolume = root.getName();
                            UsbVideos.state(this).edit()
                                    .putString(UsbVideos.folderKey(usbLibraryVolume), relative).apply();
                            scanUsbVideos(true);
                        })
                        .setNegativeButton("Закрыть", null);
                if (children.length == 0) dialog.setMessage("Подпапок нет");
                else dialog.setItems(labels, (d, index) -> browseUsbFolder(root, children[index], diskName));
                if (!atRoot) dialog.setNeutralButton("Выше",
                        (d, which) -> browseUsbFolder(root, directory.getParentFile(), diskName));
                dialog.show();
            });
        });
    }

    private void scanUsbVideos(boolean showLibrary) {
        showUsbLibraryAfterScan |= showLibrary;
        int generation = ++usbScanGeneration;
        usbScanner.execute(() -> {
            List<UsbVideos.Video> videos;
            try { videos = UsbVideos.scan(this); }
            catch (RuntimeException unavailable) { videos = Collections.emptyList(); }
            List<UsbVideos.Video> result = videos;
            runOnUiThread(() -> {
                if (isFinishing() || isDestroyed() || generation != usbScanGeneration) return;
                updateUsbSuggestion(result);
                if (showUsbLibraryAfterScan) {
                    showUsbLibraryAfterScan = false;
                    List<UsbVideos.Video> selected = result;
                    if (usbLibraryVolume != null) {
                        selected = new ArrayList<>();
                        String folder = UsbVideos.state(this).getString(UsbVideos.folderKey(usbLibraryVolume), "");
                        for (UsbVideos.Video video : result) {
                            if (UsbVideos.belongsTo(video.uri, usbLibraryVolume)
                                    && UsbVideos.isInFolder(video, usbLibraryVolume, folder)) selected.add(video);
                        }
                    }
                    showUsbVideos(selected);
                }
            });
        });
    }

    private void updateUsbSuggestion(List<UsbVideos.Video> videos) {
        usbVideos = videos;
        if (currentScene == Scene.MORNING || pickScene() != currentScene) renderScene();
    }

    // ---- Scenes ----

    private Scene pickScene() {
        if (sceneOverride != null && System.currentTimeMillis() < overrideUntil) return sceneOverride;
        sceneOverride = null;
        Scene scene = Scene.scheduled(preferences);
        return scene == Scene.MORNING && morning() == null ? Scene.DAY : scene;
    }

    private void renderScene() {
        if (scenePage == null) return;
        boolean hadFocus = sceneFocus == null || isInside(getCurrentFocus(), scenePage);
        currentScene = pickScene();
        SceneView.Page page;
        if (currentScene == Scene.MORNING) {
            page = sceneView.morning(morning());
        } else if (currentScene == Scene.DAY) {
            page = sceneView.day(dayCards());
        } else {
            AnimeProgress anime = AnimeProgress.read(this);
            page = sceneView.evening(eveningCards(anime), anime == null);
        }
        scenePage.removeAllViews();
        scenePage.addView(page.root, new FrameLayout.LayoutParams(-1, -1));
        overlay.setBackground(sceneView.overlay(currentScene));
        sceneDate = page.date;
        sceneFocus = page.focus;
        if (hadFocus && sceneFocus != null) focusScene();
        limitEveningVolume();
    }

    private void focusScene() {
        if (sceneFocus == null) return;
        sceneFocus.requestFocus();
        pageScroll.scrollTo(0, 0);
    }

    private void showAllApps() {
        if (grid.getChildCount() == 0) return;
        grid.getChildAt(0).requestFocus();
        pageScroll.smoothScrollTo(0, scenePage.getHeight());
    }

    /** Menu on the remote switches the scene by hand until the next scheduled change. */
    private void switchScene() {
        List<Scene> available = new ArrayList<>(Arrays.asList(Scene.EVENING, Scene.MORNING, Scene.DAY));
        if (morning() == null) available.remove(Scene.MORNING);
        int index = available.indexOf(currentScene);
        Scene next = available.get((index + 1) % available.size());
        sceneOverride = next == Scene.scheduled(preferences) ? null : next;
        overrideUntil = Scene.nextBoundary(preferences, System.currentTimeMillis());
        renderScene();
        focusScene();
        Toast.makeText(this, "Сцена: " + next.title, Toast.LENGTH_SHORT).show();
    }

    @Override public boolean onKeyDown(int keyCode, KeyEvent event) {
        if (keyCode == KeyEvent.KEYCODE_MENU) {
            switchScene();
            return true;
        }
        return super.onKeyDown(keyCode, event);
    }

    private static boolean isInside(View view, View parent) {
        while (view != null) {
            if (view == parent) return true;
            ViewParent next = view.getParent();
            view = next instanceof View ? (View) next : null;
        }
        return false;
    }

    private static final String[][] SHORTCUTS = {
            {"youtube", "com.google.android.youtube.tv,com.google.android.youtube,com.liskovsoft.smarttubetv.beta,com.liskovsoft.smarttubetv",
                    "youtube,smarttube"},
            {"kinopoisk", "ru.kinopoisk.tv,ru.kinopoisk", "кинопоиск,kinopoisk"},
            {"zona", "ru.zona.tv,ru.zona.app,ru.zona", "зона,zona"},
    };

    /** Finds an installed app by package first, then by its visible name. */
    private ResolveInfo findApp(String packages, String names) {
        List<ResolveInfo> all = new ArrayList<>();
        for (String category : new String[]{Intent.CATEGORY_LEANBACK_LAUNCHER, Intent.CATEGORY_LAUNCHER}) {
            all.addAll(getPackageManager().queryIntentActivities(
                    new Intent(Intent.ACTION_MAIN).addCategory(category), 0));
        }
        for (String name : packages.split(",")) {
            for (ResolveInfo info : all) if (info.activityInfo.packageName.equals(name)) return info;
        }
        for (String name : names.split(",")) {
            for (ResolveInfo info : all) {
                if (info.loadLabel(getPackageManager()).toString().toLowerCase(new Locale("ru")).contains(name)) return info;
            }
        }
        return null;
    }

    private SceneView.Card shortcut(String id, String subtitle) {
        for (String[] entry : SHORTCUTS) {
            if (!entry[0].equals(id)) continue;
            ResolveInfo app = findApp(entry[1], entry[2]);
            if (app == null) return null;
            return new SceneView.Card(app.loadIcon(getPackageManager()), "Начать",
                    app.loadLabel(getPackageManager()).toString(), subtitle, () -> launch(app));
        }
        return null;
    }

    private List<SceneView.Card> eveningCards(AnimeProgress anime) {
        List<SceneView.Card> cards = new ArrayList<>();
        ResolveInfo animeApp = findApp(AnimeProgress.PACKAGE, "vida anime");
        if (animeApp != null) {
            android.graphics.drawable.Drawable icon = animeApp.loadIcon(getPackageManager());
            cards.add(anime != null
                    ? new SceneView.Card(icon, "Продолжить", anime.title,
                            "Аниме · Сезон " + anime.season + " · Серия " + anime.episode, () -> launch(animeApp))
                    : new SceneView.Card(icon, "Начать", "One Piece", "Открыть с первой серии", () -> launch(animeApp)));
        }
        addCard(cards, shortcut("youtube", "Подписки и «Смотреть позже»"));
        addCard(cards, shortcut("kinopoisk", "Новинки и подборки на вечер"));
        addCard(cards, shortcut("zona", "Фильмы и сериалы"));
        return cards;
    }

    private List<SceneView.Card> dayCards() {
        List<SceneView.Card> cards = new ArrayList<>();
        addCard(cards, shortcut("zona", "Фильмы и сериалы"));
        addCard(cards, shortcut("kinopoisk", "Новинки и подборки"));
        String[] disk = firstDisk();
        if (disk != null) {
            cards.add(new SceneView.Card(null, "Открыть", "Диск", "«" + disk[1] + "» — все файлы и папки",
                    () -> openUsbLibrary(disk[0])));
        }
        addCard(cards, shortcut("youtube", "Подписки и «Смотреть позже»"));
        return cards;
    }

    private static void addCard(List<SceneView.Card> cards, SceneView.Card card) {
        if (card != null) cards.add(card);
    }

    /** Id and name of the first mounted removable disk, or null. */
    private String[] firstDisk() {
        StorageManager storage = getSystemService(StorageManager.class);
        if (storage == null || Build.VERSION.SDK_INT < 24) return null;
        for (StorageVolume volume : storage.getStorageVolumes()) {
            String state = volume.getState();
            if (!volume.isRemovable() || !(Environment.MEDIA_MOUNTED.equals(state)
                    || Environment.MEDIA_MOUNTED_READ_ONLY.equals(state))) continue;
            String id = Build.VERSION.SDK_INT >= 30 ? volume.getMediaStoreVolumeName() : volume.getUuid();
            return new String[]{id, volume.getDescription(this)};
        }
        return null;
    }

    private String diskName(UsbVideos.Video video) {
        StorageManager storage = getSystemService(StorageManager.class);
        if (storage != null && Build.VERSION.SDK_INT >= 24) {
            for (StorageVolume volume : storage.getStorageVolumes()) {
                if (!volume.isRemovable()) continue;
                String id = Build.VERSION.SDK_INT >= 30 ? volume.getMediaStoreVolumeName() : volume.getUuid();
                if (id != null && UsbVideos.belongsTo(video.uri, id)) return volume.getDescription(this);
            }
        }
        return "USB";
    }

    private static String withoutExtension(String name) {
        int dot = name.lastIndexOf('.');
        return dot > 0 ? name.substring(0, dot) : name;
    }

    private static String folderName(String folder) {
        String trimmed = folder;
        while (trimmed.endsWith("/")) trimmed = trimmed.substring(0, trimmed.length() - 1);
        int slash = trimmed.lastIndexOf('/');
        String name = slash >= 0 ? trimmed.substring(slash + 1) : trimmed;
        return name.contains(":") || name.matches("[0-9A-Fa-f]{4}-[0-9A-Fa-f]{4}") ? "" : name;
    }

    /** The morning scene: the last disk video to continue, or the next one in its folder. */
    private SceneView.Morning morning() {
        SharedPreferences state = UsbVideos.state(this);
        String last = state.getString("last", "");
        int index = -1;
        for (int i = 0; i < usbVideos.size(); i++) {
            if (usbVideos.get(i).uri.toString().equals(last)) {
                index = i;
                break;
            }
        }
        if (index < 0) return null;
        UsbVideos.Video current = usbVideos.get(index);
        if (state.getBoolean("done:" + last, false)) {
            if (index + 1 >= usbVideos.size() || !usbVideos.get(index + 1).folder.equals(current.folder)) return null;
            current = usbVideos.get(++index);
        }
        UsbVideos.Video playing = current;
        String key = playing.uri.toString();
        UsbVideos.Video following = index + 1 < usbVideos.size()
                && usbVideos.get(index + 1).folder.equals(playing.folder) ? usbVideos.get(index + 1) : null;

        SceneView.Morning data = new SceneView.Morning();
        data.disk = diskName(playing);
        String series = folderName(playing.folder);
        data.series = series.isEmpty() ? withoutExtension(playing.name) : series;
        data.episode = withoutExtension(playing.name);
        data.position = state.getInt("position:" + key, 0);
        data.duration = state.getInt("duration:" + key, 0);
        data.resume = () -> playUsbVideo(playing);
        data.next = following == null ? null : () -> playUsbVideo(following);
        data.tiles = new ArrayList<>();
        if (following != null) data.tiles.add(diskTile("Дальше", Ui.LILAC, following, state));
        List<UsbVideos.Video> unfinished = new ArrayList<>();
        List<UsbVideos.Video> fresh = new ArrayList<>();
        for (UsbVideos.Video video : usbVideos) {
            if (video == playing || video == following) continue;
            String id = video.uri.toString();
            if (state.getInt("position:" + id, 0) > 0) unfinished.add(video);
            else if (!state.getBoolean("done:" + id, false) && !state.contains("duration:" + id)) fresh.add(video);
        }
        for (UsbVideos.Video video : unfinished) data.tiles.add(diskTile("Недосмотрено", Ui.MUTED, video, state));
        for (UsbVideos.Video video : fresh) data.tiles.add(diskTile("Новое", 0xFF7FD6A4, video, state));
        String volume = null;
        String[] disk = firstDisk();
        if (disk != null && UsbVideos.belongsTo(playing.uri, disk[0])) volume = disk[0];
        String libraryVolume = volume;
        data.allFiles = () -> openUsbLibrary(libraryVolume);
        return data;
    }

    private SceneView.Tile diskTile(String kicker, int color, UsbVideos.Video video, SharedPreferences state) {
        String id = video.uri.toString();
        int position = state.getInt("position:" + id, 0);
        int duration = state.getInt("duration:" + id, 0);
        String meta = position > 0 && duration > position ? "осталось " + minutes(duration - position)
                : duration > 0 ? minutes(duration) : null;
        return new SceneView.Tile(kicker, color, withoutExtension(video.name), meta, () -> playUsbVideo(video));
    }

    private static String minutes(int milliseconds) {
        int total = Math.max(1, Math.round(milliseconds / 60000f));
        return total >= 60 ? total / 60 + " ч " + total % 60 + " мин" : total + " мин";
    }

    /** Optional evening volume cap from the settings; off unless the user turns it on. */
    private void limitEveningVolume() {
        int percent = preferences.getInt("eveningVolume", 0);
        if (percent <= 0 || currentScene != Scene.EVENING) return;
        android.media.AudioManager audio = getSystemService(android.media.AudioManager.class);
        if (audio == null) return;
        int cap = audio.getStreamMaxVolume(android.media.AudioManager.STREAM_MUSIC) * percent / 100;
        if (audio.getStreamVolume(android.media.AudioManager.STREAM_MUSIC) > cap) {
            try {
                audio.setStreamVolume(android.media.AudioManager.STREAM_MUSIC, cap, 0);
            } catch (SecurityException doNotDisturb) {
                // Android refuses volume changes while Do Not Disturb is on.
            }
        }
    }

    private void showUsbVideos(List<UsbVideos.Video> videos) {
        String folder = usbLibraryVolume == null ? "" :
                UsbVideos.state(this).getString(UsbVideos.folderKey(usbLibraryVolume), "");
        AlertDialog.Builder dialog = new AlertDialog.Builder(this)
                .setTitle(folder.isEmpty() ? "Видео с USB" : "Видео с USB · " + folder)
                .setNeutralButton("Выбрать папку", (d, which) -> pickUsbFolder())
                .setNegativeButton("Закрыть", null);
        if (videos.isEmpty()) {
            dialog.setMessage("Видео не найдены. Проверьте, что диск подключён, или выберите папку на нём.");
            if (Build.VERSION.SDK_INT >= 30 && !Environment.isExternalStorageManager()) {
                dialog.setMessage("Android не добавил видео с этого диска в медиатеку. "
                                + "Чтобы искать файлы напрямую на USB, разрешите доступ в настройках Android.")
                        .setPositiveButton("Доступ к USB", (d, which) -> requestUnindexedUsbAccess());
            }
        } else {
            SharedPreferences state = UsbVideos.state(this);
            String[] labels = new String[videos.size()];
            for (int i = 0; i < videos.size(); i++) {
                UsbVideos.Video entry = videos.get(i);
                String key = entry.uri.toString();
                int position = state.getInt("position:" + key, 0) / 1000;
                labels[i] = entry.name + (position > 0 ? String.format(Locale.ROOT, " · %d:%02d",
                        position / 60, position % 60) : state.getBoolean("done:" + key, false) ? " · Просмотрено" : "");
            }
            dialog.setItems(labels, (d, index) -> playUsbVideo(videos.get(index)));
        }
        dialog.show();
    }

    private void requestUnindexedUsbAccess() {
        Intent intent = new Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
                Uri.fromParts("package", getPackageName(), null));
        try {
            startActivityForResult(intent, READ_UNINDEXED_USB);
        } catch (ActivityNotFoundException | SecurityException unavailable) {
            Toast.makeText(this, "На проекторе недоступна настройка доступа к файлам", Toast.LENGTH_LONG).show();
        }
    }

    private void playUsbVideo(UsbVideos.Video entry) {
        startActivity(new Intent(this, UsbPlayerActivity.class).setData(entry.uri));
    }

    @Override protected void onDestroy() {
        usbScanner.shutdownNow();
        super.onDestroy();
    }

    @Override public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (hasFocus && (getCurrentFocus() == null || !isInside(getCurrentFocus(), surface))) focusScene();
    }

    @Override protected void onPause() {
        dateHandler.removeCallbacks(updateDate);
        video.pause();
        super.onPause();
    }

    private void refreshApps() {
        Map<String, ResolveInfo> unique = new LinkedHashMap<>();
        for (String category : new String[]{Intent.CATEGORY_LEANBACK_LAUNCHER, Intent.CATEGORY_LAUNCHER}) {
            Intent query = new Intent(Intent.ACTION_MAIN).addCategory(category);
            for (ResolveInfo info : getPackageManager().queryIntentActivities(query, 0)) {
                String name = info.activityInfo.packageName;
                if (!name.equals(getPackageName()) && !hidden.contains(name) && info.activityInfo.exported
                        && !unique.containsKey(name)) unique.put(name, info);
            }
        }
        apps.clear();
        apps.addAll(unique.values());
        Collator collator = Collator.getInstance(new Locale("ru"));
        Collections.sort(apps, (a, b) -> {
            String first = a.activityInfo.packageName;
            String second = b.activityInfo.packageName;
            int firstRank = order.indexOf(first);
            int secondRank = order.indexOf(second);
            int positionRank = Integer.compare(firstRank < 0 ? Integer.MAX_VALUE : firstRank,
                    secondRank < 0 ? Integer.MAX_VALUE : secondRank);
            if (positionRank != 0) return positionRank;
            return collator.compare(a.loadLabel(getPackageManager()).toString(),
                    b.loadLabel(getPackageManager()).toString());
        });
        String recent = preferences.getString("recent", "");
        for (int i = 0; i < apps.size(); i++) {
            if (apps.get(i).activityInfo.packageName.equals(recent)) {
                apps.add(0, apps.remove(i));
                break;
            }
        }
        renderApps();
    }

    private void renderApps() {
        grid.removeAllViews();
        int available = getResources().getDisplayMetrics().widthPixels - ui.px(112);
        int spacing = ui.px(16);
        int desired = dp(new int[]{136, 170, 210}[tileSize]);
        int columns = Math.max(2, (available + spacing) / (desired + spacing));
        grid.setColumnCount(columns);
        int cellWidth = (available - (columns - 1) * spacing) / columns;
        int cellHeight = Math.round(cellWidth * (9f / 16f));
        String recent = preferences.getString("recent", "");
        boolean hasFeaturedTile = !apps.isEmpty()
                && apps.get(0).activityInfo.packageName.equals(recent);
        int row = 0;
        int column = 0;
        for (int i = 0; i < apps.size(); i++) {
            ResolveInfo app = apps.get(i);
            String name = app.activityInfo.packageName;
            int span = i == 0 && hasFeaturedTile ? 2 : 1;
            if (column == columns) {
                row++;
                column = hasFeaturedTile && row == 1 ? 2 : 0;
                if (column == columns) {
                    row++;
                    column = 0;
                }
            }
            View tile = createTile(app);
            GridLayout.LayoutParams layout = new GridLayout.LayoutParams(
                    GridLayout.spec(row, span), GridLayout.spec(column, span));
            layout.width = cellWidth * span + spacing * (span - 1);
            layout.height = cellHeight * span + spacing * (span - 1);
            layout.setMargins(0, 0, column + span < columns ? spacing : 0, spacing);
            tile.setLayoutParams(layout);
            tile.setFocusable(true);
            tile.setFocusableInTouchMode(true);
            tile.setOnClickListener(v -> launch(app));
            tile.setOnLongClickListener(v -> {
                showAppMenu(app);
                return true;
            });
            tile.setOnFocusChangeListener((v, focused) -> {
                if (focused) {
                    selectedPackage = name;
                    preferences.edit().putString("selected", name).apply();
                }
            });
            grid.addView(tile);
            column += span;
        }
        if (apps.isEmpty()) {
            TextView empty = ui.text("Приложения скрыты или недоступны. Откройте настройки.", 18, Ui.REGULAR, Ui.MUTED);
            grid.addView(empty);
        }
    }

    private boolean isHome() {
        Intent home = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME);
        ResolveInfo resolved = getPackageManager().resolveActivity(home, PackageManager.MATCH_DEFAULT_ONLY);
        return resolved != null && resolved.activityInfo != null
                && getPackageName().equals(resolved.activityInfo.packageName);
    }

    private void showAppMenu(ResolveInfo app) {
        String name = app.activityInfo.packageName;
        selectedPackage = name;
        int flags = app.activityInfo.applicationInfo.flags;
        boolean canUninstall = !name.equals(getPackageName())
                && (flags & (ApplicationInfo.FLAG_SYSTEM | ApplicationInfo.FLAG_UPDATED_SYSTEM_APP)) == 0;
        String[] actions = canUninstall
                ? new String[]{"Переместить", "Скрыть", "Удалить приложение"}
                : new String[]{"Переместить", "Скрыть"};
        new AlertDialog.Builder(this).setTitle(app.loadLabel(getPackageManager()))
                .setItems(actions, (dialog, which) -> {
                    if (which == 0) {
                        moveApp(app);
                    } else if (which == 1) {
                        hidden.add(name);
                        preferences.edit().putStringSet("hidden", new HashSet<>(hidden)).apply();
                        refreshApps();
                    } else {
                        open(new Intent(Intent.ACTION_DELETE, Uri.fromParts("package", name, null)));
                    }
                }).show();
    }

    private void moveApp(ResolveInfo app) {
        String name = app.activityInfo.packageName;
        List<ResolveInfo> group = new ArrayList<>(apps);
        String[] positions = new String[group.size()];
        for (int i = 0; i < group.size(); i++) {
            positions[i] = "Позиция " + (i + 1) + " · " + group.get(i).loadLabel(getPackageManager());
        }
        new AlertDialog.Builder(this)
                .setTitle("Порядок · последнее приложение всегда первое")
                .setItems(positions, (dialog, position) -> {
                    group.remove(app);
                    group.add(position, app);
                    order.clear();
                    for (ResolveInfo entry : group) order.add(entry.activityInfo.packageName);
                    for (ResolveInfo entry : apps) {
                        if (!order.contains(entry.activityInfo.packageName)) order.add(entry.activityInfo.packageName);
                    }
                    preferences.edit().putString("order", android.text.TextUtils.join(",", order)).apply();
                    refreshApps();
                }).show();
    }

    private void showSettings() {
        new AlertDialog.Builder(this).setTitle("Настройки лаунчера")
                .setItems(new String[]{"Размер плиток", "Фон", "Скрытые приложения",
                        "Домашний экран", "Настройки проектора", "Изображения на плитках",
                        "Прозрачность белого фона", "Расписание сцен", "Громкость вечером", "Отладка ADB"}, (dialog, which) -> {
                    switch (which) {
                        case 0:
                            new AlertDialog.Builder(this).setTitle("Размер плиток")
                                    .setSingleChoiceItems(new String[]{"Компактные", "Средние", "Крупные"},
                                            tileSize, (picker, size) -> {
                                                tileSize = size;
                                                preferences.edit().putInt("tileSize", size).apply();
                                                refreshApps();
                                                picker.dismiss();
                                            }).show();
                            break;
                        case 1: chooseBackground(); break;
                        case 2: showHidden(); break;
                        case 3: showHomeSettings(); break;
                        case 4: open(new Intent(Settings.ACTION_SETTINGS)); break;
                        case 5:
                            new AlertDialog.Builder(this).setTitle("Изображения на плитках")
                                    .setSingleChoiceItems(new String[]{"Включены", "Выключены"},
                                            preferences.getBoolean("tileImages", true) ? 0 : 1,
                                            (picker, value) -> {
                                                preferences.edit().putBoolean("tileImages", value == 0).apply();
                                                renderApps();
                                                picker.dismiss();
                                            }).show();
                            break;
                        case 6:
                            new AlertDialog.Builder(this).setTitle("Прозрачность белого фона")
                                    .setSingleChoiceItems(new String[]{"Включена", "Выключена"},
                                            preferences.getBoolean("transparentWhite", true) ? 0 : 1,
                                            (picker, value) -> {
                                                preferences.edit().putBoolean("transparentWhite", value == 0).apply();
                                                renderApps();
                                                picker.dismiss();
                                            }).show();
                            break;
                        case 7: showSceneSchedule(); break;
                        case 8:
                            int[] levels = {0, 30, 50};
                            int current = Arrays.binarySearch(levels, preferences.getInt("eveningVolume", 0));
                            new AlertDialog.Builder(this).setTitle("Громкость вечером")
                                    .setSingleChoiceItems(new String[]{"Не ограничивать", "Не выше 30%", "Не выше 50%"},
                                            Math.max(0, current), (picker, level) -> {
                                                preferences.edit().putInt("eveningVolume", levels[level]).apply();
                                                limitEveningVolume();
                                                picker.dismiss();
                                            }).show();
                            break;
                        case 9: showAdbSettings(); break;
                    }
                }).show();
    }

    /** The scene design is dark at every hour; the light theme was removed with it. */
    private boolean shouldUseDarkTheme() {
        return true;
    }

    private int textColor() {
        return darkTheme ? Color.WHITE : 0xff18202c;
    }

    private void showHidden() {
        List<String> packages = new ArrayList<>(hidden);
        Collections.sort(packages);
        String[] labels = new String[packages.size()];
        for (int i = 0; i < packages.size(); i++) {
            try {
                labels[i] = getPackageManager().getApplicationLabel(
                        getPackageManager().getApplicationInfo(packages.get(i), 0)).toString();
            } catch (PackageManager.NameNotFoundException missing) {
                labels[i] = packages.get(i);
            }
        }
        if (packages.isEmpty()) {
            new AlertDialog.Builder(this).setMessage("Скрытых приложений нет")
                    .setPositiveButton("ОК", null).show();
            return;
        }
        new AlertDialog.Builder(this).setTitle("Показать приложение")
                .setItems(labels, (dialog, index) -> {
                    hidden.remove(packages.get(index));
                    preferences.edit().putStringSet("hidden", new HashSet<>(hidden)).apply();
                    refreshApps();
                }).show();
    }

    private void showSceneSchedule() {
        String[] keys = {Scene.MORNING_START, Scene.DAY_START, Scene.EVENING_START, Scene.EVENING_END};
        int[] hours = {Scene.morningStart(preferences), Scene.dayStart(preferences),
                Scene.eveningStart(preferences), Scene.eveningEnd(preferences)};
        String[] names = {"Утро с", "День с", "Вечер с", "Вечер до"};
        String[] rows = new String[keys.length];
        for (int i = 0; i < keys.length; i++) rows[i] = String.format(Locale.ROOT, "%s %02d:00", names[i], hours[i]);
        new AlertDialog.Builder(this).setTitle("Расписание сцен")
                .setItems(rows, (dialog, which) -> {
                    String[] choices = new String[24];
                    for (int hour = 0; hour < 24; hour++) choices[hour] = String.format(Locale.ROOT, "%02d:00", hour);
                    new AlertDialog.Builder(this).setTitle(names[which])
                            .setSingleChoiceItems(choices, hours[which], (picker, hour) -> {
                                preferences.edit().putInt(keys[which], hour).apply();
                                picker.dismiss();
                                sceneOverride = null;
                                renderScene();
                                showSceneSchedule();
                            }).show();
                })
                .setNegativeButton("Закрыть", null).show();
    }

    private void chooseBackground() {
        new AlertDialog.Builder(this).setTitle("Фон")
                .setItems(new String[]{"Анимация «Снежная ночь»", "Ночной", "Тёмно-синий", "Тёмно-зелёный",
                                "Своё изображение"},
                        (dialog, which) -> {
                            if (which == 0) {
                                preferences.edit().putInt("backgroundMode", 0).apply();
                                applyBackground();
                            } else if (which == 4) {
                                Intent picker = new Intent(Intent.ACTION_OPEN_DOCUMENT)
                                        .addCategory(Intent.CATEGORY_OPENABLE).setType("image/*");
                                try {
                                    startActivityForResult(picker, PICK_BACKGROUND);
                                } catch (ActivityNotFoundException | SecurityException failure) {
                                    Toast.makeText(this, "Выбор файлов недоступен на этом устройстве",
                                            Toast.LENGTH_LONG).show();
                                }
                            } else {
                                int color = new int[]{Ui.NIGHT, 0xff14243a, 0xff193129}[which - 1];
                                preferences.edit().putInt("backgroundColor", color)
                                        .putInt("backgroundMode", 1).apply();
                                applyBackground();
                            }
                        }).show();
    }

    /** Background mode: 0 the looping video from the design, 1 a plain colour, 2 the user's image. */
    private void applyBackground() {
        int mode = preferences.getInt("backgroundMode",
                preferences.getBoolean("useWallpaper", false) ? 2 : 0);
        surface.setBackgroundColor(mode == 1 ? preferences.getInt("backgroundColor", Ui.NIGHT) : Ui.NIGHT);
        wallpaper.setImageDrawable(null);
        if (mode == 2) {
            wallpaper.setImageBitmap(BitmapFactory.decodeFile(new File(getFilesDir(), "wallpaper.jpg").getPath()));
        }
        video.setVisibility(mode == 0 ? View.VISIBLE : View.GONE);
        if (mode == 0) video.play();
        else video.release();
    }

    @Override protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);
        if (request == READ_UNINDEXED_USB) {
            if (Build.VERSION.SDK_INT >= 30 && Environment.isExternalStorageManager()) scanUsbVideos(true);
            return;
        }
        if (request == PICK_USB_FOLDER && result == RESULT_OK && data != null && data.getData() != null) {
            try {
                Uri folder = data.getData();
                getContentResolver().takePersistableUriPermission(folder, Intent.FLAG_GRANT_READ_URI_PERMISSION);
                UsbVideos.state(this).edit().putString("folder", folder.toString()).apply();
                usbLibraryVolume = null;
                scanUsbVideos(true);
            } catch (SecurityException unavailable) {
                Toast.makeText(this, "Android не предоставил доступ к папке", Toast.LENGTH_LONG).show();
            }
            return;
        }
        if (request != PICK_BACKGROUND || result != RESULT_OK || data == null || data.getData() == null) return;
        Uri uri = data.getData();
        File temporary = new File(getFilesDir(), "wallpaper.tmp");
        Bitmap bitmap = null;
        try {
            BitmapFactory.Options options = new BitmapFactory.Options();
            options.inJustDecodeBounds = true;
            try (InputStream input = getContentResolver().openInputStream(uri)) {
                BitmapFactory.decodeStream(input, null, options);
            }
            if (options.outWidth <= 0 || options.outHeight <= 0) throw new IOException("Invalid image");
            options.inSampleSize = 1;
            while (options.outWidth / options.inSampleSize > 1920
                    || options.outHeight / options.inSampleSize > 1080) options.inSampleSize *= 2;
            options.inJustDecodeBounds = false;
            try (InputStream input = getContentResolver().openInputStream(uri)) {
                bitmap = BitmapFactory.decodeStream(input, null, options);
            }
            if (bitmap == null) throw new IOException("Cannot decode image");
            try (FileOutputStream output = new FileOutputStream(temporary)) {
                if (!bitmap.compress(Bitmap.CompressFormat.JPEG, 90, output)) throw new IOException("Cannot save image");
            }
            if (!temporary.renameTo(new File(getFilesDir(), "wallpaper.jpg"))) throw new IOException("Cannot replace image");
            preferences.edit().putBoolean("useWallpaper", true).putInt("backgroundMode", 2).apply();
            applyBackground();
        } catch (IOException | SecurityException failure) {
            Toast.makeText(this, "Не удалось открыть изображение. Выберите другой файл.",
                    Toast.LENGTH_LONG).show();
        } finally {
            if (bitmap != null) bitmap.recycle();
            temporary.delete();
        }
    }

    private void launch(ResolveInfo app) {
        selectedPackage = app.activityInfo.packageName;
        getPreferences(0).edit().putString("selected", selectedPackage).apply();
        Intent intent = new Intent(Intent.ACTION_MAIN)
                .addCategory(Intent.CATEGORY_LAUNCHER)
                .setComponent(new ComponentName(app.activityInfo.packageName, app.activityInfo.name))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED);
        if (open(intent)) preferences.edit().putString("recent", selectedPackage).apply();
    }

    private void showHomeSettings() {
        new AlertDialog.Builder(this).setTitle("Домашний экран")
                .setMessage((isHome() ? "Сейчас открывается Vida Launcher." :
                        "Сейчас выбран другой домашний экран.")
                        + "\n\nНа Vidda C5 Pro Max для переключения могут понадобиться команды ADB.")
                .setPositiveButton("Выбрать в Android", (dialog, which) -> chooseHome())
                .setNeutralButton("Инструкция ADB", (dialog, which) ->
                        new AlertDialog.Builder(this).setTitle("Домашний экран Vidda C5")
                                .setMessage("Подключите компьютер к проектору через ADB. "
                                        + "В папке проекта запустите:\n\n"
                                        + "bash scripts/vidda-home.sh enable IP:5555\n\n"
                                        + "Чтобы вернуть штатный экран:\n\n"
                                        + "bash scripts/vidda-home.sh restore IP:5555\n\n"
                                        + "Укажите IP проектора. При отключении штатных пакетов "
                                        + "часть голосовых и ТВ-функций может быть недоступна.")
                                .setPositiveButton("Закрыть", null).show())
                .setNegativeButton("Закрыть", null)
                .show();
    }

    private void chooseHome() {
        if (Build.VERSION.SDK_INT >= 29) {
            RoleManager roles = getSystemService(RoleManager.class);
            if (roles != null && roles.isRoleAvailable(RoleManager.ROLE_HOME)
                    && !roles.isRoleHeld(RoleManager.ROLE_HOME)) {
                open(roles.createRequestRoleIntent(RoleManager.ROLE_HOME));
                return;
            }
        }
        open(new Intent(Settings.ACTION_HOME_SETTINGS));
    }

    private void showAdbSettings() {
        new AlertDialog.Builder(this).setTitle("Отладка ADB")
                .setMessage("В параметрах разработчика найдите «Отладка по USB» или «Беспроводная отладка». "
                        + "Если параметры скрыты, откройте «О системе» и нажмите OK семь раз на номере сборки.")
                .setPositiveButton("Для разработчиков", (dialog, which) -> openDeveloperSettings())
                .setNeutralButton("О системе", (dialog, which) -> open(new Intent(Settings.ACTION_DEVICE_INFO_SETTINGS)))
                .setNegativeButton("Закрыть", null).show();
    }

    private void openDeveloperSettings() {
        try {
            startActivity(new Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS));
        } catch (ActivityNotFoundException | SecurityException unavailable) {
            open(new Intent().setClassName("com.android.tv.settings",
                    "com.android.tv.settings.system.development.DevelopmentActivity"));
        }
    }

    private boolean open(Intent intent) {
        try {
            startActivity(intent);
            return true;
        } catch (ActivityNotFoundException | SecurityException failure) {
            Toast.makeText(this, "Прошивка не разрешила открыть этот экран или приложение",
                    Toast.LENGTH_LONG).show();
            return false;
        }
    }

    @Override public void onBackPressed() {
        focusScene();
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    private View createTile(ResolveInfo app) {
        FrameLayout tile = new FrameLayout(this);
        tile.setBackground(shape(Ui.CARD));
        tile.setClipToOutline(true);
        tile.setContentDescription(app.loadLabel(getPackageManager()));
        android.graphics.drawable.Drawable iconDrawable = app.loadIcon(getPackageManager());
        android.graphics.drawable.Drawable banner = null;
        boolean images = preferences.getBoolean("tileImages", true);
        if (images) {
            banner = app.activityInfo.loadBanner(getPackageManager());
            ImageView art = new ImageView(this);
            if (banner != null) {
                art.setScaleType(ImageView.ScaleType.FIT_CENTER);
                int width = banner.getIntrinsicWidth();
                int height = banner.getIntrinsicHeight();
                if (width > 0 && height > 0) {
                    float scale = Math.min(640f / width, 360f / height);
                    art.setImageBitmap(transparentBackground(banner,
                            Math.max(1, Math.round(width * scale)),
                            Math.max(1, Math.round(height * scale))));
                } else {
                    art.setImageBitmap(transparentBackground(banner, 640, 360));
                }
            } else {
                art.setScaleType(ImageView.ScaleType.CENTER_CROP);
                art.setImageBitmap(blurIcon(iconDrawable));
            }
            tile.addView(art, new FrameLayout.LayoutParams(-1, -1));
            if (banner == null) {
                View dim = new View(this);
                dim.setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                        darkTheme ? new int[]{0x22000000, 0xcc000000} : new int[]{0x44ffffff, 0xeeffffff}));
                tile.addView(dim, new FrameLayout.LayoutParams(-1, -1));
            }
        }
        if (banner == null) {
            LinearLayout content = new LinearLayout(this);
            content.setOrientation(LinearLayout.VERTICAL);
            content.setGravity(Gravity.CENTER);
            content.setPadding(dp(12), dp(6), dp(12), dp(6));
                ImageView icon = new ImageView(this);
                icon.setImageDrawable(iconDrawable);
                int iconSize = dp(new int[]{40, 52, 64}[tileSize]);
                content.addView(icon, new LinearLayout.LayoutParams(iconSize, iconSize));
            TextView label = new TextView(this);
            label.setText(app.loadLabel(getPackageManager()));
            label.setTextColor(Ui.INK);
            label.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, ui.px(16));
            label.setTypeface(ui.font(Ui.BOLD));
            label.setGravity(Gravity.CENTER);
            label.setSingleLine(true);
            label.setEllipsize(android.text.TextUtils.TruncateAt.END);
            label.setPadding(0, dp(4), 0, 0);
            content.addView(label, new LinearLayout.LayoutParams(-1, -2));
            tile.addView(content, new FrameLayout.LayoutParams(-1, -1));
        }
        android.graphics.drawable.StateListDrawable states = new android.graphics.drawable.StateListDrawable();
        GradientDrawable focused = shape(Color.TRANSPARENT);
        focused.setStroke(ui.px(3), accent);
        states.addState(new int[]{android.R.attr.state_focused}, focused);
        states.addState(new int[]{android.R.attr.state_pressed}, focused);
        states.addState(new int[]{}, new android.graphics.drawable.ColorDrawable(Color.TRANSPARENT));
        tile.setForeground(states);
        return tile;
    }

    private Bitmap transparentBackground(android.graphics.drawable.Drawable image, int width, int height) {
        Bitmap bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
        android.graphics.Canvas canvas = new android.graphics.Canvas(bitmap);
        android.graphics.Rect bounds = new android.graphics.Rect(image.getBounds());
        image.setBounds(0, 0, width, height);
        image.draw(canvas);
        image.setBounds(bounds);
        if (!preferences.getBoolean("transparentWhite", true)) return bitmap;
        int[] pixels = new int[width * height];
        bitmap.getPixels(pixels, 0, width, 0, 0, width, height);
        for (int i = 0; i < pixels.length; i++) {
            int color = pixels[i];
            int red = Color.red(color), green = Color.green(color), blue = Color.blue(color);
            int minimum = Math.min(red, Math.min(green, blue));
            int maximum = Math.max(red, Math.max(green, blue));
            // Fade neutral near-white pixels, including antialiased edges.
            if (minimum > 200 && maximum - minimum < 35) {
                int opacity = Color.alpha(color) * Math.max(0, 240 - minimum) / 40;
                pixels[i] = Color.argb(opacity, red, green, blue);
            }
        }
        bitmap.setPixels(pixels, 0, width, 0, 0, width, height);
        return bitmap;
    }

    private Bitmap blurIcon(android.graphics.drawable.Drawable icon) {
        // Blur a small raster so the effect also works on Android 6 without GPU APIs.
        int size = 32;
        Bitmap bitmap = transparentBackground(icon, size, size);
        int[] source = new int[size * size];
        int[] output = new int[source.length];
        bitmap.getPixels(source, 0, size, 0, 0, size, size);
        for (int pass = 0; pass < 2; pass++) {
            for (int y = 0; y < size; y++) {
                for (int x = 0; x < size; x++) {
                    int red = 0, green = 0, blue = 0, alpha = 0, count = 0;
                    for (int dy = -4; dy <= 4; dy++) {
                        for (int dx = -4; dx <= 4; dx++) {
                            int color = source[Math.max(0, Math.min(size - 1, y + dy)) * size
                                    + Math.max(0, Math.min(size - 1, x + dx))];
                            int opacity = Color.alpha(color);
                            alpha += opacity;
                            red += Color.red(color) * opacity;
                            green += Color.green(color) * opacity;
                            blue += Color.blue(color) * opacity;
                            count++;
                        }
                    }
                    output[y * size + x] = alpha == 0 ? Color.TRANSPARENT
                            : Color.argb(alpha / count, red / alpha, green / alpha, blue / alpha);
                }
            }
            int[] swap = source;
            source = output;
            output = swap;
        }
        bitmap.setPixels(source, 0, size, 0, 0, size, size);
        return bitmap;
    }

    private GradientDrawable shape(int color) {
        GradientDrawable drawable = new GradientDrawable();
        drawable.setColor(color);
        drawable.setCornerRadius(ui.px(16));
        return drawable;
    }
}
