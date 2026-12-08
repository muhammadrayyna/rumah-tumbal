package app.tumbal;

import android.content.SharedPreferences;

/** Pengaturan pemain. */
final class Cfg {
    static float master = 1f, music = 0.8f, sfx = 1f, bright = 1f;
    static boolean vibrate = true;
    static int textSpeed = 1;   // 0 lambat, 1 normal, 2 cepat, 3 langsung
    static int textSize = 1;    // 0 kecil, 1 sedang, 2 besar
    static int scare = 0;       // 0 penuh, 1 ringan (tanpa video), 2 mati
    static boolean wobble = true, dither = true, scan = true, grain = true, vignette = true, sway = true, rain = true;
    static int res = 1;         // 0 kasar, 1 sedang, 2 halus

    static void load(SharedPreferences p) {
        master = p.getFloat("c_master", 1f);
        music = p.getFloat("c_music", 0.8f);
        sfx = p.getFloat("c_sfx", 1f);
        bright = p.getFloat("c_bright", 1f);
        vibrate = p.getBoolean("c_vib", true);
        textSpeed = p.getInt("c_tspeed", 1);
        textSize = p.getInt("c_tsize", 1);
        scare = p.getInt("c_scare", 0);
        wobble = p.getBoolean("c_wobble", true);
        dither = p.getBoolean("c_dither", true);
        scan = p.getBoolean("c_scan", true);
        grain = p.getBoolean("c_grain", true);
        vignette = p.getBoolean("c_vig", true);
        sway = p.getBoolean("c_sway", true);
        rain = p.getBoolean("c_rain", true);
        res = p.getInt("c_res", 1);
    }

    static void save(SharedPreferences p) {
        p.edit().putFloat("c_master", master).putFloat("c_music", music).putFloat("c_sfx", sfx)
                .putFloat("c_bright", bright).putBoolean("c_vib", vibrate).putInt("c_tspeed", textSpeed)
                .putInt("c_tsize", textSize).putInt("c_scare", scare).putBoolean("c_wobble", wobble)
                .putBoolean("c_dither", dither).putBoolean("c_scan", scan).putBoolean("c_grain", grain)
                .putBoolean("c_vig", vignette).putBoolean("c_sway", sway).putBoolean("c_rain", rain)
                .putInt("c_res", res).apply();
    }
}
