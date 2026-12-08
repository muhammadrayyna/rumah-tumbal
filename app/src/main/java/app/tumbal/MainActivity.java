package app.tumbal;

import android.animation.ValueAnimator;
import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.opengl.GLSurfaceView;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.VibrationEffect;
import android.os.Vibrator;
import android.util.DisplayMetrics;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;

public class MainActivity extends Activity {
    private static final String[] ENDINGS = {"E1", "E2", "E3", "E4", "E5", "E6", "E7"};

    private Story story;
    private SceneRenderer rend;
    private GLSurfaceView gl;
    private Sfx sfx;
    private SharedPreferences prefs;
    private final Handler h = new Handler(Looper.getMainLooper());
    private final Random rnd = new Random();

    private final Set<String> have = new HashSet<>();
    private Story.Scene scene;
    private List<Story.Line> lines;
    private int idx;
    private boolean typing, inGame, choicesShown;
    private String full = "";
    private int shown;

    private FrameLayout outer;
    private LinearLayout gameRoot, itemsRow, choicesBox;
    private TextView speakerV, textV, hintV, titleChip;
    private ScrollView textScroll;
    private View flashV, fadeV;
    private FrameLayout mainMenu, pauseMenu, endingView, galleryView;
    private TextView btnContinue, btnSound, btnSound2, endingsBtn;

    private int dp(float v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }

    private GradientDrawable box(int fill, int stroke, float radiusDp) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(fill);
        g.setCornerRadius(dp(radiusDp));
        if (stroke != 0) g.setStroke(dp(1), stroke);
        return g;
    }

    private TextView label(String t, float sp, int color, int style) {
        TextView v = new TextView(this);
        v.setText(t);
        v.setTextSize(sp);
        v.setTextColor(color);
        v.setTypeface(Typeface.SERIF, style);
        return v;
    }

    private TextView button(String t, final Runnable r) {
        TextView v = label(t, 15, 0xFFE8D8C8, Typeface.BOLD);
        v.setGravity(Gravity.CENTER);
        v.setLetterSpacing(0.08f);
        v.setPadding(dp(16), dp(13), dp(16), dp(13));
        v.setBackground(box(0xFF1A0E10, 0xFF7A2A2A, 6));
        v.setOnClickListener(x -> r.run());
        return v;
    }

    private LinearLayout.LayoutParams lp(int w, int hgt, int top) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(w, hgt);
        p.topMargin = dp(top);
        return p;
    }

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        if (Build.VERSION.SDK_INT >= 28) {
            getWindow().getAttributes().layoutInDisplayCutoutMode =
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
        }
        story = Story.load(this);
        sfx = new Sfx();
        prefs = getSharedPreferences("tumbal", MODE_PRIVATE);
        sfx.setOn(prefs.getBoolean("sound", true));

        outer = new FrameLayout(this);
        outer.setBackgroundColor(Color.BLACK);

        gameRoot = new LinearLayout(this);
        gameRoot.setOrientation(LinearLayout.VERTICAL);
        outer.addView(gameRoot, new FrameLayout.LayoutParams(-1, -1));

        // ---- bagian atas: adegan 3D ----
        FrameLayout top = new FrameLayout(this);
        gl = new GLSurfaceView(this);
        gl.setEGLContextClientVersion(2);
        gl.setEGLConfigChooser(8, 8, 8, 0, 16, 0);
        rend = new SceneRenderer();
        gl.setRenderer(rend);
        top.addView(gl, new FrameLayout.LayoutParams(-1, -1));
        View vig = new View(this);
        GradientDrawable vg = new GradientDrawable();
        vg.setGradientType(GradientDrawable.RADIAL_GRADIENT);
        vg.setGradientRadius(getResources().getDisplayMetrics().widthPixels * 0.95f);
        vg.setColors(new int[]{0x00000000, 0x00000000, 0xAA000000});
        vg.setGradientCenter(0.5f, 0.5f);
        vig.setBackground(vg);
        top.addView(vig, new FrameLayout.LayoutParams(-1, -1));
        View tapTop = new View(this);
        tapTop.setOnClickListener(v -> onTap());
        top.addView(tapTop, new FrameLayout.LayoutParams(-1, -1));

        titleChip = label("", 12, 0xFFE8D8C8, Typeface.BOLD);
        titleChip.setPadding(dp(12), dp(6), dp(12), dp(6));
        titleChip.setBackground(box(0xAA000000, 0, 4));
        titleChip.setAlpha(0f);
        FrameLayout.LayoutParams tp = new FrameLayout.LayoutParams(-2, -2, Gravity.TOP | Gravity.START);
        tp.setMargins(dp(12), dp(40), dp(12), 0);
        top.addView(titleChip, tp);

        itemsRow = new LinearLayout(this);
        itemsRow.setOrientation(LinearLayout.HORIZONTAL);
        FrameLayout.LayoutParams ip = new FrameLayout.LayoutParams(-2, -2, Gravity.TOP | Gravity.END);
        ip.setMargins(dp(12), dp(40), dp(12), 0);
        top.addView(itemsRow, ip);

        TextView menuBtn = label("MENU", 11, 0xFFE8D8C8, Typeface.BOLD);
        menuBtn.setPadding(dp(12), dp(7), dp(12), dp(7));
        menuBtn.setBackground(box(0xAA000000, 0x66FFFFFF, 14));
        menuBtn.setOnClickListener(v -> showPause(true));
        FrameLayout.LayoutParams mp = new FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM | Gravity.END);
        mp.setMargins(0, 0, dp(12), dp(10));
        top.addView(menuBtn, mp);
        gameRoot.addView(top, new LinearLayout.LayoutParams(-1, 0, 56));

        // ---- bagian bawah: teks dan pilihan ----
        LinearLayout panel = new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setBackgroundColor(0xFF0A0708);
        panel.setPadding(dp(20), dp(14), dp(20), dp(14));
        View line = new View(this);
        line.setBackgroundColor(0xFF7A2A2A);
        speakerV = label("", 15, 0xFFE8C070, Typeface.BOLD);
        speakerV.setLetterSpacing(0.06f);
        textScroll = new ScrollView(this);
        textScroll.setVerticalScrollBarEnabled(false);
        textV = label("", 17, 0xFFD8D0C8, Typeface.NORMAL);
        textV.setLineSpacing(dp(3), 1f);
        textScroll.addView(textV);
        hintV = label("ketuk untuk lanjut", 11, 0xFF6A5A55, Typeface.ITALIC);
        hintV.setGravity(Gravity.END);
        choicesBox = new LinearLayout(this);
        choicesBox.setOrientation(LinearLayout.VERTICAL);
        panel.addView(speakerV, lp(-2, -2, 0));
        panel.addView(textScroll, new LinearLayout.LayoutParams(-1, 0, 1f));
        panel.addView(hintV, lp(-1, -2, 4));
        panel.addView(choicesBox, lp(-1, -2, 4));
        panel.setOnClickListener(v -> onTap());
        textScroll.setOnTouchListener((v, e) -> {
            if (e.getActionMasked() == MotionEvent.ACTION_UP) onTap();
            return false;
        });
        FrameLayout bottom = new FrameLayout(this);
        bottom.addView(panel, new FrameLayout.LayoutParams(-1, -1));
        FrameLayout.LayoutParams lpLine = new FrameLayout.LayoutParams(-1, dp(2), Gravity.TOP);
        bottom.addView(line, lpLine);
        gameRoot.addView(bottom, new LinearLayout.LayoutParams(-1, 0, 44));

        // ---- efek layar ----
        flashV = new View(this);
        flashV.setBackgroundColor(0xFFFFFFFF);
        flashV.setAlpha(0f);
        flashV.setClickable(false);
        outer.addView(flashV, new FrameLayout.LayoutParams(-1, -1));

        buildMainMenu();
        buildPause();
        buildGallery();
        endingView = new FrameLayout(this);
        endingView.setVisibility(View.GONE);
        outer.addView(endingView, new FrameLayout.LayoutParams(-1, -1));

        fadeV = new View(this);
        fadeV.setBackgroundColor(Color.BLACK);
        fadeV.setAlpha(0f);
        fadeV.setClickable(false);
        outer.addView(fadeV, new FrameLayout.LayoutParams(-1, -1));

        setContentView(outer);
        outer.post(() -> {
            DisplayMetrics dm = getResources().getDisplayMetrics();
            int w = dm.widthPixels, hh = Math.round(dm.heightPixels * 0.56f);
            gl.getHolder().setFixedSize(Math.max(360, w * 6 / 10), Math.max(360, hh * 6 / 10));
        });
        showMenuScene();
    }

    // ===== menu =====
    private FrameLayout overlay(int bg) {
        FrameLayout f = new FrameLayout(this);
        f.setBackgroundColor(bg);
        f.setClickable(true);
        return f;
    }

    private void buildMainMenu() {
        mainMenu = overlay(0xAA000000);
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setGravity(Gravity.CENTER_HORIZONTAL);
        c.setPadding(dp(36), dp(60), dp(36), dp(40));
        TextView t1 = label("RUMAH", 40, 0xFFC8321E, Typeface.BOLD);
        TextView t2 = label("BEKAS TUMBAL", 40, 0xFFC8321E, Typeface.BOLD);
        t1.setLetterSpacing(0.12f);
        t2.setLetterSpacing(0.06f);
        t1.setShadowLayer(18f, 0f, 0f, 0xFF000000);
        t2.setShadowLayer(18f, 0f, 0f, 0xFF000000);
        TextView sub = label("cerita horor interaktif", 13, 0xFFB8A8A0, Typeface.ITALIC);
        sub.setLetterSpacing(0.1f);
        c.addView(t1, lp(-2, -2, 40));
        c.addView(t2, lp(-2, -2, 0));
        c.addView(sub, lp(-2, -2, 8));
        View sp = new View(this);
        c.addView(sp, new LinearLayout.LayoutParams(-1, 0, 1f));
        c.addView(button("MULAI BARU", () -> startNew()), lp(-1, -2, 0));
        btnContinue = button("LANJUTKAN", () -> continueGame());
        c.addView(btnContinue, lp(-1, -2, 12));
        endingsBtn = button("DAFTAR AKHIR", () -> showGallery(true));
        c.addView(endingsBtn, lp(-1, -2, 12));
        btnSound = button("", () -> toggleSound());
        c.addView(btnSound, lp(-1, -2, 12));
        TextView foot = label("Jangan menjawab jika ada yang memanggil namamu dari sumur.", 11, 0xFF7A6A64, Typeface.ITALIC);
        foot.setGravity(Gravity.CENTER);
        c.addView(foot, lp(-1, -2, 24));
        mainMenu.addView(c, new FrameLayout.LayoutParams(-1, -1));
        outer.addView(mainMenu, new FrameLayout.LayoutParams(-1, -1));
    }

    private void buildPause() {
        pauseMenu = overlay(0xDD000000);
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setGravity(Gravity.CENTER);
        c.setPadding(dp(48), 0, dp(48), 0);
        TextView t = label("JEDA", 24, 0xFFE8D8C8, Typeface.BOLD);
        t.setLetterSpacing(0.2f);
        c.addView(t, lp(-2, -2, 0));
        c.addView(button("LANJUTKAN", () -> showPause(false)), lp(-1, -2, 28));
        btnSound2 = button("", () -> toggleSound());
        c.addView(btnSound2, lp(-1, -2, 12));
        c.addView(button("MENU UTAMA", () -> {
            showPause(false);
            showMenuScene();
        }), lp(-1, -2, 12));
        pauseMenu.addView(c, new FrameLayout.LayoutParams(-1, -1));
        pauseMenu.setVisibility(View.GONE);
        outer.addView(pauseMenu, new FrameLayout.LayoutParams(-1, -1));
    }

    private void buildGallery() {
        galleryView = overlay(0xF0080506);
        galleryView.setVisibility(View.GONE);
        outer.addView(galleryView, new FrameLayout.LayoutParams(-1, -1));
    }

    private void showGallery(boolean show) {
        if (!show) {
            galleryView.setVisibility(View.GONE);
            return;
        }
        galleryView.removeAllViews();
        Set<String> found = foundSet();
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setPadding(dp(24), dp(50), dp(24), dp(24));
        c.addView(label("DAFTAR AKHIR  " + found.size() + "/" + ENDINGS.length, 18, 0xFFC8321E, Typeface.BOLD), lp(-2, -2, 0));
        ScrollView sv = new ScrollView(this);
        LinearLayout list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        for (String id : ENDINGS) {
            Story.Scene s = story.scenes.get(id);
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.VERTICAL);
            row.setPadding(dp(14), dp(10), dp(14), dp(10));
            boolean ok = found.contains(id);
            row.setBackground(box(0xFF140C0E, ok ? 0xFF7A2A2A : 0xFF2A2022, 6));
            row.addView(label(ok ? s.title : "AKHIR ?  —  Belum ditemukan", 14, ok ? 0xFFE8D8C8 : 0xFF6A5A58, Typeface.BOLD), lp(-2, -2, 0));
            if (ok) row.addView(label(s.endLabel.replace("ENDING TERBAIK: ", "").replace("ENDING: ", ""), 12, 0xFFB8A090, Typeface.ITALIC), lp(-2, -2, 2));
            list.addView(row, lp(-1, -2, 10));
        }
        sv.addView(list);
        c.addView(sv, new LinearLayout.LayoutParams(-1, 0, 1f));
        c.addView(button("KEMBALI", () -> showGallery(false)), lp(-1, -2, 12));
        galleryView.addView(c, new FrameLayout.LayoutParams(-1, -1));
        galleryView.setVisibility(View.VISIBLE);
    }

    private Set<String> foundSet() {
        return new HashSet<>(prefs.getStringSet("found", new HashSet<String>()));
    }

    private void refreshMenu() {
        btnContinue.setVisibility(prefs.getString("cur", "").isEmpty() ? View.GONE : View.VISIBLE);
        endingsBtn.setText("DAFTAR AKHIR  " + foundSet().size() + "/" + ENDINGS.length);
        String s = "SUARA: " + (sfx.isOn() ? "NYALA" : "MATI");
        btnSound.setText(s);
        btnSound2.setText(s);
    }

    private void toggleSound() {
        boolean on = !sfx.isOn();
        sfx.setOn(on);
        prefs.edit().putBoolean("sound", on).apply();
        refreshMenu();
        if (on) ambientFor(inGame && scene != null ? scene.loc : 0);
    }

    private void showMenuScene() {
        inGame = false;
        h.removeCallbacksAndMessages(null);
        endingView.setVisibility(View.GONE);
        rend.setScene(0, 0, new java.util.ArrayList<Story.Actor>());
        refreshMenu();
        mainMenu.setVisibility(View.VISIBLE);
        ambientFor(0);
    }

    private void showPause(boolean show) {
        if (show && !inGame) return;
        refreshMenu();
        pauseMenu.setVisibility(show ? View.VISIBLE : View.GONE);
    }

    private void ambientFor(int loc) {
        sfx.startAmbient(loc == 0 || loc == 4 || loc == 11);
    }

    // ===== alur permainan =====
    private void startNew() {
        have.clear();
        mainMenu.setVisibility(View.GONE);
        inGame = true;
        go("P", false);
    }

    private void continueGame() {
        String cur = prefs.getString("cur", "");
        if (cur.isEmpty() || story.scenes.get(cur) == null) {
            startNew();
            return;
        }
        have.clear();
        String hv = prefs.getString("have", "");
        if (!hv.isEmpty()) for (String x : hv.split(",")) have.add(x);
        mainMenu.setVisibility(View.GONE);
        inGame = true;
        go(cur, false);
    }

    private void go(final String id, boolean fade) {
        if (!fade) {
            startScene(id);
            return;
        }
        fadeV.animate().alpha(1f).setDuration(280).withEndAction(() -> {
            startScene(id);
            fadeV.animate().alpha(0f).setDuration(600).start();
        }).start();
    }

    private void startScene(String id) {
        scene = story.scenes.get(id);
        if (scene == null) return;
        if (!scene.gain.isEmpty()) have.add(scene.gain);
        if (!scene.flag.isEmpty()) have.add(scene.flag);
        lines = scene.visibleLines(have);
        idx = 0;
        choicesShown = false;
        choicesBox.removeAllViews();
        endingView.setVisibility(View.GONE);
        rend.setScene(scene.loc, scene.mood, scene.actors);
        ambientFor(scene.loc);
        refreshItems();
        showTitle(scene.title);
        if (scene.end) {
            prefs.edit().remove("cur").remove("have").apply();
        } else {
            prefs.edit().putString("cur", id).putString("have", join(have)).apply();
        }
        showLine();
    }

    private String join(Set<String> s) {
        StringBuilder sb = new StringBuilder();
        for (String x : s) {
            if (sb.length() > 0) sb.append(',');
            sb.append(x);
        }
        return sb.toString();
    }

    private void showTitle(String t) {
        titleChip.setText(t);
        titleChip.animate().cancel();
        titleChip.setAlpha(0f);
        titleChip.animate().alpha(1f).setDuration(500).withEndAction(() ->
                titleChip.animate().alpha(0f).setStartDelay(2600).setDuration(900).start()).start();
    }

    private void refreshItems() {
        itemsRow.removeAllViews();
        String[][] items = {{"kunci", "Kunci", "0xFFD4A93A"}, {"kaset", "Kaset", "0xFF9AA4B0"}, {"kain", "Kain merah", "0xFFC8321E"}};
        for (String[] it : items) {
            if (!have.contains(it[0])) continue;
            TextView v = label(it[1], 10, Color.WHITE, Typeface.BOLD);
            v.setPadding(dp(8), dp(4), dp(8), dp(4));
            v.setBackground(box(0xCC000000, (int) Long.parseLong(it[2].substring(2), 16), 10));
            itemsRow.addView(v, lp(-2, -2, 0));
            ((LinearLayout.LayoutParams) v.getLayoutParams()).leftMargin = dp(6);
        }
    }

    private int speakerColor(String who) {
        if (who.contains("Raka")) return 0xFF8AB4F8;
        if (who.contains("Naya")) return 0xFFA8D0F0;
        if (who.contains("Mira")) return 0xFFF0A0A0;
        if (who.contains("Wiryo")) return 0xFFE8C070;
        if (who.contains("Sari")) return 0xFFDCDCDC;
        if (who.contains("Penunggu") || who.contains("Sosok")) return 0xFFE05050;
        return 0xFFC0A8A0;
    }

    private void showLine() {
        if (lines == null || idx >= lines.size()) return;
        Story.Line l = lines.get(idx);
        if (l.who.isEmpty()) {
            speakerV.setText("");
            speakerV.setVisibility(View.GONE);
            textV.setTextColor(0xFFD8D0C8);
            textV.setTypeface(Typeface.SERIF, Typeface.NORMAL);
        } else {
            speakerV.setVisibility(View.VISIBLE);
            speakerV.setText(l.who.toUpperCase());
            speakerV.setTextColor(speakerColor(l.who));
            textV.setTextColor(0xFFF2EDE6);
            textV.setTypeface(Typeface.SERIF, Typeface.BOLD);
        }
        full = l.who.isEmpty() ? l.text : "“" + l.text + "”";
        if (!l.who.isEmpty() && l.text.startsWith("“")) full = l.text;
        shown = 0;
        typing = true;
        textV.setText("");
        textScroll.scrollTo(0, 0);
        hintV.setVisibility(View.INVISIBLE);
        applyEffects(l);
        h.removeCallbacks(typer);
        h.post(typer);
    }

    private final Runnable typer = new Runnable() {
        @Override
        public void run() {
            if (!typing) return;
            shown = Math.min(full.length(), shown + 2);
            textV.setText(full.substring(0, shown));
            if (shown >= full.length()) {
                finishTyping();
            } else {
                h.postDelayed(this, 26);
            }
        }
    };

    private void finishTyping() {
        typing = false;
        textV.setText(full);
        h.removeCallbacks(typer);
        boolean last = idx >= lines.size() - 1;
        if (!last) {
            hintV.setText("ketuk untuk lanjut");
            hintV.setVisibility(View.VISIBLE);
        } else if (scene.end) {
            hintV.setText("ketuk untuk melihat akhir");
            hintV.setVisibility(View.VISIBLE);
        } else {
            showChoices();
        }
    }

    private void onTap() {
        if (!inGame || scene == null || pauseMenu.getVisibility() == View.VISIBLE
                || endingView.getVisibility() == View.VISIBLE || mainMenu.getVisibility() == View.VISIBLE) return;
        if (typing) {
            finishTyping();
            return;
        }
        if (idx < lines.size() - 1) {
            idx++;
            showLine();
        } else if (scene.end) {
            showEnding();
        }
    }

    private String needLabel(String n) {
        if (n.equals("kunci")) return "kunci kuningan";
        if (n.equals("kain")) return "kain merah";
        return n;
    }

    private void showChoices() {
        if (choicesShown) return;
        choicesShown = true;
        choicesBox.removeAllViews();
        for (final Story.Choice c : scene.choices) {
            boolean ok = c.need.isEmpty() || have.contains(c.need);
            String t = ok ? c.text : c.text + "  (butuh " + needLabel(c.need) + ")";
            TextView b = label(t, 14, ok ? 0xFFE8D8C8 : 0xFF6A5A58, Typeface.BOLD);
            b.setPadding(dp(14), dp(11), dp(14), dp(11));
            b.setBackground(box(0xFF1A0E10, ok ? 0xFF7A2A2A : 0xFF2A2022, 6));
            if (ok) {
                b.setOnClickListener(v -> choose(c));
            }
            choicesBox.addView(b, lp(-1, -2, 7));
        }
        textScroll.post(() -> textScroll.fullScroll(View.FOCUS_DOWN));
    }

    private void choose(Story.Choice c) {
        if (!inGame) return;
        if (!c.gain.isEmpty()) have.add(c.gain);
        if (!c.flag.isEmpty()) have.add(c.flag);
        choicesBox.removeAllViews();
        go(c.go, true);
    }

    // ===== akhir cerita =====
    private void showEnding() {
        Set<String> found = foundSet();
        found.add(scene.id);
        prefs.edit().putStringSet("found", found).apply();
        endingView.removeAllViews();
        endingView.setBackgroundColor(0xF2050304);
        endingView.setClickable(true);
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setGravity(Gravity.CENTER_HORIZONTAL);
        c.setPadding(dp(28), dp(60), dp(28), dp(30));
        TextView t = label(scene.title, 22, 0xFFC8321E, Typeface.BOLD);
        t.setGravity(Gravity.CENTER);
        TextView lab = label(scene.endLabel, 13, 0xFFE8C070, Typeface.ITALIC);
        lab.setGravity(Gravity.CENTER);
        TextView moral = label("Pesan moral\n\n" + scene.moral, 15, 0xFFD8D0C8, Typeface.NORMAL);
        moral.setGravity(Gravity.CENTER);
        moral.setLineSpacing(dp(3), 1f);
        TextView cnt = label("Akhir ditemukan: " + found.size() + "/" + ENDINGS.length, 12, 0xFF8A7A74, Typeface.ITALIC);
        c.addView(t, lp(-1, -2, 20));
        c.addView(lab, lp(-1, -2, 8));
        ScrollView sv = new ScrollView(this);
        LinearLayout inner = new LinearLayout(this);
        inner.setGravity(Gravity.CENTER);
        inner.addView(moral, new LinearLayout.LayoutParams(-1, -2));
        sv.addView(inner, new FrameLayout.LayoutParams(-1, -2));
        c.addView(sv, new LinearLayout.LayoutParams(-1, 0, 1f));
        c.addView(cnt, lp(-2, -2, 8));
        c.addView(button("MAIN LAGI", () -> {
            endingView.setVisibility(View.GONE);
            startNew();
        }), lp(-1, -2, 14));
        c.addView(button("DAFTAR AKHIR", () -> showGallery(true)), lp(-1, -2, 10));
        c.addView(button("MENU UTAMA", () -> showMenuScene()), lp(-1, -2, 10));
        endingView.addView(c, new FrameLayout.LayoutParams(-1, -1));
        endingView.setAlpha(0f);
        endingView.setVisibility(View.VISIBLE);
        endingView.animate().alpha(1f).setDuration(900).start();
    }

    // ===== efek horor =====
    private void applyEffects(Story.Line l) {
        if (l.sfx == 1) sfx.knock();
        if (l.sfx == 2) sfx.bell();
        if (l.sfx == 3) rend.blackout(2.2f);
        if (l.scare >= 0) doScare(l.scare);
    }

    private void doScare(int kind) {
        rend.scare(kind);
        sfx.stinger();
        try {
            Vibrator v = (Vibrator) getSystemService(Context.VIBRATOR_SERVICE);
            if (v != null && v.hasVibrator()) {
                if (Build.VERSION.SDK_INT >= 26) v.vibrate(VibrationEffect.createOneShot(320, VibrationEffect.DEFAULT_AMPLITUDE));
                else v.vibrate(320);
            }
        } catch (Throwable e) {
            // abaikan
        }
        flashV.animate().cancel();
        flashV.setAlpha(0.85f);
        flashV.animate().alpha(0f).setDuration(380).start();
        ValueAnimator va = ValueAnimator.ofFloat(1f, 0f);
        va.setDuration(900);
        va.addUpdateListener(a -> {
            float k = (float) a.getAnimatedValue() * dp(14);
            gameRoot.setTranslationX((rnd.nextFloat() - 0.5f) * k);
            gameRoot.setTranslationY((rnd.nextFloat() - 0.5f) * k);
        });
        va.addListener(new android.animation.AnimatorListenerAdapter() {
            @Override
            public void onAnimationEnd(android.animation.Animator animation) {
                gameRoot.setTranslationX(0f);
                gameRoot.setTranslationY(0f);
            }
        });
        va.start();
    }

    // ===== siklus hidup =====
    private void immersive() {
        getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION | View.SYSTEM_UI_FLAG_FULLSCREEN
                | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY);
    }

    @Override
    protected void onResume() {
        super.onResume();
        immersive();
        gl.onResume();
        ambientFor(inGame && scene != null ? scene.loc : 0);
    }

    @Override
    protected void onPause() {
        gl.onPause();
        sfx.stopAmbient();
        super.onPause();
    }

    @Override
    protected void onDestroy() {
        h.removeCallbacksAndMessages(null);
        sfx.release();
        super.onDestroy();
    }

    @Override
    public void onWindowFocusChanged(boolean f) {
        super.onWindowFocusChanged(f);
        if (f) immersive();
    }

    @Override
    public void onBackPressed() {
        if (galleryView.getVisibility() == View.VISIBLE) {
            showGallery(false);
        } else if (pauseMenu.getVisibility() == View.VISIBLE) {
            showPause(false);
        } else if (inGame && endingView.getVisibility() != View.VISIBLE) {
            showPause(true);
        } else if (mainMenu.getVisibility() != View.VISIBLE) {
            showMenuScene();
        } else {
            finish();
        }
    }
}
