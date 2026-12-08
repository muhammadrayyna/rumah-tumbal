package app.tumbal;

import android.content.Context;
import android.content.res.AssetFileDescriptor;
import android.graphics.Matrix;
import android.graphics.SurfaceTexture;
import android.media.MediaPlayer;
import android.view.Surface;
import android.view.TextureView;

/** Memutar video res/raw memenuhi layar (dipotong di tepi). done dipanggil sekali. */
final class VideoView extends TextureView implements TextureView.SurfaceTextureListener {
    private final int raw;
    private final float vol;
    private Runnable done;
    private MediaPlayer mp;
    private Surface surface;
    private int vw, vh;

    VideoView(Context c, int rawId, float volume, Runnable onDone) {
        super(c);
        raw = rawId;
        vol = volume;
        done = onDone;
        setSurfaceTextureListener(this);
    }

    private void finish() {
        Runnable d = done;
        done = null;
        if (d != null) d.run();
    }

    private void crop() {
        int w = getWidth(), h = getHeight();
        if (vw == 0 || vh == 0 || w == 0 || h == 0) return;
        float va = vw / (float) vh, ra = w / (float) h;
        float sx = 1f, sy = 1f;
        if (ra > va) sy = ra / va;
        else sx = va / ra;
        Matrix m = new Matrix();
        m.setScale(sx, sy, w / 2f, h / 2f);
        setTransform(m);
    }

    @Override
    public void onSurfaceTextureAvailable(SurfaceTexture st, int w, int h) {
        try {
            mp = new MediaPlayer();
            AssetFileDescriptor fd = getResources().openRawResourceFd(raw);
            mp.setDataSource(fd.getFileDescriptor(), fd.getStartOffset(), fd.getLength());
            fd.close();
            surface = new Surface(st);
            mp.setSurface(surface);
            mp.setVolume(vol, vol);
            mp.setOnVideoSizeChangedListener((m, a, b) -> {
                vw = a;
                vh = b;
                crop();
            });
            mp.setOnPreparedListener(m -> {
                vw = m.getVideoWidth();
                vh = m.getVideoHeight();
                crop();
                m.start();
            });
            mp.setOnCompletionListener(m -> finish());
            mp.setOnErrorListener((m, a, b) -> {
                finish();
                return true;
            });
            mp.prepareAsync();
        } catch (Exception e) {
            finish();
        }
    }

    @Override
    public void onSurfaceTextureSizeChanged(SurfaceTexture st, int w, int h) {
        crop();
    }

    @Override
    public boolean onSurfaceTextureDestroyed(SurfaceTexture st) {
        release();
        return true;
    }

    @Override
    public void onSurfaceTextureUpdated(SurfaceTexture st) {
    }

    void release() {
        try {
            if (mp != null) {
                mp.release();
                mp = null;
            }
            if (surface != null) {
                surface.release();
                surface = null;
            }
        } catch (Throwable e) {
            // abaikan
        }
    }

    void skip() {
        release();
        finish();
    }
}
