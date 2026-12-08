package app.tumbal;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Rect;
import android.view.View;

/** Latar menu: gambar kotak diskalakan sesuai lebar, zoom pelan. */
final class ArtView extends View {
    private Bitmap bm;
    private final Paint p = new Paint();
    private final Rect src = new Rect(), dst = new Rect();
    private final long t0 = System.nanoTime();

    ArtView(Context c, int res) {
        super(c);
        try {
            BitmapFactory.Options o = new BitmapFactory.Options();
            o.inScaled = false;
            o.inPreferredConfig = Bitmap.Config.ARGB_8888;
            bm = BitmapFactory.decodeResource(c.getResources(), res, o);
        } catch (Throwable e) {
            bm = null;
        }
        p.setFilterBitmap(true);
    }

    @Override
    protected void onDraw(Canvas c) {
        c.drawColor(0xFF050203);
        if (bm == null) return;
        int w = getWidth();
        float t = (System.nanoTime() - t0) / 1e9f;
        float k = 1f + 0.04f * (0.5f + 0.5f * (float) Math.sin(t * 0.45f));
        int sw = Math.round(w * k);
        int left = (w - sw) / 2;
        src.set(0, 0, bm.getWidth(), bm.getHeight());
        dst.set(left, 0, left + sw, sw);
        c.drawBitmap(bm, src, dst, p);
        postInvalidateOnAnimation();
    }
}
