package ru.vida.launcher;

import android.app.Activity;
import android.app.AlertDialog;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.net.Uri;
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
    private TextView date;
    private boolean darkTheme;
    private final Handler dateHandler = new Handler(Looper.getMainLooper());
    private final Runnable updateDate = new Runnable() {
        @Override public void run() {
            if (darkTheme != shouldUseDarkTheme()) {
                recreate();
                return;
            }
            date.setText(new java.text.SimpleDateFormat("EEE, d MMMM", new Locale("ru"))
                    .format(new Date()));
            dateHandler.postDelayed(this, 1000);
        }
    };
    private GridLayout grid;
    private ScrollView appScroll;
    private SharedPreferences preferences;
    private ImageView wallpaper;
    private FrameLayout surface;
    private final Set<String> hidden = new HashSet<>();
    private final List<String> order = new ArrayList<>();
    private int tileSize;
    private static final int PICK_BACKGROUND = 20;
    private String selectedPackage;
    private final int background = Color.rgb(20, 23, 28);
    private int accent;

    @Override public void onCreate(Bundle state) {
        preferences = getPreferences(0);
        darkTheme = shouldUseDarkTheme();
        setTheme(darkTheme ? R.style.AppTheme : R.style.LightTheme);
        super.onCreate(state);
        accent = darkTheme ? Color.rgb(245, 206, 145) : 0xff825300;
        hidden.addAll(preferences.getStringSet("hidden", Collections.emptySet()));
        String savedOrder = preferences.getString("order", "");
        if (!savedOrder.isEmpty()) order.addAll(Arrays.asList(savedOrder.split(",")));
        tileSize = preferences.getInt("tileSize", 0);
        selectedPackage = preferences.getString("selected", null);
        getWindow().getDecorView().setSystemUiVisibility(
                View.SYSTEM_UI_FLAG_FULLSCREEN | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(32), dp(10), dp(32), dp(12));
        surface = new FrameLayout(this);
        wallpaper = new ImageView(this);
        wallpaper.setScaleType(ImageView.ScaleType.CENTER_CROP);
        surface.addView(wallpaper, new FrameLayout.LayoutParams(-1, -1));
        View shade = new View(this);
        shade.setBackgroundColor(darkTheme ? 0x55000000 : 0x99ffffff);
        surface.addView(shade, new FrameLayout.LayoutParams(-1, -1));
        surface.addView(root, new FrameLayout.LayoutParams(-1, -1));
        applyBackground();
        LinearLayout header = new LinearLayout(this);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);
        ImageButton settings = new ImageButton(this);
        settings.setImageResource(R.drawable.ic_settings);
        settings.setColorFilter(textColor());
        settings.setScaleType(ImageView.ScaleType.CENTER);
        settings.setPadding(dp(10), dp(10), dp(10), dp(10));
        settings.setContentDescription("Настройки");
        android.graphics.drawable.StateListDrawable settingsStates =
                new android.graphics.drawable.StateListDrawable();
        GradientDrawable settingsFocus = new GradientDrawable();
        settingsFocus.setColor(Color.TRANSPARENT);
        settingsFocus.setCornerRadius(dp(12));
        settingsFocus.setStroke(dp(2), accent);
        settingsStates.addState(new int[]{android.R.attr.state_focused}, settingsFocus);
        settingsStates.addState(new int[]{android.R.attr.state_pressed}, settingsFocus);
        settingsStates.addState(new int[]{}, new android.graphics.drawable.ColorDrawable(Color.TRANSPARENT));
        settings.setBackground(settingsStates);
        settings.setOnClickListener(v -> showSettings());
        header.addView(settings, new LinearLayout.LayoutParams(dp(44), dp(44)));
        LinearLayout time = new LinearLayout(this);
        time.setOrientation(LinearLayout.VERTICAL);
        time.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);
        time.setPadding(dp(10), 0, 0, 0);
        TextClock clock = new TextClock(this);
        clock.setFormat12Hour("HH:mm");
        clock.setFormat24Hour("HH:mm");
        clock.setTextSize(20);
        clock.setTextColor(textColor());
        time.addView(clock);
        date = new TextView(this);
        date.setTextSize(12);
        date.setTextColor(darkTheme ? Color.LTGRAY : 0xff4a505a);
        time.addView(date);
        header.addView(time);
        root.addView(header);
        grid = new GridLayout(this);
        grid.setPadding(dp(6), dp(12), dp(6), dp(12));
        appScroll = new ScrollView(this);
        appScroll.setClipToPadding(false);
        appScroll.addView(grid, new ScrollView.LayoutParams(-1, -2));
        root.addView(appScroll, new LinearLayout.LayoutParams(-1, 0, 1));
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
    }

    @Override public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (hasFocus && grid != null && !apps.isEmpty()) {
            grid.getChildAt(0).requestFocusFromTouch();
            appScroll.scrollTo(0, 0);
        }
    }

    @Override protected void onPause() {
        dateHandler.removeCallbacks(updateDate);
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
        int available = getResources().getDisplayMetrics().widthPixels - dp(76);
        int spacing = dp(12);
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
            TextView empty = new TextView(this);
            empty.setText("Приложения скрыты или недоступны. Откройте настройки.");
            empty.setTextColor(textColor());
            grid.addView(empty);
        } else {
            View first = grid.getChildAt(0);
            first.requestFocusFromTouch();
            appScroll.post(() -> appScroll.scrollTo(0, 0));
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
                        "Домашний экран", "Настройки проектора", "Изображения на плитках", "Прозрачность белого фона", "Тема оформления"}, (dialog, which) -> {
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
                        case 7:
                            new AlertDialog.Builder(this).setTitle("Тема оформления")
                                    .setSingleChoiceItems(new String[]{"Тёмная", "Светлая",
                                                    "Автоматически · светлая с 07:00 до 19:00"},
                                            preferences.getInt("themeMode", 0), (picker, mode) -> {
                                                preferences.edit().putInt("themeMode", mode).apply();
                                                picker.dismiss();
                                                recreate();
                                            }).show();
                            break;
                    }
                }).show();
    }

    private boolean shouldUseDarkTheme() {
        int mode = preferences.getInt("themeMode", 0);
        if (mode != 2) return mode == 0;
        int hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY);
        return hour < 7 || hour >= 19;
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

    private void chooseBackground() {
        new AlertDialog.Builder(this).setTitle("Фон")
                .setItems(new String[]{"Графитовый", "Тёмно-синий", "Тёмно-зелёный", "Своё изображение"},
                        (dialog, which) -> {
                            if (which == 3) {
                                Intent picker = new Intent(Intent.ACTION_OPEN_DOCUMENT)
                                        .addCategory(Intent.CATEGORY_OPENABLE).setType("image/*");
                                try {
                                    startActivityForResult(picker, PICK_BACKGROUND);
                                } catch (ActivityNotFoundException | SecurityException failure) {
                                    Toast.makeText(this, "Выбор файлов недоступен на этом устройстве",
                                            Toast.LENGTH_LONG).show();
                                }
                            } else {
                                int color = new int[]{background, 0xff14243a, 0xff193129}[which];
                                preferences.edit().putInt("backgroundColor", color)
                                        .putBoolean("useWallpaper", false).apply();
                                applyBackground();
                            }
                        }).show();
    }

    private void applyBackground() {
                int color = preferences.getInt("backgroundColor", background);
        if (!darkTheme) {
            color = Color.rgb(224 + Color.red(color) / 10,
                    224 + Color.green(color) / 10, 224 + Color.blue(color) / 10);
        }
        surface.setBackgroundColor(color);
        wallpaper.setImageDrawable(null);
        if (preferences.getBoolean("useWallpaper", false)) {
            wallpaper.setImageBitmap(BitmapFactory.decodeFile(new File(getFilesDir(), "wallpaper.jpg").getPath()));
        }
    }

    @Override protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);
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
            preferences.edit().putBoolean("useWallpaper", true).apply();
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
        if (!apps.isEmpty()) grid.getChildAt(0).requestFocus();
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    private View createTile(ResolveInfo app) {
        FrameLayout tile = new FrameLayout(this);
        tile.setBackground(shape(darkTheme ? Color.rgb(39, 44, 53) : 0xfff5f6f8));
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
            label.setTextColor(textColor());
            label.setTextSize(15);
            label.setGravity(Gravity.CENTER);
            label.setSingleLine(true);
            label.setEllipsize(android.text.TextUtils.TruncateAt.END);
            label.setPadding(0, dp(4), 0, 0);
            content.addView(label, new LinearLayout.LayoutParams(-1, -2));
            tile.addView(content, new FrameLayout.LayoutParams(-1, -1));
        }
        android.graphics.drawable.StateListDrawable states = new android.graphics.drawable.StateListDrawable();
        GradientDrawable focused = shape(Color.TRANSPARENT);
        focused.setStroke(dp(3), accent);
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
        drawable.setCornerRadius(dp(16));
        return drawable;
    }
}
