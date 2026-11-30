package ru.vida.launcher;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.SharedPreferences;
import android.media.MediaPlayer;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.Toast;
import android.widget.VideoView;
import java.util.Locale;

public final class UsbPlayerActivity extends Activity {
    private final Handler handler = new Handler(Looper.getMainLooper());
    private VideoView video;
    private MediaPlayer mediaPlayer;
    private SharedPreferences state;
    private String key;
    private boolean ready;
    private boolean finished;
    private boolean foreground;
    private int restorePosition;
    private final Runnable checkpoint = new Runnable() {
        @Override public void run() {
            savePosition();
            handler.postDelayed(this, 5000);
        }
    };

    @Override protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        Uri uri = getIntent().getData();
        if (uri == null) {
            finish();
            return;
        }
        key = uri.toString();
        state = UsbVideos.state(this);
        restorePosition = state.getInt("position:" + key, 0);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_FULLSCREEN
                | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY);
        FrameLayout frame = new FrameLayout(this);
        frame.setBackgroundColor(android.graphics.Color.BLACK);
        video = new VideoView(this);
        frame.addView(video, new FrameLayout.LayoutParams(-1, -1, Gravity.CENTER));
        setContentView(frame);
        video.setOnPreparedListener(player -> {
            mediaPlayer = player;
            preferRussianAudio(player);
            int duration = player.getDuration();
            if (duration > 0) state.edit().putInt("duration:" + key, duration).apply();
            if (restorePosition > 0 && (duration <= 0 || restorePosition < duration)) {
                player.setOnSeekCompleteListener(seeker -> {
                    seeker.setOnSeekCompleteListener(null);
                    startPreparedPlayback();
                });
                seekTo(restorePosition);
            } else {
                startPreparedPlayback();
            }
        });
        video.setOnCompletionListener(player -> {
            finished = true;
            state.edit().putString("last", key).putBoolean("done:" + key, true)
                    .remove("position:" + key).apply();
            finish();
        });
        video.setOnErrorListener((player, what, extra) -> {
            savePosition();
            finished = true;
            new AlertDialog.Builder(this).setMessage("Не удалось воспроизвести видео. Проверьте диск и формат файла.")
                    .setPositiveButton("Закрыть", (dialog, which) -> finish())
                    .setOnCancelListener(dialog -> finish()).show();
            return true;
        });
        video.setVideoURI(uri);
    }

    private void startPreparedPlayback() {
        if (finished) return;
        ready = true;
        if (foreground) video.start();
    }

    private void preferRussianAudio(MediaPlayer player) {
        int audioType = MediaPlayer.TrackInfo.MEDIA_TRACK_TYPE_AUDIO;
        try {
            MediaPlayer.TrackInfo[] tracks = player.getTrackInfo();
            int current = player.getSelectedTrack(audioType);
            if (current >= 0 && current < tracks.length && isRussianAudio(tracks[current])) {
                showRussianAudio();
                return;
            }
            for (int index = 0; index < tracks.length; index++) {
                if (!isRussianAudio(tracks[index])) continue;
                player.selectTrack(index);
                if (player.getSelectedTrack(audioType) == index) {
                    showRussianAudio();
                }
                return;
            }
        } catch (IllegalArgumentException | IllegalStateException unsupported) {
            // Some device players expose alternate tracks but cannot switch between them.
        }
    }

    private void showRussianAudio() {
        Toast.makeText(this, "Русская аудиодорожка", Toast.LENGTH_SHORT).show();
    }

    private static boolean isRussianAudio(MediaPlayer.TrackInfo track) {
        if (track.getTrackType() != MediaPlayer.TrackInfo.MEDIA_TRACK_TYPE_AUDIO) return false;
        String language = track.getLanguage();
        if (language == null) return false;
        String code = language.trim().toLowerCase(Locale.ROOT).split("[-_]", 2)[0];
        return "ru".equals(code) || "rus".equals(code);
    }

    private void seekTo(int position) {
        if (Build.VERSION.SDK_INT >= 26) {
            mediaPlayer.seekTo(position, MediaPlayer.SEEK_CLOSEST);
        } else {
            video.seekTo(position);
        }
    }

    private void savePosition() {
        if (!ready || finished) return;
        int position = video.getCurrentPosition();
        if (position <= 0) return;
        restorePosition = position;
        state.edit().putString("last", key).putInt("position:" + key, position)
                .putBoolean("done:" + key, false).apply();
    }

    @Override protected void onResume() {
        super.onResume();
        foreground = true;
        if (ready && !finished) video.start();
        handler.postDelayed(checkpoint, 5000);
    }

    @Override protected void onPause() {
        foreground = false;
        handler.removeCallbacks(checkpoint);
        if (video != null) {
            savePosition();
            if (ready && !finished) video.pause();
        }
        super.onPause();
    }

    @Override public boolean dispatchKeyEvent(KeyEvent event) {
        int keyCode = event.getKeyCode();
        boolean toggle = keyCode == KeyEvent.KEYCODE_DPAD_CENTER || keyCode == KeyEvent.KEYCODE_ENTER
                || keyCode == KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE;
        boolean seek = keyCode == KeyEvent.KEYCODE_DPAD_LEFT || keyCode == KeyEvent.KEYCODE_DPAD_RIGHT;
        if (ready && !finished && (toggle || seek)) {
            if (event.getAction() == KeyEvent.ACTION_DOWN && event.getRepeatCount() == 0) {
                if (toggle) {
                    if (video.isPlaying()) {
                        video.pause();
                        savePosition();
                        Toast.makeText(this, "Пауза", Toast.LENGTH_SHORT).show();
                    } else video.start();
                } else {
                    int position = video.getCurrentPosition() + (keyCode == KeyEvent.KEYCODE_DPAD_LEFT ? -10000 : 10000);
                    int duration = video.getDuration();
                    seekTo(Math.max(0, duration > 0 ? Math.min(position, duration - 1) : position));
                }
            }
            return true;
        }
        return super.dispatchKeyEvent(event);
    }

    @Override protected void onDestroy() {
        handler.removeCallbacks(checkpoint);
        if (video != null) video.stopPlayback();
        super.onDestroy();
    }
}
