package ru.vida.launcher;

import android.content.Context;
import android.content.res.AssetFileDescriptor;
import android.graphics.Matrix;
import android.graphics.SurfaceTexture;
import android.media.MediaPlayer;
import android.view.Surface;
import android.view.TextureView;

/** Silent looping background video, cropped to fill the screen like CSS object-fit: cover. */
final class VideoBackground extends TextureView implements TextureView.SurfaceTextureListener {
    private final int resource;
    private MediaPlayer player;
    private Surface surface;
    private boolean wanted;
    private int videoWidth;
    private int videoHeight;

    VideoBackground(Context context, int resource) {
        super(context);
        this.resource = resource;
        setOpaque(false);
        setSurfaceTextureListener(this);
        setFocusable(false);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
    }

    void play() {
        wanted = true;
        if (player != null) player.start();
        else if (surface != null) prepare();
    }

    void pause() {
        wanted = false;
        if (player != null && player.isPlaying()) player.pause();
    }

    void release() {
        wanted = false;
        if (player != null) {
            player.release();
            player = null;
        }
    }

    private void prepare() {
        try (AssetFileDescriptor file = getResources().openRawResourceFd(resource)) {
            MediaPlayer created = new MediaPlayer();
            created.setDataSource(file.getFileDescriptor(), file.getStartOffset(), file.getLength());
            created.setSurface(surface);
            created.setLooping(true);
            created.setVolume(0f, 0f);
            created.setOnVideoSizeChangedListener((mp, width, height) -> {
                videoWidth = width;
                videoHeight = height;
                crop();
            });
            created.setOnPreparedListener(mp -> {
                if (wanted) mp.start();
            });
            created.setOnErrorListener((mp, what, extra) -> {
                // The background stays a plain colour when the decoder is busy or missing.
                release();
                return true;
            });
            created.prepareAsync();
            player = created;
        } catch (java.io.IOException | RuntimeException unavailable) {
            player = null;
        }
    }

    private void crop() {
        int width = getWidth();
        int height = getHeight();
        if (width == 0 || height == 0 || videoWidth == 0 || videoHeight == 0) return;
        float scale = Math.max(width / (float) videoWidth, height / (float) videoHeight);
        Matrix matrix = new Matrix();
        matrix.setScale(videoWidth * scale / width, videoHeight * scale / height, width / 2f, height / 2f);
        setTransform(matrix);
    }

    @Override protected void onSizeChanged(int width, int height, int oldWidth, int oldHeight) {
        super.onSizeChanged(width, height, oldWidth, oldHeight);
        crop();
    }

    @Override public void onSurfaceTextureAvailable(SurfaceTexture texture, int width, int height) {
        surface = new Surface(texture);
        if (wanted) prepare();
    }

    @Override public void onSurfaceTextureSizeChanged(SurfaceTexture texture, int width, int height) {
        crop();
    }

    @Override public boolean onSurfaceTextureDestroyed(SurfaceTexture texture) {
        release();
        if (surface != null) surface.release();
        surface = null;
        return true;
    }

    @Override public void onSurfaceTextureUpdated(SurfaceTexture texture) {}
}
