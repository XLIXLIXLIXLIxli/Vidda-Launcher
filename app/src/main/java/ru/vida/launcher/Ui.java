package ru.vida.launcher;

import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.StateListDrawable;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.TextView;
import java.util.HashMap;
import java.util.Map;

/**
 * Palette, type and focus styling of the scene design. Sizes are given in pixels of the
 * 1280×720 design frame and scaled to the real screen, so the layout matches the mockups
 * whatever density the projector reports.
 */
final class Ui {
    static final int INK = 0xFFF4F1EA;
    static final int MUTED = 0xFFB9B6C8;
    static final int SOFT = 0xFFD7D3E6;
    static final int LABEL = 0xFFE8E5F2;
    static final int LAVENDER = 0xFFC4B5FF;
    static final int LILAC = 0xFFE6C8FF;
    static final int ON_LILAC = 0xFF1A1630;
    static final int NIGHT = 0xFF0C0820;
    static final int CARD = 0x991A143A;
    static final int CHIP = 0x14FFFFFF;
    static final int TRACK = 0x26FFFFFF;

    static final int REGULAR = 400;
    static final int SEMIBOLD = 600;
    static final int BOLD = 700;
    static final int EXTRABOLD = 800;

    private static final Map<Integer, Typeface> FONTS = new HashMap<>();
    private final Context context;
    private final float scale;

    Ui(Context context) {
        this.context = context;
        android.util.DisplayMetrics metrics = context.getResources().getDisplayMetrics();
        int width = Math.max(metrics.widthPixels, metrics.heightPixels);
        int height = Math.min(metrics.widthPixels, metrics.heightPixels);
        scale = Math.min(width / 1280f, height / 720f);
    }

    int px(float design) {
        return Math.round(design * scale);
    }

    /**
     * Manrope from assets/fonts when it is bundled (Manrope-Regular.ttf, -SemiBold, -Bold,
     * -ExtraBold), otherwise the closest system weight.
     */
    Typeface font(int weight) {
        Typeface cached = FONTS.get(weight);
        if (cached != null) return cached;
        String file = weight >= EXTRABOLD ? "ExtraBold" : weight >= BOLD ? "Bold"
                : weight >= SEMIBOLD ? "SemiBold" : "Regular";
        Typeface typeface;
        try {
            typeface = Typeface.createFromAsset(context.getAssets(), "fonts/Manrope-" + file + ".ttf");
        } catch (RuntimeException missing) {
            if (android.os.Build.VERSION.SDK_INT >= 28) {
                typeface = Typeface.create(Typeface.SANS_SERIF, weight, false);
            } else {
                typeface = weight >= EXTRABOLD ? Typeface.create("sans-serif-black", Typeface.NORMAL)
                        : weight >= BOLD ? Typeface.create("sans-serif", Typeface.BOLD)
                        : weight >= SEMIBOLD ? Typeface.create("sans-serif-medium", Typeface.NORMAL)
                        : Typeface.SANS_SERIF;
            }
        }
        FONTS.put(weight, typeface);
        return typeface;
    }

    TextView text(CharSequence value, float size, int weight, int color) {
        TextView view = new TextView(context);
        view.setText(value);
        view.setTextSize(TypedValue.COMPLEX_UNIT_PX, size * scale);
        view.setTypeface(font(weight));
        view.setTextColor(color);
        view.setIncludeFontPadding(false);
        return view;
    }

    TextView line(CharSequence value, float size, int weight, int color) {
        TextView view = text(value, size, weight, color);
        view.setSingleLine(true);
        view.setEllipsize(TextUtils.TruncateAt.END);
        return view;
    }

    /** Uppercase label with the 0.04em tracking used for kickers. */
    TextView kicker(CharSequence value, float size, int weight, int color) {
        TextView view = line(value.toString().toUpperCase(new java.util.Locale("ru")), size, weight, color);
        view.setLetterSpacing(0.04f);
        return view;
    }

    GradientDrawable rounded(int color, float radius) {
        GradientDrawable drawable = new GradientDrawable();
        drawable.setColor(color);
        drawable.setCornerRadius(px(radius));
        return drawable;
    }

    /** Focus ring drawn as a foreground so it does not shift the content. */
    StateListDrawable focusRing(float radius, float width, int color, float inset) {
        GradientDrawable ring = new GradientDrawable();
        ring.setColor(Color.TRANSPARENT);
        ring.setCornerRadius(px(radius + inset));
        ring.setStroke(px(width), color);
        android.graphics.drawable.InsetDrawable outside =
                new android.graphics.drawable.InsetDrawable(ring, -px(inset));
        StateListDrawable states = new StateListDrawable();
        states.addState(new int[]{android.R.attr.state_focused}, outside);
        states.addState(new int[]{android.R.attr.state_pressed}, outside);
        states.addState(new int[]{}, new android.graphics.drawable.ColorDrawable(Color.TRANSPARENT));
        return states;
    }

    /** Lift a focused card by 4% from its bottom edge, as in the mockups. */
    void liftOnFocus(View view, float pivotX, Runnable onChange) {
        view.setFocusable(true);
        view.setFocusableInTouchMode(true);
        view.setOnFocusChangeListener((target, focused) -> {
            target.setPivotX(target.getWidth() * pivotX);
            target.setPivotY(target.getHeight());
            target.animate().scaleX(focused ? 1.04f : 1f).scaleY(focused ? 1.04f : 1f)
                    .translationZ(focused ? px(24) : 0).setDuration(140).start();
            if (onChange != null) onChange.run();
        });
    }

    /** Round 44px icon button of the top bar. */
    android.widget.ImageButton iconButton(int icon, String description, int background, int tint) {
        android.widget.ImageButton button = new android.widget.ImageButton(context);
        button.setImageResource(icon);
        button.setColorFilter(tint);
        button.setScaleType(android.widget.ImageView.ScaleType.CENTER_INSIDE);
        button.setPadding(px(12), px(12), px(12), px(12));
        button.setContentDescription(description);
        GradientDrawable circle = new GradientDrawable();
        circle.setShape(GradientDrawable.OVAL);
        circle.setColor(background);
        button.setBackground(circle);
        if (android.os.Build.VERSION.SDK_INT >= 23) button.setForeground(focusRing(22, 3, LAVENDER, 3));
        button.setFocusable(true);
        return button;
    }

    /** Thin progress bar: a track with a filled share. */
    View progress(float fraction, float height, int fill) {
        android.widget.FrameLayout track = new android.widget.FrameLayout(context);
        track.setBackground(rounded(TRACK, 999));
        View bar = new View(context);
        bar.setBackground(rounded(fill, 999));
        track.addView(bar, new android.widget.FrameLayout.LayoutParams(0, -1, Gravity.START));
        float share = Math.max(0f, Math.min(1f, fraction));
        track.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> {
            int width = Math.round((r - l) * share);
            if (bar.getLayoutParams().width != width) {
                bar.getLayoutParams().width = width;
                bar.post(bar::requestLayout);
            }
        });
        return track;
    }

}
