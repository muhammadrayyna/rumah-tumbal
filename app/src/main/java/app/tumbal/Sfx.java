package app.tumbal;

import android.media.AudioFormat;
import android.media.AudioManager;
import android.media.AudioTrack;

import java.util.Random;

/** Suara buatan kode: dengung, hujan, jumpscare, ketukan, lonceng. */
final class Sfx {
    private static final int SR = 22050;
    private AudioTrack drone, rain, stinger, knock, bell;
    private boolean on = true;

    private static short[] gen(float secs) {
        return new short[(int) (SR * secs)];
    }

    private static short s16(double v) {
        if (v > 1) v = 1;
        if (v < -1) v = -1;
        return (short) (v * 32000);
    }

    private AudioTrack make(short[] d, boolean loop, float vol) {
        try {
            AudioTrack t = new AudioTrack(AudioManager.STREAM_MUSIC, SR, AudioFormat.CHANNEL_OUT_MONO,
                    AudioFormat.ENCODING_PCM_16BIT, d.length * 2, AudioTrack.MODE_STATIC);
            t.write(d, 0, d.length);
            if (loop) t.setLoopPoints(0, d.length, -1);
            t.setVolume(vol);
            return t;
        } catch (Throwable e) {
            return null;
        }
    }

    Sfx() {
        Random r = new Random(5);
        short[] d = gen(4f);
        double lp = 0;
        for (int i = 0; i < d.length; i++) {
            double t = i / (double) SR;
            lp = lp * 0.995 + (r.nextDouble() - 0.5) * 0.005;
            double trem = 0.75 + 0.25 * Math.sin(2 * Math.PI * 0.5 * t);
            d[i] = s16((0.45 * Math.sin(2 * Math.PI * 48 * t) + 0.35 * Math.sin(2 * Math.PI * 50 * t)
                    + 0.12 * Math.sin(2 * Math.PI * 96 * t)) * trem + lp * 6);
        }
        drone = make(d, true, 0.35f);

        short[] n = gen(3f);
        double x = 0;
        for (int i = 0; i < n.length; i++) {
            x = x * 0.7 + (r.nextDouble() - 0.5) * 0.3;
            n[i] = s16(x * 0.9);
        }
        rain = make(n, true, 0.25f);

        short[] s = gen(1.3f);
        for (int i = 0; i < s.length; i++) {
            double t = i / (double) SR;
            double env = Math.exp(-t * 2.6);
            double f = 2200 - 1700 * Math.min(1, t / 0.9);
            double v = Math.sin(2 * Math.PI * f * t) * 0.6 + (r.nextDouble() - 0.5) * 1.4
                    + Math.sin(2 * Math.PI * 58 * t) * 1.2;
            s[i] = s16(v * env * 1.3);
        }
        stinger = make(s, false, 1f);

        short[] k = gen(1.1f);
        double[] at = {0.0, 0.33, 0.66};
        for (int i = 0; i < k.length; i++) {
            double t = i / (double) SR;
            double v = 0;
            for (double a : at) {
                double u = t - a;
                if (u >= 0) v += Math.exp(-u * 45) * (Math.sin(2 * Math.PI * 130 * u) * 0.8 + (r.nextDouble() - 0.5) * 0.4);
            }
            k[i] = s16(v);
        }
        knock = make(k, false, 0.9f);

        short[] b = gen(2.6f);
        double[] pf = {523, 1047, 1570, 2093};
        double[] pa = {0.5, 0.3, 0.15, 0.08};
        for (int i = 0; i < b.length; i++) {
            double t = i / (double) SR;
            double v = 0;
            for (int j = 0; j < pf.length; j++) v += Math.sin(2 * Math.PI * pf[j] * t) * pa[j] * Math.exp(-t * (1.6 + j));
            b[i] = s16(v);
        }
        bell = make(b, false, 0.7f);
    }

    void setOn(boolean o) {
        on = o;
        if (!o) stopAmbient();
    }

    boolean isOn() {
        return on;
    }

    void startAmbient(boolean withRain) {
        if (!on) return;
        try {
            if (drone != null && drone.getPlayState() != AudioTrack.PLAYSTATE_PLAYING) drone.play();
            if (rain != null) {
                if (withRain && rain.getPlayState() != AudioTrack.PLAYSTATE_PLAYING) rain.play();
                if (!withRain && rain.getPlayState() == AudioTrack.PLAYSTATE_PLAYING) rain.pause();
            }
        } catch (Throwable e) {
            // abaikan
        }
    }

    void stopAmbient() {
        try {
            if (drone != null) drone.pause();
            if (rain != null) rain.pause();
        } catch (Throwable e) {
            // abaikan
        }
    }

    private void fire(AudioTrack t) {
        if (!on || t == null) return;
        try {
            t.stop();
            t.reloadStaticData();
            t.play();
        } catch (Throwable e) {
            // abaikan
        }
    }

    void stinger() {
        fire(stinger);
    }

    void knock() {
        fire(knock);
    }

    void bell() {
        fire(bell);
    }

    void release() {
        AudioTrack[] all = {drone, rain, stinger, knock, bell};
        for (AudioTrack t : all) {
            try {
                if (t != null) {
                    t.stop();
                    t.release();
                }
            } catch (Throwable e) {
                // abaikan
            }
        }
    }
}
