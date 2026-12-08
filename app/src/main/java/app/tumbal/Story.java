package app.tumbal;

import android.content.Context;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Memuat cerita dari assets/story.txt. */
final class Story {
    static final class Actor {
        int kind;
        float x, z, deg, y, scale = 1f;
    }

    static final class Line {
        String who = "", text = "", need = null;
        boolean neg;
        int scare = -1, sfx = 0;
    }

    static final class Choice {
        String text = "", go = "", need = "", gain = "", flag = "";
    }

    static final class Scene {
        String id = "", title = "";
        int loc, mood;
        String gain = "", flag = "", endLabel = "", moral = "";
        boolean end;
        final List<Actor> actors = new ArrayList<>();
        final List<Line> lines = new ArrayList<>();
        final List<Choice> choices = new ArrayList<>();

        /** Baris yang berlaku menurut benda dan tanda yang dimiliki. */
        List<Line> visibleLines(Set<String> have) {
            List<Line> out = new ArrayList<>();
            for (Line l : lines) {
                if (l.need == null) out.add(l);
                else if (have.contains(l.need) != l.neg) out.add(l);
            }
            return out;
        }
    }

    final Map<String, Scene> scenes = new HashMap<>();

    static int kindOf(String s) {
        switch (s) {
            case "sari": return 1;
            case "naya": return 2;
            case "mira": return 3;
            case "wiryo": return 4;
            case "tall": return 5;
            case "shadow": return 6;
            default: return 0;
        }
    }

    static Story load(Context c) {
        Story st = new Story();
        try {
            InputStream in = c.getAssets().open("story.txt");
            BufferedReader br = new BufferedReader(new InputStreamReader(in, "UTF-8"));
            Scene cur = null;
            String ln;
            while ((ln = br.readLine()) != null) {
                ln = ln.trim();
                if (ln.isEmpty() || ln.startsWith("#")) continue;
                if (ln.startsWith("@scene")) {
                    String[] p = ln.substring(6).split("\\|");
                    cur = new Scene();
                    cur.id = p[0].trim();
                    cur.title = p[1].trim();
                    cur.loc = Integer.parseInt(p[2].trim());
                    cur.mood = Integer.parseInt(p[3].trim());
                    st.scenes.put(cur.id, cur);
                } else if (cur == null) {
                    continue;
                } else if (ln.startsWith("@actors")) {
                    String rest = ln.substring(7).trim();
                    if (!rest.isEmpty()) {
                        for (String a : rest.split(";")) {
                            String[] f = a.trim().split(",");
                            Actor ac = new Actor();
                            ac.kind = kindOf(f[0].trim());
                            ac.x = Float.parseFloat(f[1].trim());
                            ac.z = Float.parseFloat(f[2].trim());
                            ac.deg = Float.parseFloat(f[3].trim());
                            if (f.length > 4) ac.y = Float.parseFloat(f[4].trim());
                            if (f.length > 5) ac.scale = Float.parseFloat(f[5].trim());
                            cur.actors.add(ac);
                        }
                    }
                } else if (ln.startsWith("@gain")) {
                    cur.gain = ln.substring(5).trim();
                } else if (ln.startsWith("@flag")) {
                    cur.flag = ln.substring(5).trim();
                } else if (ln.startsWith("@end")) {
                    cur.end = true;
                    cur.endLabel = ln.substring(4).trim();
                } else if (ln.startsWith("@moral")) {
                    cur.moral = ln.substring(6).trim();
                } else if (ln.startsWith(">")) {
                    String[] f = ln.substring(1).split("\\|", -1);
                    Choice ch = new Choice();
                    ch.text = f[0].trim();
                    ch.go = f.length > 1 ? f[1].trim() : "";
                    ch.need = f.length > 2 ? f[2].trim() : "";
                    ch.gain = f.length > 3 ? f[3].trim() : "";
                    ch.flag = f.length > 4 ? f[4].trim() : "";
                    cur.choices.add(ch);
                } else {
                    Line l = new Line();
                    String t = ln;
                    if (t.startsWith("?")) {
                        int sp = t.indexOf(' ');
                        String cond = t.substring(1, sp);
                        t = t.substring(sp + 1).trim();
                        if (cond.startsWith("!")) {
                            l.neg = true;
                            cond = cond.substring(1);
                        }
                        l.need = cond;
                    }
                    // penanda di akhir baris: ~n jumpscare, ^n efek
                    while (t.length() > 3) {
                        char d = t.charAt(t.length() - 1);
                        char m = t.charAt(t.length() - 2);
                        if (Character.isDigit(d) && (m == '~' || m == '^') && t.charAt(t.length() - 3) == ' ') {
                            if (m == '~') l.scare = d - '0';
                            else l.sfx = d - '0';
                            t = t.substring(0, t.length() - 3).trim();
                        } else {
                            break;
                        }
                    }
                    if (t.startsWith("* ")) {
                        String[] f = t.substring(2).split("\\|", 2);
                        l.who = f[0].trim();
                        l.text = f.length > 1 ? f[1].trim() : "";
                    } else if (t.startsWith("- ")) {
                        l.text = t.substring(2).trim();
                    } else {
                        l.text = t;
                    }
                    cur.lines.add(l);
                }
            }
            br.close();
        } catch (Exception e) {
            throw new RuntimeException("story.txt rusak: " + e);
        }
        return st;
    }
}
