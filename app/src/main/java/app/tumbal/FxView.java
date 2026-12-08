package app.tumbal;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.view.View;

import java.util.Random;

/** Efek visual menu: hujan, bintik, pita glitch, kedip merah. */
final class FxView extends View {
    private final Paint p = new Paint();
    private final Random r = new Random();
    private final float[] rx = new float[60], ry = new float[60], rs = new float[60];
    private long t0 = System.nanoTime();
    private float glitchT, flick;

    FxView(Context c) {
        super(c);
        for (int i = 0; i < rx.length; i++) {
            rx[i] = r.nextFloat();
            ry[i] = r.nextFloat();
            rs[i] = 0.6f + r.nextFloat();
        }
    }

    @Override
    protected void onDraw(Canvas c) {
        int w = getWidth(), h = getHeight();
        float t = (System.nanoTime() - t0) / 1e9f;
        p.setStyle(Paint.Style.FILL);
        p.setColor(0x44A8B8C8);
        for (int i = 0; i < rx.length; i++) {
            float y = (ry[i] + t * 0.9f * rs[i]) % 1f;
            float x = (rx[i] + y * 0.06f) % 1f;
            c.drawRect(x * w, y * h, x * w + 2, y * h + h * 0.035f, p);
        }
        // kedip merah
        if (r.nextInt(90) == 0) flick = 1f;
        flick *= 0.9f;
        if (flick > 0.02f) {
            p.setColor(((int) (flick * 46f) << 24) | 0x00A01010);
            c.drawRect(0, 0, w, h, p);
        }
        // pita glitch
        if (r.nextInt(140) == 0) glitchT = 0.18f;
        if (glitchT > 0f) {
            glitchT -= 0.016f;
            for (int i = 0; i < 3; i++) {
                float y = r.nextFloat() * h;
                p.setColor(0x33FFFFFF);
                c.drawRect(0, y, w, y + 3 + r.nextInt(10), p);
                p.setColor(0x44A01010);
                c.drawRect(r.nextInt(w / 3), y + 6, w, y + 9, p);
            }
        }
        // garis scan
        p.setColor(0x16000000);
        for (int y = 0; y < h; y += 4) c.drawRect(0, y, w, y + 2, p);
        // bintik
        p.setColor(0x22FFFFFF);
        for (int i = 0; i < 40; i++) c.drawRect(r.nextInt(w), r.nextInt(h), 0, 0, p);
        for (int i = 0; i < 40; i++) {
            int x = r.nextInt(w), y = r.nextInt(h);
            c.drawRect(x, y, x + 2, y + 2, p);
        }
        postInvalidateOnAnimation();
    }
}
