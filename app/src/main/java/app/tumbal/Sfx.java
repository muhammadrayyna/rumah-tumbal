package app.tumbal;

import android.media.AudioFormat;
import android.media.AudioManager;
import android.media.AudioTrack;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Map;
import java.util.Random;
import java.util.concurrent.ConcurrentLinkedQueue;

/** Mixer suara buatan kode: musik, ambient ruangan, langkah kaki, dan efek. */
final class Sfx {
    private static final int SR = 22050;
    static final int M_MENU = 0, M_CALM = 1, M_TENSE = 2, M_DAWN = 3;
    static final int A_ROOM = 0, A_WIND = 1, A_RAIN = 2, A_CAVE = 3, A_KITCHEN = 4;

    private static final class Slot {
        short[] buf;
        int pos;
        float g, tg;
    }

    private static final class Shot {
        short[] d;
        int pos;
        float g;
    }

    private final Slot[] mus = {new Slot(), new Slot()};
    private final Slot[] amb = {new Slot(), new Slot()};
    private final Slot heart = new Slot(), clock = new Slot();
    private final short[][] musicBuf = new short[4][];
    private final short[][] ambBuf = new short[5][];
    private final Map<String, short[]> shots = new HashMap<>();
    private final ConcurrentLinkedQueue<Shot> pending = new ConcurrentLinkedQueue<>();
    private final ArrayList<Shot> active = new ArrayList<>();
    private final Random rnd = new Random(11);

    private volatile boolean ready, running, paused;
    private Thread thread;
    private AudioTrack track;

    // keadaan yang diminta
    private volatile int wantMusic = M_MENU, wantAmb = A_WIND, curLoc = 0, curMood = 0;
    private volatile boolean wantClock, wantHeart;
    private volatile float duck;
    private int curMusic = -1, curAmb = -1;
    private float nextEvt = 6f;

    // ===== pembuatan bunyi =====
    private static short[] toS(float[] a, float peak) {
        float mx = 0.0001f;
        for (float v : a) mx = Math.max(mx, Math.abs(v));
        float k = 32000f * peak / mx;
        short[] o = new short[a.length];
        for (int i = 0; i < a.length; i++) o[i] = (short) (a[i] * k);
        return o;
    }

    private float[] lpNoise(int n, float k, float amp) {
        float[] o = new float[n];
        float y = 0;
        for (int i = 0; i < n; i++) {
            y += ((rnd.nextFloat() - 0.5f) * 2f - y) * k;
            o[i] = y * amp;
        }
        return o;
    }

    private static void echo(float[] a, double[] delays, float[] g) {
        int n = a.length;
        float[] o = a.clone();
        for (int k = 0; k < delays.length; k++) {
            int d = (int) (delays[k] * SR);
            for (int i = 0; i < n; i++) o[i] += a[((i - d) % n + n) % n] * g[k];
        }
        System.arraycopy(o, 0, a, 0, n);
    }

    private static void note(float[] buf, double t0, double f, double amp, double dur, boolean box) {
        int n = buf.length, s = (int) (t0 * SR), len = (int) (dur * SR);
        for (int j = 0; j < len; j++) {
            double t = j / (double) SR;
            double v;
            if (box) {
                v = Math.sin(2 * Math.PI * f * t) * Math.exp(-t * 2.2)
                        + 0.35 * Math.sin(2 * Math.PI * f * 2.76 * t) * Math.exp(-t * 6.0)
                        + 0.15 * Math.sin(2 * Math.PI * f * 5.4 * t) * Math.exp(-t * 11.0);
            } else {
                v = Math.sin(2 * Math.PI * f * t) * Math.exp(-t * 1.5)
                        + 0.4 * Math.sin(4 * Math.PI * f * t) * Math.exp(-t * 4.0)
                        + 0.15 * Math.sin(6 * Math.PI * f * t) * Math.exp(-t * 7.0);
            }
            v *= amp * Math.min(1.0, t * 300);
            buf[(s + j) % n] += (float) v;
        }
    }

    private short[] genMenu() {
        double secs = 24;
        int n = (int) (SR * secs);
        float[] a = new float[n], m = new float[n];
        double[] mel = {587.3, 698.5, 880, 783.99, 698.5, 659.3, 587.3, 554.4, 587.3, 698.5, 932.3, 880, 783.99, 698.5, 659.3, 0};
        for (int i = 0; i < 32; i++) {
            double f = mel[i % mel.length];
            if (f > 0) {
                note(m, i * 0.75, f, 0.22, 2.4, true);
                note(m, i * 0.75, f * 1.006, 0.12, 2.4, true);
            }
        }
        echo(m, new double[]{0.19, 0.37, 0.61}, new float[]{0.45f, 0.3f, 0.2f});
        for (int i = 0; i < n; i++) {
            double t = i / (double) SR;
            double d = 0.30 * Math.sin(2 * Math.PI * (1760.0 / secs) * t) + 0.22 * Math.sin(2 * Math.PI * (2640.0 / secs) * t)
                    + 0.08 * Math.sin(2 * Math.PI * (5280.0 / secs) * t) * (0.5 + 0.5 * Math.sin(2 * Math.PI * t / 12.0));
            a[i] = (float) d * 0.5f + m[i];
        }
        return toS(a, 0.6f);
    }

    private short[] genCalm() {
        double secs = 32;
        int n = (int) (SR * secs);
        float[] a = new float[n], p = new float[n];
        Random r = new Random(41);
        double[] fs = {293.66, 349.23, 220, 277.18, 174.61, 440, 261.63};
        for (int i = 0; i < 9; i++) note(p, 1.5 + i * 3.4 + r.nextDouble() * 1.2, fs[r.nextInt(fs.length)], 0.3, 4.5, false);
        echo(p, new double[]{0.23, 0.41, 0.67}, new float[]{0.5f, 0.35f, 0.25f});
        for (int i = 0; i < n; i++) {
            double t = i / (double) SR;
            double lfo = 0.5 + 0.5 * Math.sin(2 * Math.PI * t / 16.0);
            double d = 0.35 * Math.sin(2 * Math.PI * (1170.0 / secs) * t) + 0.28 * Math.sin(2 * Math.PI * (1760.0 / secs) * t)
                    + 0.1 * lfo * (Math.sin(2 * Math.PI * (7460.0 / secs) * t) + Math.sin(2 * Math.PI * (7900.0 / secs) * t));
            a[i] = (float) d * 0.5f + p[i];
        }
        return toS(a, 0.6f);
    }

    private short[] genTense() {
        double secs = 24;
        int n = (int) (SR * secs);
        float[] a = new float[n], h = new float[n];
        double[] hits = {3.0, 9.5, 16.0, 21.0};
        for (double t0 : hits) {
            note(h, t0, 311.1, 0.25, 3.5, true);
            note(h, t0, 733.0, 0.15, 3.0, true);
        }
        echo(h, new double[]{0.2, 0.5}, new float[]{0.4f, 0.3f});
        for (int i = 0; i < n; i++) {
            double t = i / (double) SR;
            double swell = 0.35 + 0.65 * (0.5 + 0.5 * Math.sin(2 * Math.PI * t / 8.0));
            double trem = 0.6 + 0.4 * Math.sin(2 * Math.PI * 6.0 * t);
            double s1 = 0, s2 = 0;
            for (int k = 1; k <= 5; k++) {
                s1 += Math.sin(2 * Math.PI * k * (2640.0 / secs) * t) / k;
                s2 += Math.sin(2 * Math.PI * k * (2796.0 / secs) * t) / k;
            }
            double sh = 0.04 * Math.sin(2 * Math.PI * (50232.0 / secs) * t) * (0.5 + 0.5 * Math.sin(2 * Math.PI * t / 6.0));
            a[i] = (float) ((s1 + s2) * 0.16 * swell * trem + 0.3 * Math.sin(2 * Math.PI * (1170.0 / secs) * t) * 0.6 + sh) + h[i];
        }
        return toS(a, 0.6f);
    }

    private short[] genDawn() {
        double secs = 24;
        int n = (int) (SR * secs);
        float[] a = new float[n], p = new float[n];
        double[] arp = {293.66, 370.0, 440.0, 554.37};
        for (int i = 0; i < 16; i++) note(p, i * 1.5, arp[i % 4] * (i % 8 >= 4 ? 1.5 : 1.0), 0.25, 3.5, false);
        echo(p, new double[]{0.2, 0.43, 0.7}, new float[]{0.5f, 0.35f, 0.25f});
        double[] cf = {3520, 4440, 5280, 6660};
        for (int i = 0; i < n; i++) {
            double t = i / (double) SR;
            double lfo = 0.6 + 0.4 * Math.sin(2 * Math.PI * t / 12.0);
            double d = 0;
            for (double c : cf) d += Math.sin(2 * Math.PI * (c / secs) * t);
            d = d * 0.1 * lfo + 0.05 * Math.sin(2 * Math.PI * 440 * t + 3.0 * Math.sin(2 * Math.PI * 5 * t) * 0.1);
            a[i] = (float) d + p[i];
        }
        return toS(a, 0.55f);
    }

    private short[] genAmb(int kind) {
        double secs = 8;
        int n = (int) (SR * secs);
        float[] a = new float[n];
        Random r = new Random(70 + kind);
        float[] ln;
        switch (kind) {
            case A_WIND: {
                ln = lpNoise(n, 0.03f, 0.5f);
                for (int i = 0; i < n; i++) {
                    double t = i / (double) SR;
                    double g = 0.45 + 0.55 * (0.5 + 0.5 * Math.sin(2 * Math.PI * t / 8.0 * 1.0)) * (0.6 + 0.4 * Math.sin(2 * Math.PI * t / 4.0));
                    a[i] = (float) (ln[i] * g + 0.01 * Math.sin(2 * Math.PI * 625 * t) * (0.5 + 0.5 * Math.sin(2 * Math.PI * 3.0 / 8.0 * t)));
                }
                return toS(a, 0.5f);
            }
            case A_RAIN: {
                float y = 0;
                for (int i = 0; i < n; i++) {
                    float w = (r.nextFloat() - 0.5f);
                    y += (w - y) * 0.5f;
                    a[i] = (w - y * 0.6f) * 0.35f;
                    if (r.nextInt(500) == 0) a[i] += (r.nextFloat() - 0.5f) * 0.9f;
                }
                ln = lpNoise(n, 0.02f, 0.25f);
                for (int i = 0; i < n; i++) a[i] += ln[i];
                return toS(a, 0.5f);
            }
            case A_CAVE: {
                ln = lpNoise(n, 0.004f, 1.2f);
                for (int i = 0; i < n; i++) {
                    double t = i / (double) SR;
                    a[i] = ln[i] + (float) (0.09 * Math.sin(2 * Math.PI * (330.0 / secs) * t));
                }
                return toS(a, 0.45f);
            }
            case A_KITCHEN: {
                ln = lpNoise(n, 0.015f, 0.12f);
                for (int i = 0; i < n; i++) {
                    double t = i / (double) SR;
                    float w = (r.nextFloat() - 0.5f) * 0.05f;
                    a[i] = ln[i] + w + (float) (0.03 * Math.sin(2 * Math.PI * (960.0 / secs) * t) + 0.015 * Math.sin(2 * Math.PI * (1920.0 / secs) * t));
                }
                return toS(a, 0.4f);
            }
            default: {
                ln = lpNoise(n, 0.01f, 0.5f);
                for (int i = 0; i < n; i++) {
                    double t = i / (double) SR;
                    a[i] = ln[i] * 0.4f + (float) (0.03 * Math.sin(2 * Math.PI * (400.0 / secs) * t) + 0.018 * Math.sin(2 * Math.PI * (800.0 / secs) * t));
                }
                return toS(a, 0.35f);
            }
        }
    }

    private short[] genClock() {
        int n = SR * 2;
        float[] a = new float[n];
        for (int k = 0; k < 2; k++) {
            int s = k * SR;
            double f = k == 0 ? 1900 : 1450;
            for (int j = 0; j < 1200; j++) {
                double t = j / (double) SR;
                a[s + j] += (float) (Math.sin(2 * Math.PI * f * t) * Math.exp(-t * 160) * 0.8 + (rnd.nextFloat() - 0.5f) * Math.exp(-t * 400) * 0.6);
            }
        }
        return toS(a, 0.5f);
    }

    private short[] genHeart() {
        int n = (int) (SR * 1.1);
        float[] a = new float[n];
        double[] st = {0.0, 0.3};
        double[] am = {1.0, 0.7};
        for (int k = 0; k < 2; k++) {
            int s = (int) (st[k] * SR);
            for (int j = 0; j < SR / 4 && s + j < n; j++) {
                double t = j / (double) SR;
                a[s + j] += (float) (Math.sin(2 * Math.PI * 52 * t) * Math.exp(-t * 14) * am[k]);
            }
        }
        return toS(a, 0.9f);
    }

    private float[] sec(double s) {
        return new float[(int) (SR * s)];
    }

    private void putShot(String name, float[] a, float peak) {
        shots.put(name, toS(a, peak));
    }

    private float[] reson(float[] x, double f, double r) {
        float[] y = new float[x.length];
        double c = 2 * r * Math.cos(2 * Math.PI * f / SR);
        double y1 = 0, y2 = 0;
        for (int i = 0; i < x.length; i++) {
            double v = (1 - r) * x[i] + c * y1 - r * r * y2;
            y[i] = (float) v;
            y2 = y1;
            y1 = v;
        }
        return y;
    }

    private void genShots() {
        // langkah kaki: kayu, batu, keramik, rumput, kerikil (3 variasi)
        for (int v = 0; v < 3; v++) {
            float[] w = sec(0.2), s = sec(0.4), t = sec(0.25), g = sec(0.3), k = sec(0.3);
            double f = 85 + v * 14;
            for (int i = 0; i < w.length; i++) {
                double tt = i / (double) SR;
                w[i] = (float) (Math.sin(2 * Math.PI * f * tt) * Math.exp(-tt * 22) + (rnd.nextFloat() - 0.5f) * Math.exp(-tt * 60) * 0.5);
            }
            float y = 0;
            for (int i = 0; i < s.length; i++) {
                double tt = i / (double) SR;
                y += ((rnd.nextFloat() - 0.5f) - y) * 0.45f;
                s[i] = (float) (y * Math.exp(-tt * 20) * 1.4 + Math.sin(2 * Math.PI * (120 + v * 10) * tt) * Math.exp(-tt * 28) * 0.5);
            }
            echo(s, new double[]{0.07, 0.13}, new float[]{0.3f, 0.18f});
            for (int i = 0; i < t.length; i++) {
                double tt = i / (double) SR;
                t[i] = (float) ((rnd.nextFloat() - 0.5f) * Math.exp(-tt * 55) + Math.sin(2 * Math.PI * (1700 + v * 120) * tt) * Math.exp(-tt * 90) * 0.5);
            }
            y = 0;
            for (int i = 0; i < g.length; i++) {
                double tt = i / (double) SR;
                y += ((rnd.nextFloat() - 0.5f) - y) * 0.12f;
                g[i] = (float) (y * Math.min(1, tt * 40) * Math.exp(-tt * 12) * 2.2);
            }
            for (int i = 0; i < k.length; i++) {
                double tt = i / (double) SR;
                float gate = rnd.nextInt(5) == 0 ? 1f : 0.25f;
                k[i] = (float) ((rnd.nextFloat() - 0.5f) * gate * Math.exp(-tt * 14));
            }
            putShot("step_wood" + v, w, 0.55f);
            putShot("step_stone" + v, s, 0.5f);
            putShot("step_tile" + v, t, 0.45f);
            putShot("step_grass" + v, g, 0.4f);
            putShot("step_gravel" + v, k, 0.5f);
        }
        // pintu berderit
        float[] dc = sec(1.8);
        double ph = 0;
        for (int i = 0; i < dc.length; i++) {
            double tt = i / (double) SR;
            double f = 170 + 150 * Math.sin(Math.PI * tt / 1.8) + 18 * Math.sin(2 * Math.PI * 9 * tt);
            ph += 2 * Math.PI * f / SR;
            double v = 0;
            for (int k = 1; k <= 6; k++) v += Math.sin(ph * k) / k;
            dc[i] = (float) (v * Math.sin(Math.PI * tt / 1.8) * (0.7 + 0.3 * Math.sin(2 * Math.PI * 23 * tt)));
        }
        putShot("door", dc, 0.45f);
        float[] cr = sec(0.9);
        ph = 0;
        for (int i = 0; i < cr.length; i++) {
            double tt = i / (double) SR;
            ph += 2 * Math.PI * (115 - 30 * tt) / SR;
            cr[i] = (float) ((Math.sin(ph) + 0.5 * Math.sin(ph * 2.7) + (rnd.nextFloat() - 0.5f) * 0.6) * Math.sin(Math.PI * tt / 0.9) * (0.5 + 0.5 * Math.sin(2 * Math.PI * 17 * tt)));
        }
        putShot("creak", cr, 0.4f);
        float[] sl = sec(0.9);
        for (int i = 0; i < sl.length; i++) {
            double tt = i / (double) SR;
            sl[i] = (float) (Math.sin(2 * Math.PI * 60 * tt) * Math.exp(-tt * 9) + (rnd.nextFloat() - 0.5f) * Math.exp(-tt * 25));
        }
        echo(sl, new double[]{0.11, 0.23}, new float[]{0.3f, 0.2f});
        putShot("slam", sl, 0.8f);
        float[] dr = sec(0.7);
        for (int i = 0; i < dr.length; i++) {
            double tt = i / (double) SR;
            double f = 1500 - 700 * Math.min(1, tt * 12);
            dr[i] = (float) (Math.sin(2 * Math.PI * f * tt) * Math.exp(-tt * 38));
        }
        echo(dr, new double[]{0.17, 0.34}, new float[]{0.4f, 0.22f});
        putShot("drip", dr, 0.45f);
        // bisikan
        float[] wn = new float[(int) (SR * 1.8)];
        for (int i = 0; i < wn.length; i++) wn[i] = rnd.nextFloat() - 0.5f;
        float[] w1 = reson(wn, 900, 0.96), w2 = reson(wn, 2400, 0.95);
        float[] wh = sec(1.8);
        for (int i = 0; i < wh.length; i++) {
            double tt = i / (double) SR;
            double env = Math.pow(0.5 + 0.5 * Math.sin(2 * Math.PI * 6.5 * tt + 1.0), 2) * Math.sin(Math.PI * tt / 1.8);
            wh[i] = (float) ((w1[i] + w2[i] * 0.6) * env);
        }
        echo(wh, new double[]{0.12, 0.26}, new float[]{0.35f, 0.2f});
        putShot("whisper", wh, 0.6f);
        float[] br = sec(1.6);
        float[] bn = lpNoise(br.length, 0.25f, 1f);
        for (int i = 0; i < br.length; i++) {
            double tt = i / (double) SR;
            br[i] = (float) (bn[i] * Math.pow(Math.sin(Math.PI * tt / 1.6), 2) * (0.7 + 0.3 * Math.sin(2 * Math.PI * 11 * tt)));
        }
        putShot("breath", br, 0.35f);
        // tawa anak kecil dan tawa jahat
        float[] gg = sec(1.4);
        for (int b = 0; b < 4; b++) {
            int s0 = (int) (b * 0.3 * SR);
            for (int j = 0; j < SR / 5; j++) {
                double tt = j / (double) SR;
                double f = 780 + b * 40 + 60 * Math.sin(2 * Math.PI * 30 * tt);
                gg[s0 + j] += (float) (Math.sin(2 * Math.PI * f * tt) * Math.exp(-tt * 12) + 0.3 * Math.sin(4 * Math.PI * f * tt) * Math.exp(-tt * 15));
            }
        }
        echo(gg, new double[]{0.09, 0.21}, new float[]{0.3f, 0.2f});
        putShot("giggle", gg, 0.5f);
        float[] ev = sec(2.0);
        for (int b = 0; b < 6; b++) {
            int s0 = (int) (b * 0.26 * SR);
            for (int j = 0; j < SR / 6; j++) {
                double tt = j / (double) SR;
                double f = 170 - b * 8 + 20 * Math.sin(2 * Math.PI * 40 * tt);
                double v = 0;
                for (int k = 1; k <= 5; k++) v += Math.sin(2 * Math.PI * f * k * tt) / k;
                ev[s0 + j] += (float) (v * Math.exp(-tt * 9));
            }
        }
        echo(ev, new double[]{0.15, 0.31}, new float[]{0.35f, 0.25f});
        putShot("evil", ev, 0.55f);
        // kaset berputar dan lagu tidur
        float[] tp = sec(3.2);
        for (int i = 0; i < tp.length; i++) {
            double tt = i / (double) SR;
            tp[i] = (float) ((rnd.nextFloat() - 0.5f) * 0.12 + Math.sin(2 * Math.PI * (440 + 12 * Math.sin(2 * Math.PI * 3.1 * tt)) * tt) * 0.05);
        }
        putShot("tape", tp, 0.4f);
        float[] lu = sec(9.0);
        double[] ln = {659.3, 587.3, 493.9, 587.3, 659.3, 659.3, 659.3, 0, 587.3, 587.3, 587.3, 0, 659.3, 784, 784, 0};
        for (int i = 0; i < ln.length; i++) if (ln[i] > 0) {
            note(lu, i * 0.55, ln[i] * 1.01, 0.3, 2.0, true);
        }
        echo(lu, new double[]{0.2, 0.4}, new float[]{0.35f, 0.22f});
        putShot("lullaby", lu, 0.45f);
        float[] fi = sec(3.0);
        float[] fn = lpNoise(fi.length, 0.3f, 1f);
        for (int i = 0; i < fi.length; i++) {
            float c = rnd.nextInt(900) == 0 ? (rnd.nextFloat() - 0.5f) * 3f : 0f;
            fi[i] = fn[i] * 0.35f + c;
        }
        putShot("fire", fi, 0.4f);
        float[] qk = sec(3.4);
        float[] qn = lpNoise(qk.length, 0.01f, 3f);
        for (int i = 0; i < qk.length; i++) {
            double tt = i / (double) SR;
            double env = Math.min(1, tt * 3) * Math.min(1, (3.4 - tt) * 2);
            float c = rnd.nextInt(2200) == 0 ? (rnd.nextFloat() - 0.5f) * 2.4f : 0f;
            qk[i] = (float) (qn[i] * env + c);
        }
        putShot("quake", qk, 0.7f);
        float[] sp = sec(1.2);
        float[] sn = lpNoise(sp.length, 0.12f, 1f);
        for (int i = 0; i < sp.length; i++) {
            double tt = i / (double) SR;
            sp[i] = (float) (sn[i] * Math.sin(Math.PI * Math.min(1, tt / 1.2)) * (0.6 + 0.4 * Math.sin(2 * Math.PI * 5 * tt)));
        }
        putShot("water", sp, 0.4f);
        // ketukan, lonceng, kejutan
        float[] k = sec(1.1);
        double[] at = {0.0, 0.33, 0.66};
        for (int i = 0; i < k.length; i++) {
            double t = i / (double) SR;
            double v = 0;
            for (double a : at) {
                double u = t - a;
                if (u >= 0) v += Math.exp(-u * 45) * (Math.sin(2 * Math.PI * 130 * u) * 0.8 + (rnd.nextFloat() - 0.5f) * 0.4);
            }
            k[i] = (float) v;
        }
        putShot("knock", k, 0.9f);
        float[] b = sec(2.6);
        double[] pf = {523, 1047, 1570, 2093};
        double[] pa = {0.5, 0.3, 0.15, 0.08};
        for (int i = 0; i < b.length; i++) {
            double t = i / (double) SR;
            double v = 0;
            for (int j = 0; j < pf.length; j++) v += Math.sin(2 * Math.PI * pf[j] * t) * pa[j] * Math.exp(-t * (1.6 + j));
            b[i] = (float) v;
        }
        putShot("bell", b, 0.7f);
        float[] st = sec(1.5);
        for (int i = 0; i < st.length; i++) {
            double t = i / (double) SR;
            double env = Math.exp(-t * 2.4);
            double f = 2300 - 1800 * Math.min(1, t / 1.0);
            double v = Math.sin(2 * Math.PI * f * t) * 0.6 + (rnd.nextFloat() - 0.5) * 1.4 + Math.sin(2 * Math.PI * 58 * t) * 1.2
                    + Math.sin(2 * Math.PI * (f * 1.5) * t) * 0.3;
            st[i] = (float) (Math.max(-1, Math.min(1, v * env * 1.3)));
        }
        putShot("stinger", st, 1f);
        float[] rise = sec(2.0);
        for (int i = 0; i < rise.length; i++) {
            double t = i / (double) SR;
            double f = 200 + 1800 * t * t / 4.0;
            rise[i] = (float) (Math.sin(2 * Math.PI * f * t) * (t / 2.0) * 0.6 + (rnd.nextFloat() - 0.5) * (t / 2.0) * 0.5);
        }
        putShot("rise", rise, 0.6f);
    }

    // ===== mixer =====
    Sfx() {
        running = true;
        thread = new Thread(this::run, "sfx");
        thread.setPriority(Thread.MAX_PRIORITY);
        thread.start();
    }

    private void run() {
        try {
            musicBuf[M_MENU] = genMenu();
            ready = true;
            applyWanted();
            musicBuf[M_CALM] = genCalm();
            musicBuf[M_TENSE] = genTense();
            musicBuf[M_DAWN] = genDawn();
            for (int i = 0; i < 5; i++) ambBuf[i] = genAmb(i);
            clock.buf = genClock();
            heart.buf = genHeart();
            genShots();
            applyWanted();
        } catch (Throwable e) {
            // lanjutkan dengan yang sudah ada
        }
        int bs = AudioTrack.getMinBufferSize(SR, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT);
        try {
            track = new AudioTrack(AudioManager.STREAM_MUSIC, SR, AudioFormat.CHANNEL_OUT_MONO,
                    AudioFormat.ENCODING_PCM_16BIT, Math.max(bs * 2, 8192), AudioTrack.MODE_STREAM);
            track.play();
        } catch (Throwable e) {
            return;
        }
        short[] out = new short[1024];
        float duckG = 1f;
        while (running) {
            if (paused) {
                try {
                    Thread.sleep(80);
                } catch (InterruptedException e) {
                    return;
                }
                continue;
            }
            applyWanted();
            float dt = out.length / (float) SR;
            float dTarget = duck > 0f ? 0.3f : 1f;
            if (duck > 0f) duck = Math.max(0f, duck - dt);
            duckG += (dTarget - duckG) * 0.12f;
            float mv = Cfg.music * Cfg.master * duckG, av = Cfg.sfx * Cfg.master * 0.7f * duckG, sv = Cfg.sfx * Cfg.master;
            fade(mus[0], dt, 1.6f);
            fade(mus[1], dt, 1.6f);
            fade(amb[0], dt, 1.2f);
            fade(amb[1], dt, 1.2f);
            fade(heart, dt, 0.5f);
            fade(clock, dt, 0.8f);
            events(dt, sv);
            Shot s;
            while ((s = pending.poll()) != null) active.add(s);
            for (int i = 0; i < out.length; i++) {
                float acc = 0f;
                acc += tick(mus[0], mv) + tick(mus[1], mv);
                acc += tick(amb[0], av) + tick(amb[1], av);
                acc += tick(heart, sv * 0.6f) + tick(clock, av * 0.8f);
                for (int j = 0; j < active.size(); j++) {
                    Shot sh = active.get(j);
                    if (sh.pos >= 0 && sh.pos < sh.d.length) acc += sh.d[sh.pos] * sh.g * sv;
                    sh.pos++;
                }
                if (acc > 32000f) acc = 32000f;
                if (acc < -32000f) acc = -32000f;
                out[i] = (short) acc;
            }
            for (int j = active.size() - 1; j >= 0; j--) if (active.get(j).pos >= active.get(j).d.length) active.remove(j);
            try {
                track.write(out, 0, out.length);
            } catch (Throwable e) {
                return;
            }
        }
    }

    private static float tick(Slot s, float vol) {
        if (s.buf == null || s.g < 0.002f) return 0f;
        float v = s.buf[s.pos] * s.g * vol;
        s.pos++;
        if (s.pos >= s.buf.length) s.pos = 0;
        return v;
    }

    private static void fade(Slot s, float dt, float secs) {
        float step = dt / secs;
        if (s.g < s.tg) s.g = Math.min(s.tg, s.g + step);
        else if (s.g > s.tg) s.g = Math.max(s.tg, s.g - step);
    }

    private void applyWanted() {
        if (!ready) return;
        int m = wantMusic;
        if (m != curMusic && musicBuf[m] != null) {
            Slot live = mus[0].tg > 0f ? mus[0] : mus[1];
            Slot other = live == mus[0] ? mus[1] : mus[0];
            live.tg = 0f;
            other.buf = musicBuf[m];
            other.pos = 0;
            other.tg = 1f;
            curMusic = m;
        }
        int a = wantAmb;
        if (a != curAmb && ambBuf[a] != null) {
            Slot live = amb[0].tg > 0f ? amb[0] : amb[1];
            Slot other = live == amb[0] ? amb[1] : amb[0];
            live.tg = 0f;
            other.buf = ambBuf[a];
            other.pos = 0;
            other.tg = 1f;
            curAmb = a;
        }
        clock.tg = wantClock && clock.buf != null ? 1f : 0f;
        heart.tg = wantHeart && heart.buf != null ? 1f : 0f;
    }

    private void events(float dt, float sv) {
        nextEvt -= dt;
        if (nextEvt > 0f || shots.isEmpty()) return;
        int loc = curLoc, mood = curMood;
        float r = rnd.nextFloat();
        String n = null;
        float g = 0.35f;
        boolean outdoor = loc == 0 || loc == 4 || loc == 11;
        boolean deep = loc == 5 || loc == 7 || loc == 10;
        if (deep) {
            if (r < 0.7f) n = "drip";
            else if (r < 0.85f) n = "whisper";
            else n = "creak";
        } else if (outdoor) {
            if (r < 0.5f) n = "creak";
            else if (r < 0.8f) n = "whisper";
            else n = "breath";
            g = 0.2f;
        } else {
            if (r < 0.55f) n = "creak";
            else if (r < 0.75f) n = mood >= 1 ? "whisper" : "creak";
            else if (r < 0.9f) n = "drip";
            else n = mood >= 1 ? "breath" : "creak";
        }
        if (mood == 2) {
            n = "creak";
            g = 0.15f;
        }
        shot(n, g);
        nextEvt = (deep ? 3.5f : 7f) + rnd.nextFloat() * (deep ? 4f : 10f);
    }

    // ===== API =====
    void shot(String name, float gain) {
        shotDelay(name, gain, 0f);
    }

    void shotDelay(String name, float gain, float delay) {
        short[] d = shots.get(name);
        if (d == null) return;
        Shot s = new Shot();
        s.d = d;
        s.g = gain;
        s.pos = -(int) (delay * SR);
        pending.add(s);
    }

    void setMenu() {
        wantMusic = M_MENU;
        wantAmb = A_WIND;
        wantClock = false;
        wantHeart = false;
        curLoc = 0;
        curMood = 0;
    }

    void setScene(int loc, int mood) {
        curLoc = loc;
        curMood = mood;
        wantMusic = mood == 2 ? M_DAWN : (mood == 1 || mood == 3 ? M_TENSE : M_CALM);
        switch (loc) {
            case 0: wantAmb = mood == 2 ? A_WIND : A_RAIN; break;
            case 4: case 11: wantAmb = A_WIND; break;
            case 5: case 7: case 10: wantAmb = A_CAVE; break;
            case 2: wantAmb = A_KITCHEN; break;
            default: wantAmb = A_ROOM; break;
        }
        wantClock = loc == 1 && mood == 0;
        wantHeart = mood == 1 || mood == 3;
    }

    private static String surface(int loc) {
        switch (loc) {
            case 0: case 4: return "grass";
            case 11: return "gravel";
            case 5: case 7: case 10: return "stone";
            case 2: case 8: return "tile";
            default: return "wood";
        }
    }

    void steps(int loc, int count) {
        String s = surface(loc);
        for (int i = 0; i < count; i++) shotDelay("step_" + s + (i % 3), 0.5f, 0.15f + i * 0.46f);
    }

    void door() {
        shot("door", 0.6f);
    }

    void scareHit() {
        duck = 2.2f;
        shot("stinger", 1f);
    }

    void duckNow(float secs) {
        duck = secs;
    }

    void setPaused(boolean p) {
        paused = p;
        try {
            if (track != null) {
                if (p) track.pause();
                else track.play();
            }
        } catch (Throwable e) {
            // abaikan
        }
    }

    void release() {
        running = false;
        try {
            if (thread != null) thread.join(400);
        } catch (InterruptedException e) {
            // abaikan
        }
        try {
            if (track != null) {
                track.stop();
                track.release();
            }
        } catch (Throwable e) {
            // abaikan
        }
    }
}
