package ru.vida.launcher;

import android.content.Context;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.LayerDrawable;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextClock;
import android.widget.TextView;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/** Builds the first screen of each scene: evening, morning and day, as drawn in the design. */
final class SceneView {
    interface Host {
        void openHdmi();
        void openAllApps();
        void openSettings();
    }

    /** One of the four equal cards of the evening and day scenes. */
    static final class Card {
        final Drawable icon;
        final String kicker;
        final String title;
        final String subtitle;
        final Runnable action;

        Card(Drawable icon, String kicker, String title, String subtitle, Runnable action) {
            this.icon = icon;
            this.kicker = kicker;
            this.title = title;
            this.subtitle = subtitle;
            this.action = action;
        }
    }

    /** A small tile of the "Ещё на диске" row. */
    static final class Tile {
        final String kicker;
        final int kickerColor;
        final String title;
        final String meta;
        final Runnable action;

        Tile(String kicker, int kickerColor, String title, String meta, Runnable action) {
            this.kicker = kicker;
            this.kickerColor = kickerColor;
            this.title = title;
            this.meta = meta;
            this.action = action;
        }
    }

    static final class Morning {
        String disk;
        String series;
        String episode;
        int position;
        int duration;
        Runnable resume;
        Runnable next;
        List<Tile> tiles;
        Runnable allFiles;
    }

    /** A built scene: its root, the view that takes focus first and the date to refresh. */
    static final class Page {
        final View root;
        final View focus;
        final TextView date;

        Page(View root, View focus, TextView date) {
            this.root = root;
            this.focus = focus;
            this.date = date;
        }
    }

    private final Context context;
    private final Ui ui;
    private final Host host;

    SceneView(Context context, Ui ui, Host host) {
        this.context = context;
        this.ui = ui;
        this.host = host;
    }

    /** The dimming that keeps text readable over any frame of the background. */
    Drawable overlay(Scene scene) {
        switch (scene) {
            case MORNING:
                return layers(gradient(GradientDrawable.Orientation.LEFT_RIGHT, 0x100C28, 0.9f, 0.6f, 0.1f),
                        gradient(GradientDrawable.Orientation.BOTTOM_TOP, 0x100C28, 0.92f, 0f, 0f));
            case DAY:
                return gradient(GradientDrawable.Orientation.BOTTOM_TOP, 0x0E0A24, 0.95f, 0.53f, 0.05f);
            default:
                return layers(gradient(GradientDrawable.Orientation.LEFT_RIGHT, 0x0C0820, 0.92f, 0.7f, 0.15f),
                        gradient(GradientDrawable.Orientation.BOTTOM_TOP, 0x0C0820, 0.9f, 0.08f, 0f));
        }
    }

    Page evening(List<Card> cards, boolean nothingToContinue) {
        LinearLayout column = column(48);
        column.addView(topBar(Scene.EVENING));
        column.addView(spacer(), new LinearLayout.LayoutParams(-1, 0, 1));
        column.addView(ui.kicker("Под настроение", 16, Ui.SEMIBOLD, Ui.MUTED));
        TextView heading = ui.line(nothingToContinue ? "Сегодня начнём что-то новое?" : "Что смотрим перед сном?",
                44, Ui.EXTRABOLD, Ui.INK);
        column.addView(heading, margins(-1, -2, 0, 8, 0, 24));
        View first = cardRow(column, cards, 0);
        column.addView(footer(), margins(-1, -2, 0, 40, 0, 0));
        return new Page(column, first, null);
    }

    Page day(List<Card> cards) {
        LinearLayout column = column(40);
        column.addView(topBar(Scene.DAY));
        column.addView(spacer(), new LinearLayout.LayoutParams(-1, 0, 1));
        TextClock clock = clock(96);
        clock.setLetterSpacing(-0.02f);
        column.addView(clock);
        TextView date = ui.line("", 20, Ui.REGULAR, Ui.SOFT);
        column.addView(date, margins(-1, -2, 0, 6, 0, 0));
        column.addView(ui.line("Что посмотрим?", 18, Ui.BOLD, Ui.INK), margins(-1, -2, 0, 36, 0, 0));
        View first = cardRow(column, cards, 12);
        column.addView(footer(), margins(-1, -2, 0, 40, 0, 0));
        updateDate(date);
        return new Page(column, first, date);
    }

    Page morning(Morning data) {
        LinearLayout column = column(48);
        column.addView(topBar(Scene.MORNING));
        column.addView(spacer(), new LinearLayout.LayoutParams(-1, 0, 1));
        column.addView(ui.kicker("Продолжить с диска «" + data.disk + "»", 16, Ui.SEMIBOLD, Ui.LILAC));
        column.addView(ui.line(data.series, 52, Ui.EXTRABOLD, Ui.INK), margins(-1, -2, 0, 8, 0, 6));
        String where = data.position > 0 && data.duration > 0
                ? " · остановились на " + time(data.position) + " из " + time(data.duration)
                : data.position > 0 ? " · остановились на " + time(data.position) : "";
        column.addView(ui.line(data.episode + where, 20, Ui.REGULAR, Ui.SOFT));
        if (data.position > 0 && data.duration > 0) {
            column.addView(ui.progress(data.position / (float) data.duration, 8, Ui.LILAC),
                    margins(520, 8, 0, 16, 0, 0));
        }

        LinearLayout buttons = new LinearLayout(context);
        buttons.setOrientation(LinearLayout.HORIZONTAL);
        TextView resume = pill(data.position > 0 ? "Продолжить" : "Смотреть", true, data.resume);
        buttons.addView(resume, new LinearLayout.LayoutParams(-2, ui.px(64)));
        if (data.next != null) {
            buttons.addView(pill("Следующая серия", false, data.next), margins(-2, 64, 14, 0, 0, 0));
        }
        column.addView(buttons, margins(-2, -2, 0, 24, 0, 0));

        LinearLayout heading = new LinearLayout(context);
        heading.setGravity(Gravity.BOTTOM);
        heading.addView(ui.line("Ещё на диске", 18, Ui.BOLD, Ui.INK), new LinearLayout.LayoutParams(0, -2, 1));
        heading.addView(ui.line("Сортировка: дальше → недосмотренное → новое", 14, Ui.REGULAR, Ui.MUTED));
        column.addView(heading, margins(-1, -2, 0, 36, 0, 0));

        LinearLayout row = new LinearLayout(context);
        row.setOrientation(LinearLayout.HORIZONTAL);
        for (int i = 0; i < 5; i++) {
            View tile = i < data.tiles.size() && i < 4 ? tile(data.tiles.get(i))
                    : i == 4 ? allFilesTile(data.allFiles) : new View(context);
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(0, ui.px(120), 1);
            if (i > 0) params.leftMargin = ui.px(16);
            row.addView(tile, params);
        }
        column.addView(row, margins(-1, -2, 0, 12, 0, 0));
        column.addView(footer(), margins(-1, -2, 0, 40, 0, 0));
        return new Page(column, resume, null);
    }

    static void updateDate(TextView date) {
        if (date == null) return;
        String text = new SimpleDateFormat("EEEE, d MMMM", new Locale("ru")).format(new Date());
        date.setText(text.isEmpty() ? text : Character.toUpperCase(text.charAt(0)) + text.substring(1));
    }

    private LinearLayout column(float top) {
        LinearLayout column = new LinearLayout(context);
        column.setOrientation(LinearLayout.VERTICAL);
        column.setPadding(ui.px(56), ui.px(top), ui.px(56), ui.px(48));
        column.setClipChildren(false);
        column.setClipToPadding(false);
        return column;
    }

    private View topBar(Scene scene) {
        LinearLayout bar = new LinearLayout(context);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        if (scene == Scene.DAY) {
            LinearLayout chip = new LinearLayout(context);
            chip.setGravity(Gravity.CENTER_VERTICAL);
            chip.setPadding(ui.px(16), ui.px(8), ui.px(16), ui.px(8));
            chip.setBackground(ui.rounded(0x1FFFFFFF, 999));
            chip.addView(icon(R.drawable.ic_clock, Ui.LABEL), new LinearLayout.LayoutParams(ui.px(18), ui.px(18)));
            chip.addView(ui.line("День · всё под рукой", 16, Ui.BOLD, Ui.LABEL), margins(-2, -2, 8, 0, 0, 0));
            bar.addView(chip);
        } else {
            bar.addView(clock(44));
            boolean morning = scene == Scene.MORNING;
            int color = morning ? Ui.LILAC : Ui.LAVENDER;
            LinearLayout greeting = new LinearLayout(context);
            greeting.setGravity(Gravity.CENTER_VERTICAL);
            greeting.addView(icon(morning ? R.drawable.ic_sun : R.drawable.ic_moon, color),
                    new LinearLayout.LayoutParams(ui.px(20), ui.px(20)));
            greeting.addView(ui.line(morning ? "Доброе утро" : "Приятного просмотра", 20, Ui.SEMIBOLD, color),
                    margins(-2, -2, 8, 0, 0, 0));
            bar.addView(greeting, margins(-2, -2, 18, 0, 0, 0));
        }
        bar.addView(spacer(), new LinearLayout.LayoutParams(0, 1, 1));
        boolean day = scene == Scene.DAY;
        int background = day ? 0x1AFFFFFF : Ui.CHIP;
        int tint = day ? 0xFFC9C6D8 : Ui.MUTED;
        int[] icons = {R.drawable.ic_hdmi, R.drawable.ic_apps, R.drawable.ic_settings};
        String[] labels = {"HDMI-вход", "Все приложения", "Настройки"};
        Runnable[] actions = {host::openHdmi, host::openAllApps, host::openSettings};
        for (int i = 0; i < icons.length; i++) {
            Runnable action = actions[i];
            View button = ui.iconButton(icons[i], labels[i], background, tint);
            button.setOnClickListener(v -> action.run());
            bar.addView(button, margins(44, 44, i == 0 ? 0 : 10, 0, 0, 0));
        }
        return bar;
    }

    private View cardRow(LinearLayout column, List<Card> cards, float top) {
        LinearLayout row = new LinearLayout(context);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.BOTTOM);
        row.setClipChildren(false);
        View first = null;
        for (int i = 0; i < cards.size(); i++) {
            View card = card(cards.get(i));
            row.addView(card, margins(268, 200, i == 0 ? 0 : 20, 0, 0, 0));
            if (first == null) first = card;
        }
        column.addView(row, margins(-1, 207, 0, top, 0, 0));
        return first;
    }

    private View card(Card data) {
        LinearLayout card = new LinearLayout(context);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(ui.px(24), ui.px(24), ui.px(24), ui.px(24));
        card.setBackground(ui.rounded(Ui.CARD, 22));
        card.setForeground(ui.focusRing(22, 4, Ui.LAVENDER, 4));
        card.setContentDescription(data.title);

        LinearLayout header = new LinearLayout(context);
        header.setGravity(Gravity.CENTER_VERTICAL);
        if (data.icon != null) {
            ImageView image = new ImageView(context);
            image.setImageDrawable(data.icon);
            image.setScaleType(ImageView.ScaleType.FIT_CENTER);
            header.addView(image, new LinearLayout.LayoutParams(ui.px(48), ui.px(48)));
        } else {
            FrameLayout chip = new FrameLayout(context);
            chip.setBackground(ui.rounded(0x29E6C8FF, 12));
            ImageView folder = icon(R.drawable.ic_folder, Ui.LILAC);
            chip.addView(folder, new FrameLayout.LayoutParams(ui.px(26), ui.px(26), Gravity.CENTER));
            header.addView(chip, new LinearLayout.LayoutParams(ui.px(48), ui.px(48)));
        }
        TextView kicker = ui.kicker(data.kicker, 14, Ui.BOLD, Ui.LABEL);
        header.addView(kicker, margins(-2, -2, 12, 0, 0, 0));
        card.addView(header);

        card.addView(ui.line(data.title, 28, Ui.EXTRABOLD, Ui.INK), margins(-1, -2, 0, 10, 0, 0));
        TextView subtitle = ui.text(data.subtitle, 16, Ui.REGULAR, Ui.MUTED);
        subtitle.setMaxLines(2);
        subtitle.setEllipsize(android.text.TextUtils.TruncateAt.END);
        subtitle.setLineSpacing(0, 1.4f);
        card.addView(subtitle, margins(-1, -2, 0, 10, 0, 0));

        ui.liftOnFocus(card, 0.5f, () -> kicker.setTextColor(card.hasFocus() ? Ui.LAVENDER : Ui.LABEL));
        card.setOnClickListener(v -> data.action.run());
        return card;
    }

    private TextView pill(String label, boolean primary, Runnable action) {
        TextView button = ui.line(label, primary ? 22 : 20, primary ? Ui.EXTRABOLD : Ui.BOLD,
                primary ? Ui.ON_LILAC : Ui.INK);
        button.setGravity(Gravity.CENTER_VERTICAL);
        button.setPadding(ui.px(primary ? 32 : 28), 0, ui.px(primary ? 32 : 28), 0);
        button.setBackground(ui.rounded(primary ? Ui.LILAC : 0x1FFFFFFF, 999));
        button.setForeground(ui.focusRing(32, 4, 0x73E6C8FF, 8));
        if (primary) {
            Drawable play = context.getDrawable(R.drawable.ic_play).mutate();
            play.setTint(Ui.ON_LILAC);
            play.setBounds(0, 0, ui.px(22), ui.px(22));
            button.setCompoundDrawables(play, null, null, null);
            button.setCompoundDrawablePadding(ui.px(12));
        }
        button.setFocusable(true);
        button.setFocusableInTouchMode(true);
        button.setOnClickListener(v -> action.run());
        return button;
    }

    private View tile(Tile data) {
        LinearLayout tile = new LinearLayout(context);
        tile.setOrientation(LinearLayout.VERTICAL);
        tile.setGravity(Gravity.BOTTOM);
        tile.setPadding(ui.px(14), ui.px(14), ui.px(14), ui.px(14));
        tile.setBackground(ui.rounded(Ui.CARD, 16));
        tile.setForeground(ui.focusRing(16, 3, Ui.LAVENDER, 3));
        tile.addView(ui.kicker(data.kicker, 13, Ui.BOLD, data.kickerColor));
        tile.addView(ui.line(data.title, 17, Ui.BOLD, Ui.INK), margins(-1, -2, 0, 2, 0, 0));
        if (data.meta != null) tile.addView(ui.line(data.meta, 14, Ui.REGULAR, Ui.MUTED), margins(-1, -2, 0, 2, 0, 0));
        tile.setFocusable(true);
        tile.setFocusableInTouchMode(true);
        tile.setOnClickListener(v -> data.action.run());
        return tile;
    }

    private View allFilesTile(Runnable action) {
        LinearLayout tile = new LinearLayout(context);
        tile.setOrientation(LinearLayout.VERTICAL);
        tile.setGravity(Gravity.CENTER);
        GradientDrawable dashed = new GradientDrawable();
        dashed.setCornerRadius(ui.px(16));
        dashed.setStroke(ui.px(2), 0x40FFFFFF, ui.px(6), ui.px(5));
        tile.setBackground(dashed);
        tile.setForeground(ui.focusRing(16, 3, Ui.LAVENDER, 3));
        tile.addView(icon(R.drawable.ic_folder, 0xFFC9C6D8), new LinearLayout.LayoutParams(ui.px(24), ui.px(24)));
        tile.addView(ui.line("Все файлы диска", 16, Ui.SEMIBOLD, 0xFFC9C6D8), margins(-2, -2, 0, 6, 0, 0));
        tile.setFocusable(true);
        tile.setFocusableInTouchMode(true);
        tile.setOnClickListener(v -> action.run());
        return tile;
    }

    private View footer() {
        LinearLayout footer = new LinearLayout(context);
        footer.setGravity(Gravity.CENTER);
        footer.addView(icon(R.drawable.ic_arrow_down, Ui.MUTED), new LinearLayout.LayoutParams(ui.px(24), ui.px(24)));
        footer.addView(ui.line("Вниз для просмотра остальных приложений", 15, Ui.REGULAR, Ui.MUTED),
                margins(-2, -2, 6, 0, 0, 0));
        return footer;
    }

    private TextClock clock(float size) {
        TextClock clock = new TextClock(context);
        clock.setFormat12Hour("HH:mm");
        clock.setFormat24Hour("HH:mm");
        clock.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, ui.px(size));
        clock.setTypeface(ui.font(Ui.EXTRABOLD));
        clock.setTextColor(Ui.INK);
        clock.setIncludeFontPadding(false);
        clock.setLetterSpacing(-0.01f);
        return clock;
    }

    private ImageView icon(int resource, int tint) {
        ImageView image = new ImageView(context);
        image.setImageResource(resource);
        image.setColorFilter(tint);
        image.setScaleType(ImageView.ScaleType.FIT_CENTER);
        return image;
    }

    private View spacer() {
        return new View(context);
    }

    /** Layout params in design pixels: width and height (-1 match, -2 wrap), then margins. */
    private LinearLayout.LayoutParams margins(int width, int height, float left, float top, float right, float bottom) {
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                width < 0 ? width : ui.px(width), height < 0 ? height : ui.px(height));
        params.setMargins(ui.px(left), ui.px(top), ui.px(right), ui.px(bottom));
        return params;
    }

    private static Drawable layers(Drawable... drawables) {
        return new LayerDrawable(drawables);
    }

    private static GradientDrawable gradient(GradientDrawable.Orientation orientation, int rgb,
                                             float start, float middle, float end) {
        return new GradientDrawable(orientation, new int[]{alpha(rgb, start), alpha(rgb, middle), alpha(rgb, end)});
    }

    private static int alpha(int rgb, float opacity) {
        return (Math.round(opacity * 255) << 24) | (rgb & 0xFFFFFF);
    }

    static String time(int milliseconds) {
        int seconds = milliseconds / 1000;
        int hours = seconds / 3600;
        return hours > 0 ? String.format(Locale.ROOT, "%d:%02d:%02d", hours, seconds / 60 % 60, seconds % 60)
                : String.format(Locale.ROOT, "%02d:%02d", seconds / 60, seconds % 60);
    }
}
