package ru.vida.launcher;

import android.content.Context;
import android.content.SharedPreferences;
import android.widget.TextView;
import java.io.*;
import java.util.*;

public final class EveningTitles {
    private static final List<String> titles = new ArrayList<>();

    public static String next(Context context) {
        if (titles.isEmpty()) {
            try (BufferedReader reader = new BufferedReader(new InputStreamReader(
                    context.getAssets().open("evening.txt"), "UTF-8"))) {
                String line;
                while ((line = reader.readLine()) != null) titles.add(line);
            } catch (IOException error) {
                titles.clear();
                return "Что смотрим перед сном?";
            }
        }
        SharedPreferences prefs = context.getSharedPreferences("evening_titles", Context.MODE_PRIVATE);
        Set<String> used = new HashSet<>(prefs.getStringSet("used", Collections.emptySet()));
        List<String> choices = new ArrayList<>(titles);
        choices.removeAll(used);
        if (choices.isEmpty()) {
            used.clear();
            choices.addAll(titles);
            choices.remove(prefs.getString("last", ""));
        }
        String title = choices.get(new Random().nextInt(choices.size()));
        used.add(title);
        prefs.edit().putStringSet("used", used).putString("last", title).apply();
        return title;
    }

    public static void fit(TextView label) {
        label.addOnLayoutChangeListener(new android.view.View.OnLayoutChangeListener() {
            public void onLayoutChange(android.view.View view, int l, int t, int r, int b,
                                       int oldL, int oldT, int oldR, int oldB) {
                int width = r - l - label.getCompoundPaddingLeft() - label.getCompoundPaddingRight();
                if (width <= 0) return;
                label.removeOnLayoutChangeListener(this);
                float measured = label.getPaint().measureText(label.getText().toString());
                if (measured > width) {
                    label.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX,
                            label.getTextSize() * (width - 1) / measured);
                }
            }
        });
    }
}
