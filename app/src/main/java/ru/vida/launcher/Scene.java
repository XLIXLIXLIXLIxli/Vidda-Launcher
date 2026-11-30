package ru.vida.launcher;

import android.content.SharedPreferences;
import java.util.Calendar;

/** Time-of-day scenes of the home screen and the schedule that picks one. */
enum Scene {
    MORNING("Утро"), DAY("День"), EVENING("Вечер");

    final String title;

    Scene(String title) {
        this.title = title;
    }

    static final String MORNING_START = "sceneMorningStart";
    static final String DAY_START = "sceneDayStart";
    static final String EVENING_START = "sceneEveningStart";
    static final String EVENING_END = "sceneEveningEnd";

    static int morningStart(SharedPreferences preferences) { return preferences.getInt(MORNING_START, 7); }
    static int dayStart(SharedPreferences preferences) { return preferences.getInt(DAY_START, 11); }
    static int eveningStart(SharedPreferences preferences) { return preferences.getInt(EVENING_START, 21); }
    static int eveningEnd(SharedPreferences preferences) { return preferences.getInt(EVENING_END, 2); }

    /** The scheduled scene. Night hours between the end of evening and morning show the day scene. */
    static Scene scheduled(SharedPreferences preferences, int hour) {
        if (inRange(hour, eveningStart(preferences), eveningEnd(preferences))) return EVENING;
        if (inRange(hour, morningStart(preferences), dayStart(preferences))) return MORNING;
        return DAY;
    }

    static Scene scheduled(SharedPreferences preferences) {
        return scheduled(preferences, Calendar.getInstance().get(Calendar.HOUR_OF_DAY));
    }

    /** Milliseconds of the next hour at which the scheduled scene may change. */
    static long nextBoundary(SharedPreferences preferences, long now) {
        Calendar calendar = Calendar.getInstance();
        calendar.setTimeInMillis(now);
        int[] hours = {morningStart(preferences), dayStart(preferences),
                eveningStart(preferences), eveningEnd(preferences)};
        long best = Long.MAX_VALUE;
        for (int hour : hours) {
            Calendar candidate = (Calendar) calendar.clone();
            candidate.set(Calendar.HOUR_OF_DAY, hour);
            candidate.set(Calendar.MINUTE, 0);
            candidate.set(Calendar.SECOND, 0);
            candidate.set(Calendar.MILLISECOND, 0);
            if (candidate.getTimeInMillis() <= now) candidate.add(Calendar.DAY_OF_MONTH, 1);
            best = Math.min(best, candidate.getTimeInMillis());
        }
        return best;
    }

    private static boolean inRange(int hour, int start, int end) {
        if (start == end) return false;
        return start < end ? hour >= start && hour < end : hour >= start || hour < end;
    }
}
