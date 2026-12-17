package ru.vida.launcher;

import android.graphics.*;
import android.graphics.drawable.Drawable;
import android.text.TextUtils;
import android.util.TypedValue;
import android.widget.*;
import org.json.JSONObject;

public final class MorningArt extends Drawable {
    private final Bitmap art;
    private final Paint paint = new Paint(Paint.FILTER_BITMAP_FLAG);
    private final Matrix crop = new Matrix();
    private Shader shade;

    private MorningArt(Bitmap art) { this.art = art; }

    @Override protected void onBoundsChange(Rect bounds) {
        float w = bounds.width(), h = bounds.height();
        float scale = Math.max(w / art.getWidth(), h / art.getHeight());
        crop.setScale(scale, scale);
        crop.postTranslate((w-art.getWidth()*scale)/2, (h-art.getHeight()*scale)/2);
        Shader side = new LinearGradient(0,0,w,0,
                new int[]{0xf5090a1c,0xce0c1025,0x26070918,0x10070918},
                new float[]{0,0.35f,0.72f,1}, Shader.TileMode.CLAMP);
        Shader bottom = new LinearGradient(0,0,0,h,
                new int[]{0x95070719,0x00070719,0x00070719,0xe909091b,0xff09091b},
                new float[]{0,0.23f,0.54f,0.81f,1}, Shader.TileMode.CLAMP);
        shade = new ComposeShader(side,bottom,PorterDuff.Mode.SRC_OVER);
    }

    @Override public void draw(Canvas canvas) {
        paint.setShader(null);
        canvas.drawBitmap(art,crop,paint);
        paint.setShader(shade);
        canvas.drawRect(getBounds(),paint);
    }
    @Override public void setAlpha(int alpha) { paint.setAlpha(alpha); invalidateSelf(); }
    @Override public void setColorFilter(ColorFilter filter) { paint.setColorFilter(filter); invalidateSelf(); }
    @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }

    public static void bind(LinearLayout root, String file, String folder, int position, int duration) {
        Poster.load(root,file,folder,new MorningArt.Info(root,position,duration));
    }

    static final class Info {
        final LinearLayout root;
        final TextView title, metadata;
        final int position, duration;
        Info(LinearLayout root, int position, int duration) {
            this.root = root;
            this.position = position;
            this.duration = duration;
            title = (TextView)root.getChildAt(3);
            metadata = (TextView)root.getChildAt(4);
        }

        void show(String name, String episode, String year) {
            title.setText(name);
            String details = episode.replaceFirst("^С([0-9]+)", "Сезон $1").replace("Серия ", "серия ");
            if (!year.isEmpty()) details = join(details, year);
            if (duration > 0) {
                int minutes = Math.max(1, (duration - position + 59999) / 60000);
                details = join(details, (position >= 1000 ? "Осталось " : "") + minutes + " мин");
            }
            metadata.setText(details);
        }

        String join(String a, String b) { return a.isEmpty() ? b : a + "  ·  " + b; }

        void apply(Bitmap image, JSONObject data, String episode) {
            root.setBackground(new MorningArt(image));
            show(data.optString("title"), episode, data.optString("year"));
            if (root.getWidth() == 0) return;
            int width = root.getWidth();
            title.setMaxWidth((int)(width * .60f));
            title.getLayoutParams().width = (int)(width * .60f);
            float measured = title.getPaint().measureText(title.getText().toString());
            if (measured > width * .59f) {
                title.setTextSize(TypedValue.COMPLEX_UNIT_PX,
                        title.getTextSize() * Math.max(.65f, width * .59f / measured));
            }
            String overview = data.optString("overview").trim();
            if (overview.isEmpty()) return;
            TextView description = new TextView(root.getContext());
            int stop = overview.indexOf(". ");
            if (stop >= 50 && stop < 115) overview = overview.substring(0, stop + 1);
            description.setText(overview.replace('\n',' '));
            description.setTextSize(TypedValue.COMPLEX_UNIT_PX, width * .0145f);
            description.setTextColor(0xffe1dfef);
            description.setLineSpacing(0,1.12f);
            description.setMaxLines(2);
            description.setEllipsize(TextUtils.TruncateAt.END);
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams((int)(width*.49f),-2);
            params.topMargin = width / 100;
            root.addView(description,5,params);
        }
    }
}
