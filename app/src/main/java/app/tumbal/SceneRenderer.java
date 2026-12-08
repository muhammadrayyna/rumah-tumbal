package app.tumbal;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.opengl.GLES20;
import android.opengl.GLUtils;
import android.opengl.GLSurfaceView;
import android.opengl.Matrix;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.FloatBuffer;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;

import javax.microedition.khronos.egl.EGLConfig;
import javax.microedition.khronos.opengles.GL10;

/** Adegan 3D low-poly untuk cerita: ruangan, tokoh, dan jumpscare. */
final class SceneRenderer implements GLSurfaceView.Renderer {
    private static final String VS =
            "uniform mat4 uVP; uniform mat4 uModel; uniform float uSnap;\n"
                    + "attribute vec3 aPos; attribute vec3 aNrm;\n"
                    + "varying vec3 vN; varying vec3 vW; varying vec3 vL;\n"
                    + "void main(){ vec4 w = uModel*vec4(aPos,1.0); vW = w.xyz; vL = aPos;\n"
                    + " vN = (uModel*vec4(aNrm,0.0)).xyz; vec4 p = uVP*w;\n"
                    + " if (uSnap > 0.0) { p.xy = floor(p.xy / p.w * uSnap + 0.5) / uSnap * p.w; }\n"
                    + " gl_Position = p; }\n";
    private static final String FS =
            "precision mediump float;\n"
                    + "uniform sampler2D uTex; uniform float uTs; uniform float uMode;\n"
                    + "uniform vec3 uColor; uniform float uEmis; uniform float uAlpha;\n"
                    + "uniform vec3 uAmb; uniform vec3 uLampPos; uniform vec3 uLampCol;\n"
                    + "uniform vec3 uCam; uniform vec3 uFog; uniform float uFogD; uniform float uFlash;\n"
                    + "uniform vec2 uRes; uniform float uTime; uniform vec4 uFx; uniform float uBright;\n"
                    + "varying vec3 vN; varying vec3 vW; varying vec3 vL;\n"
                    + "void main(){\n"
                    + " vec3 n = normalize(vN);\n"
                    + " vec2 uv;\n"
                    + " if (uMode > 1.5) { uv = clamp(vec2(vL.x + 0.5, 0.5 - vL.y), 0.02, 0.98); if (vL.z > 0.0) uv = vec2(0.02, 0.02); }\n"
                    + " else { vec3 an = abs(n); uv = an.y > 0.6 ? vW.xz : (an.x > an.z ? vW.zy : vW.xy); }\n"
                    + " vec3 tex = texture2D(uTex, uv * uTs).rgb;\n"
                    + " vec3 tl = uLampPos - vW; float dist = length(tl);\n"
                    + " vec3 l = uAmb + uLampCol * max(dot(n, tl / max(dist, 0.001)), 0.0) * (2.4 / (1.0 + 0.16 * dist * dist));\n"
                    + " vec3 vc = uCam - vW; l += vec3(0.5, 0.48, 0.55) * 0.26 * max(dot(n, normalize(vc)), 0.0);\n"
                    + " vec3 base = uColor * tex;\n"
                    + " vec3 c = mix(base * l, base, uEmis);\n"
                    + " float f = clamp(length(vW - uCam) * uFogD, 0.0, 1.0); f = f * f;\n"
                    + " c = mix(c, uFog, f) + vec3(uFlash);\n"
                    + " c *= uBright;\n"
                    + " vec2 fc = gl_FragCoord.xy;\n"
                    + " float bx = mod(fc.x, 4.0), by = mod(fc.y, 4.0);\n"
                    + " float bi = mod(bx * 4.0 + by * 7.0 + floor(bx / 2.0) * 5.0 + floor(by / 2.0) * 3.0, 16.0) / 16.0;\n"
                    + " float dz = uFx.x > 0.5 ? bi : 0.5;\n"
                    + " c = floor(c * 31.0 + dz) / 31.0;\n"
                    + " if (uFx.y > 0.5) c *= 0.88 + 0.12 * mod(floor(fc.y), 2.0);\n"
                    + " if (uFx.z > 0.5) { float h = fract(sin(dot(fc + floor(uTime * 24.0), vec2(12.9898, 78.233))) * 43758.5453); c += (h - 0.5) * 0.07; }\n"
                    + " if (uFx.w > 0.5) { vec2 q = fc / uRes - 0.5; c *= clamp(1.25 - dot(q, q) * 2.1, 0.0, 1.0); }\n"
                    + " gl_FragColor = vec4(c, uAlpha);\n"
                    + "}\n";

    private int prog, aPos, aNrm, uVP, uModel, uColor, uEmis, uAlpha, uAmb, uLampPos, uLampCol, uCam, uFog, uFogD, uFlash, uTex, uTs, uMode, uSnap, uRes, uTime, uFx, uBright;
    private int surfW = 300, surfH = 400;
    private final int[] texIds = new int[16];
    private int curTex = -1;
    private FloatBuffer cube, cyl8, sphere, cone, cylT, sphL;
    private final float[] proj = new float[16], view = new float[16], vp = new float[16];
    private final float[] m = new float[16], root = new float[16];
    private float aspect = 0.8f;
    private long last;
    private final Random rnd = new Random(3);

    private static FloatBuffer buf(float[] a) {
        FloatBuffer f = ByteBuffer.allocateDirect(a.length * 4).order(ByteOrder.nativeOrder()).asFloatBuffer();
        f.put(a).position(0);
        return f;
    }

    private static float[] makeCube() {
        float[][] n = {{1, 0, 0}, {-1, 0, 0}, {0, 1, 0}, {0, -1, 0}, {0, 0, 1}, {0, 0, -1}};
        float[] out = new float[36 * 6];
        int o = 0;
        for (int f = 0; f < 6; f++) {
            float nx = n[f][0], ny = n[f][1], nz = n[f][2];
            // dua vektor tegak lurus pada bidang
            float ux, uy, uz, vx, vy, vz;
            if (nx != 0) {
                ux = 0; uy = 1; uz = 0; vx = 0; vy = 0; vz = 1;
            } else if (ny != 0) {
                ux = 1; uy = 0; uz = 0; vx = 0; vy = 0; vz = 1;
            } else {
                ux = 1; uy = 0; uz = 0; vx = 0; vy = 1; vz = 0;
            }
            float[][] q = {{-1, -1}, {1, -1}, {1, 1}, {-1, 1}};
            int[] idx = {0, 1, 2, 0, 2, 3};
            for (int i : idx) {
                float a = q[i][0] * 0.5f, b = q[i][1] * 0.5f;
                out[o++] = nx * 0.5f + ux * a + vx * b;
                out[o++] = ny * 0.5f + uy * a + vy * b;
                out[o++] = nz * 0.5f + uz * a + vz * b;
                out[o++] = nx;
                out[o++] = ny;
                out[o++] = nz;
            }
        }
        return out;
    }

    private static float[] makeCone() {
        int n = 6;
        float[] out = new float[n * 6 * 6];
        int o = 0;
        for (int i = 0; i < n; i++) {
            double a0 = i * 2 * Math.PI / n, a1 = (i + 1) * 2 * Math.PI / n;
            float x0 = (float) Math.cos(a0) * 0.5f, z0 = (float) Math.sin(a0) * 0.5f;
            float x1 = (float) Math.cos(a1) * 0.5f, z1 = (float) Math.sin(a1) * 0.5f;
            // sisi miring
            float mx = (x0 + x1) * 0.5f, mz = (z0 + z1) * 0.5f;
            float nl = (float) Math.sqrt(mx * mx + mz * mz + 0.25f * 0.25f);
            float nx = mx / nl, ny = 0.25f / nl, nz = mz / nl;
            float[][] side = {{x0, -0.5f, z0}, {x1, -0.5f, z1}, {0, 0.5f, 0}};
            for (float[] p : side) {
                out[o++] = p[0]; out[o++] = p[1]; out[o++] = p[2];
                out[o++] = nx; out[o++] = ny; out[o++] = nz;
            }
            // alas
            float[][] base = {{0, -0.5f, 0}, {x1, -0.5f, z1}, {x0, -0.5f, z0}};
            for (float[] p : base) {
                out[o++] = p[0]; out[o++] = p[1]; out[o++] = p[2];
                out[o++] = 0; out[o++] = -1; out[o++] = 0;
            }
        }
        return out;
    }

    private static float[] makeSphere(int R, int S) {
        float[] out = new float[R * S * 6 * 6];
        int o = 0;
        for (int i = 0; i < R; i++) {
            for (int j = 0; j < S; j++) {
                double p0 = Math.PI * i / R, p1 = Math.PI * (i + 1) / R;
                double t0 = 2 * Math.PI * j / S, t1 = 2 * Math.PI * (j + 1) / S;
                double[][] q = {{p0, t0}, {p1, t0}, {p1, t1}, {p0, t0}, {p1, t1}, {p0, t1}};
                for (double[] a : q) {
                    float x = (float) (Math.sin(a[0]) * Math.cos(a[1])), y = (float) Math.cos(a[0]), z = (float) (Math.sin(a[0]) * Math.sin(a[1]));
                    out[o++] = x * 0.5f; out[o++] = y * 0.5f; out[o++] = z * 0.5f;
                    out[o++] = x; out[o++] = y; out[o++] = z;
                }
            }
        }
        return out;
    }

    private static float[] makeCyl(int n, float rb, float rt) {
        float[] out = new float[n * 12 * 6];
        int o = 0;
        for (int i = 0; i < n; i++) {
            double a0 = 2 * Math.PI * i / n, a1 = 2 * Math.PI * (i + 1) / n;
            float c0 = (float) Math.cos(a0), s0 = (float) Math.sin(a0), c1 = (float) Math.cos(a1), s1 = (float) Math.sin(a1);
            float[][] v = {
                    {c0 * .5f * rb, -.5f, s0 * .5f * rb, c0, 0, s0}, {c1 * .5f * rb, -.5f, s1 * .5f * rb, c1, 0, s1}, {c1 * .5f * rt, .5f, s1 * .5f * rt, c1, 0, s1},
                    {c0 * .5f * rb, -.5f, s0 * .5f * rb, c0, 0, s0}, {c1 * .5f * rt, .5f, s1 * .5f * rt, c1, 0, s1}, {c0 * .5f * rt, .5f, s0 * .5f * rt, c0, 0, s0},
                    {0, .5f, 0, 0, 1, 0}, {c1 * .5f * rt, .5f, s1 * .5f * rt, 0, 1, 0}, {c0 * .5f * rt, .5f, s0 * .5f * rt, 0, 1, 0},
                    {0, -.5f, 0, 0, -1, 0}, {c0 * .5f * rb, -.5f, s0 * .5f * rb, 0, -1, 0}, {c1 * .5f * rb, -.5f, s1 * .5f * rb, 0, -1, 0}};
            for (float[] p : v) for (float f : p) out[o++] = f;
        }
        return out;
    }

    private static int shader(int type, String src) {
        int s = GLES20.glCreateShader(type);
        GLES20.glShaderSource(s, src);
        GLES20.glCompileShader(s);
        return s;
    }

    private static int clampC(int v) {
        return v < 0 ? 0 : (v > 255 ? 255 : v);
    }

    private static int makeTex(int kind) {
        int S = kind == 0 ? 2 : 128;
        int[] px = new int[S * S];
        Random rn = new Random(kind * 31L + 7);
        int br = 255, bg = 255, bb = 255, nz = 0;
        switch (kind) {
            case 1: br = 236; bg = 234; bb = 229; nz = 5; break;
            case 2: br = 216; bg = 215; bb = 212; nz = 4; break;
            case 3: br = 205; bg = 211; bb = 232; nz = 4; break;
            case 4: br = 46; bg = 46; bb = 50; nz = 10; break;
            case 5: br = 150; bg = 72; bb = 34; nz = 6; break;
            case 6: br = 90; bg = 138; bb = 66; nz = 14; break;
            case 7: br = 190; bg = 92; bb = 48; nz = 8; break;
            case 8: br = 188; bg = 187; bb = 183; nz = 8; break;
            case 11: br = 118; bg = 88; bb = 60; nz = 9; break;
            case 12: br = 132; bg = 131; bb = 122; nz = 14; break;
            case 13: br = 255; bg = 255; bb = 255; nz = 0; break;
            case 14: br = 255; bg = 255; bb = 255; nz = 0; break;
            case 15: br = 222; bg = 214; bb = 196; nz = 4; break;
            case 10: br = 255; bg = 255; bb = 255; nz = 0; break;
            case 9: br = 222; bg = 224; bb = 230; nz = 20; break;
            default: break;
        }
        for (int i = 0; i < px.length; i++) {
            int d = nz == 0 ? 0 : rn.nextInt(nz * 2 + 1) - nz;
            int r = br + d, g = bg + d, b = bb + d;
            if (kind == 4 && rn.nextInt(6) == 0) {
                int s2 = 50 + rn.nextInt(60);
                r = s2;
                g = s2;
                b = s2;
            }
            px[i] = 0xFF000000 | (clampC(r) << 16) | (clampC(g) << 8) | clampC(b);
        }
        Bitmap bm = Bitmap.createBitmap(S, S, Bitmap.Config.ARGB_8888);
        bm.setPixels(px, 0, S, 0, 0, S, S);
        if (kind != 0) {
            Canvas c = new Canvas(bm);
            Paint p = new Paint();
            p.setAntiAlias(false);
            if (kind == 1 || kind == 8) {
                p.setStyle(Paint.Style.FILL);
                for (int i = 0; i < 7; i++) {
                    p.setColor((12 << 24) | (60 << 16) | (55 << 8) | 45);
                    c.drawCircle(rn.nextInt(S), rn.nextInt(S), 6 + rn.nextInt(14), p);
                }
            }
            if (kind == 2 || kind == 3) {
                p.setStyle(Paint.Style.FILL);
                if (kind == 3) {
                    for (int i = 0; i < 70; i++) {
                        p.setColor(0xFF96A0D7);
                        float rr = 1 + rn.nextInt(2);
                        c.drawCircle(rn.nextInt(S), rn.nextInt(S), rr, p);
                    }
                }
                p.setColor(kind == 2 ? 0xFFA8A8A6 : 0xFFAAAFC8);
                c.drawRect(0, 0, S, 2, p);
                c.drawRect(0, 0, 2, S, p);
                c.drawRect(0, 64, S, 66, p);
                c.drawRect(64, 0, 66, S, p);
            }
            if (kind == 5) {
                p.setStyle(Paint.Style.STROKE);
                p.setStrokeWidth(3);
                p.setColor(0xFF642D16);
                c.drawRect(14, 12, 114, 56, p);
                c.drawRect(14, 72, 114, 116, p);
                p.setStyle(Paint.Style.FILL);
                for (int i = 0; i < 7; i++) {
                    p.setColor((110 << 24) | (175 << 16) | (35 << 8) | 25);
                    c.drawCircle(rn.nextInt(S), rn.nextInt(S), 4 + rn.nextInt(8), p);
                }
                for (int i = 0; i < 14; i++) {
                    p.setColor((40 << 24) | (80 << 16) | (35 << 8) | 15);
                    int x = rn.nextInt(S);
                    c.drawRect(x, 0, x + 1, S, p);
                }
            }
            if (kind == 7) {
                p.setStyle(Paint.Style.FILL);
                for (int y = 0; y < S; y += 16) {
                    p.setColor(0xFF8C3C1E);
                    c.drawRect(0, y, S, y + 2, p);
                    for (int x = (y / 16 % 2) * 8; x < S; x += 16) c.drawRect(x, y, x + 1, y + 16, p);
                }
            }
            if (kind == 10) {
                p.setAntiAlias(true);
                for (int e = 0; e < 2; e++) {
                    float ex = e == 0 ? 34f : 94f;
                    p.setStyle(Paint.Style.FILL);
                    p.setColor(0xFFFFFFFF);
                    c.drawOval(ex - 11, 51, ex + 11, 62, p);
                    p.setStyle(Paint.Style.STROKE);
                    p.setStrokeWidth(2.2f);
                    p.setColor(0xFF4A3830);
                    c.drawOval(ex - 11, 51, ex + 11, 62, p);
                    p.setStyle(Paint.Style.FILL);
                    p.setColor(0xFF3A281F);
                    c.drawCircle(ex, 56.5f, 4.6f, p);
                    p.setColor(0xFF0E0A08);
                    c.drawCircle(ex, 56.5f, 2.3f, p);
                    p.setStyle(Paint.Style.STROKE);
                    p.setStrokeWidth(4f);
                    p.setStrokeCap(Paint.Cap.ROUND);
                    p.setColor(0xFF4A3426);
                    c.drawLine(ex - 13, e == 0 ? 42 : 40, ex + 12, e == 0 ? 40 : 42, p);
                }
                p.setStyle(Paint.Style.FILL);
                p.setColor(0x60F0A0A0);
                c.drawCircle(22, 78, 11, p);
                c.drawCircle(106, 78, 11, p);
                p.setColor(0x40B08060);
                c.drawRect(62, 58, 66, 78, p);
                p.setColor(0xFFC0A088);
                c.drawCircle(58, 82, 2.2f, p);
                c.drawCircle(70, 82, 2.2f, p);
                p.setColor(0xFFE89090);
                c.drawOval(51, 96, 77, 106, p);
                p.setStyle(Paint.Style.STROKE);
                p.setStrokeWidth(2f);
                p.setColor(0xFF8A4A44);
                c.drawLine(51, 100, 77, 100, p);
            }
            if (kind == 11) {
                p.setStyle(Paint.Style.FILL);
                for (int y = 0; y < S; y += 32) {
                    p.setColor(0xB0301C0C);
                    c.drawRect(0, y, S, y + 2, p);
                    for (int i = 0; i < 6; i++) {
                        p.setColor(0x30301C0C);
                        c.drawRect(rn.nextInt(S), y + 3, rn.nextInt(S), y + 5, p);
                    }
                }
            }
            if (kind == 12) {
                p.setStyle(Paint.Style.FILL);
                for (int y = 0; y < S; y += 32) {
                    p.setColor(0xC0282824);
                    c.drawRect(0, y, S, y + 3, p);
                    for (int x = (y / 32 % 2) * 32; x < S; x += 64) c.drawRect(x, y, x + 3, y + 32, p);
                }
                for (int i = 0; i < 6; i++) {
                    p.setColor(0x30102010);
                    c.drawCircle(rn.nextInt(S), rn.nextInt(S), 8 + rn.nextInt(14), p);
                }
            }
            if (kind == 15) {
                p.setStyle(Paint.Style.FILL);
                for (int x = 0; x < S; x += 16) {
                    p.setColor(0x40604030);
                    c.drawRect(x, 0, x + 5, S, p);
                }
                for (int i = 0; i < 5; i++) {
                    p.setColor(0x40201808);
                    c.drawCircle(rn.nextInt(S), rn.nextInt(S), 10 + rn.nextInt(20), p);
                }
            }
            if (kind == 14) {
                p.setAntiAlias(true);
                p.setStyle(Paint.Style.FILL);
                p.setColor(0xFF0A0606);
                c.drawOval(14, 40, 52, 82, p);
                c.drawOval(76, 40, 114, 82, p);
                p.setColor(0xFFFFFFFF);
                c.drawCircle(33, 62, 3f, p);
                c.drawCircle(95, 62, 3f, p);
                p.setColor(0xFF120808);
                c.drawOval(38, 92, 90, 126, p);
                p.setColor(0xFFE0E0D8);
                for (int i = 0; i < 6; i++) c.drawRect(42 + i * 8, 94, 46 + i * 8, 102, p);
                p.setColor(0x60000000);
                for (int i = 0; i < 9; i++) c.drawRect(rn.nextInt(S), 0, rn.nextInt(S) + 1, 36, p);
            }
            if (kind == 9) {
                p.setStyle(Paint.Style.FILL);
                for (int i = 0; i < 40; i++) {
                    p.setColor((38 << 24) | 0xFFFFFF);
                    int x = rn.nextInt(S);
                    c.drawRect(x, 0, x + 1, S, p);
                }
                for (int i = 0; i < 9; i++) {
                    p.setColor((28 << 24) | 0xFFFFFF);
                    c.drawCircle(rn.nextInt(S), rn.nextInt(S), 10 + rn.nextInt(18), p);
                }
            }
            if (kind == 6) {
                p.setStyle(Paint.Style.FILL);
                for (int i = 0; i < 220; i++) {
                    p.setColor(0xFF4C7A38);
                    c.drawRect(rn.nextInt(S), rn.nextInt(S), rn.nextInt(S) % 3 + 1, 2, p);
                }
            }
        }
        int[] id = new int[1];
        GLES20.glGenTextures(1, id, 0);
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, id[0]);
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_NEAREST_MIPMAP_NEAREST);
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_NEAREST);
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_REPEAT);
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_REPEAT);
        GLUtils.texImage2D(GLES20.GL_TEXTURE_2D, 0, bm, 0);
        GLES20.glGenerateMipmap(GLES20.GL_TEXTURE_2D);
        bm.recycle();
        return id[0];
    }


    // ===== keadaan yang diatur dari UI =====
    private final Object lock = new Object();
    private int pLoc, pMood;
    private Story.Actor[] pActors = new Story.Actor[0];
    private boolean pDirty = true;
    private int pScare = -1;
    private float pBlack = 0f;

    void setScene(int loc, int mood, List<Story.Actor> a) {
        synchronized (lock) {
            pLoc = loc;
            pMood = mood;
            pActors = a.toArray(new Story.Actor[0]);
            pDirty = true;
        }
    }

    void scare(int kind) {
        synchronized (lock) {
            pScare = kind;
        }
    }

    void blackout(float secs) {
        synchronized (lock) {
            pBlack = secs;
        }
    }

    // ===== keadaan di thread GL =====
    private static final class Prop {
        int mesh, col, tex;
        float x, y, z, sx, sy, sz, ry, rx, ts, emis;
    }

    private final ArrayList<Prop> props = new ArrayList<>();
    private Story.Actor[] actors = new Story.Actor[0];
    private int loc, mood;
    private float lampX, lampY, lampZ, lampR, lampG, lampB;
    private float[] cam = {0, 1.35f, 3.3f, 0, 1.15f, -3f};
    private float[] fog = {0.03f, 0.03f, 0.05f}, amb = {0.2f, 0.19f, 0.24f};
    private float fogRange = 16f;
    private float sceneT, time, scareT = -1f, blackT;
    private int scareKind;

    private static final int CU = 0, CY = 1, SP = 2, CO = 3, CT = 4, SL = 5;

    private void add(int mesh, float x, float y, float z, float sx, float sy, float sz, float ry, float rx, int col, int tex, float ts, float emis) {
        Prop p = new Prop();
        p.mesh = mesh; p.x = x; p.y = y; p.z = z; p.sx = sx; p.sy = sy; p.sz = sz; p.ry = ry; p.rx = rx;
        p.col = col; p.tex = tex; p.ts = ts; p.emis = emis;
        props.add(p);
    }

    private void B(float x, float y, float z, float sx, float sy, float sz, int col, int tex, float ts) {
        add(CU, x, y, z, sx, sy, sz, 0, 0, col, tex, ts, 0f);
    }

    private void E(float x, float y, float z, float sx, float sy, float sz, int col) {
        add(CU, x, y, z, sx, sy, sz, 0, 0, col, 0, 0f, 1f);
    }

    private void C(float x, float y, float z, float sx, float sy, float sz, int col) {
        add(CY, x, y, z, sx, sy, sz, 0, 0, col, 0, 0f, 0f);
    }

    private void S(float x, float y, float z, float sx, float sy, float sz, int col, float emis) {
        add(SP, x, y, z, sx, sy, sz, 0, 0, col, 0, 0f, emis);
    }

    private void room(float w, float h, int floorTex, float fts, int floorCol, int wallTex, float wts, int wallCol) {
        B(0, -0.1f, -0.25f, w, 0.2f, 8.5f, floorCol, floorTex, fts);
        B(0, h / 2, -4.55f, w, h, 0.1f, wallCol, wallTex, wts);
        B(-w / 2 - 0.05f, h / 2, -0.25f, 0.1f, h, 8.5f, wallCol, wallTex, wts);
        B(w / 2 + 0.05f, h / 2, -0.25f, 0.1f, h, 8.5f, wallCol, wallTex, wts);
        B(0, h + 0.05f, -0.25f, w, 0.1f, 8.5f, 0x1A1614, 1, 0.3f);
    }

    private void tree(float x, float z, float s) {
        C(x, 1.2f * s, z, 0.4f * s, 2.4f * s, 0.4f * s, 0x2A1E14);
        add(CO, x, 3.2f * s, z, 2.2f * s, 2.6f * s, 2.2f * s, 0, 0, 0x14261A, 0, 0f, 0f);
        add(CO, x, 4.4f * s, z, 1.5f * s, 2.0f * s, 1.5f * s, 0, 0, 0x16301E, 0, 0f, 0f);
    }

    private void setCam(float cx, float cy, float cz, float tx, float ty, float tz) {
        cam = new float[]{cx, cy, cz, tx, ty, tz};
    }

    private void build(int l, int md) {
        props.clear();
        setCam(0, 1.35f, 3.3f, 0, 1.15f, -3f);
        boolean outdoor = l == 0 || l == 4 || l == 11;
        // suasana
        switch (md) {
            case 1:
                amb = new float[]{0.14f, 0.07f, 0.08f};
                fog = new float[]{0.06f, 0.015f, 0.02f};
                lampR = 1.0f; lampG = 0.32f; lampB = 0.22f;
                break;
            case 2:
                amb = new float[]{0.52f, 0.46f, 0.44f};
                fog = new float[]{0.78f, 0.62f, 0.52f};
                lampR = 1.0f; lampG = 0.8f; lampB = 0.6f;
                break;
            case 3:
                amb = new float[]{0.045f, 0.045f, 0.065f};
                fog = new float[]{0.01f, 0.01f, 0.02f};
                lampR = 0.7f; lampG = 0.55f; lampB = 0.4f;
                break;
            default:
                amb = new float[]{0.19f, 0.185f, 0.24f};
                fog = new float[]{0.035f, 0.035f, 0.055f};
                lampR = 1.0f; lampG = 0.74f; lampB = 0.44f;
                break;
        }
        fogRange = md == 2 ? 24f : (outdoor ? 12f : 17f);
        lampX = 0; lampY = 2.3f; lampZ = -2f;
        switch (l) {
            case 0: {
                setCam(0, 1.7f, 3.8f, 0, 2.4f, -8f);
                lampX = 0; lampY = 1.2f; lampZ = -1f;
                lampR *= 0.55f; lampG *= 0.55f; lampB *= 0.6f;
                B(0, -0.1f, -6, 60, 0.2f, 60, 0x2C3C2A, 6, 0.25f);
                if (md == 2) {
                    // reruntuhan rumah setelah ritual selesai
                    B(-2.5f, 0.6f, -8.5f, 3.5f, 1.2f, 1.8f, 0x6E6A60, 1, 0.3f);
                    add(CU, 1.8f, 0.8f, -8.8f, 2.8f, 1.6f, 1.6f, 25, 0, 0x5E5A50, 1, 0.3f, 0f);
                    add(CU, 0.2f, 0.35f, -7.4f, 3.0f, 0.7f, 1.2f, -15, 8, 0x3A2A22, 7, 0.4f, 0f);
                    add(CU, -0.8f, 1.4f, -9.4f, 0.4f, 2.8f, 0.4f, 0, 14, 0x3A2A1E, 11, 0.4f, 0f);
                    for (int i = 0; i < 9; i++) {
                        float a = i * 0.9f;
                        S(-1.8f + (float) Math.cos(a) * 1.0f, 0.08f + 0.05f * (i % 3), -4.6f + (float) Math.sin(a) * 0.6f, 0.14f, 0.1f, 0.14f, 0xF2F0E6, 0.5f);
                    }
                    S(-6, 3.2f, -22, 5, 5, 5, 0xFFB070, 1f);
                } else {
                    B(0, 2.2f, -9, 9, 4.4f, 2, 0x8E8A80, 1, 0.3f);
                    B(0, 4.7f, -9, 10, 0.6f, 3, 0x2A2220, 7, 0.4f);
                    B(0, 0.1f, -7.3f, 2.2f, 0.2f, 1.2f, 0x6E6E68, 8, 0.4f);
                    B(0, 1.1f, -7.96f, 1.1f, 2.2f, 0.1f, 0x3A1E10, 5, 0.45f);
                    B(-2.6f, 1.6f, -7.96f, 1.1f, 1.4f, 0.1f, 0x0A0A10, 0, 0f);
                    B(2.6f, 1.6f, -7.96f, 1.1f, 1.4f, 0.1f, 0x0A0A10, 0, 0f);
                    B(-1.2f, 3.4f, -7.96f, 1.0f, 1.3f, 0.1f, 0x0A0A10, 0, 0f);
                    E(1.2f, 3.4f, -7.95f, 1.0f, 1.3f, 0.08f, 0xE0B060);
                    S(4.5f, 8f, -22, 2.4f, 2.4f, 2.4f, 0xE8E8D8, 1f);
                }
                for (int i = 0; i < 8; i++) {
                    B(-5.5f + i * 0.5f, 0.6f, -3.2f, 0.06f, 1.2f, 0.06f, 0x101012, 0, 0f);
                    B(1.8f + i * 0.5f, 0.6f, -3.2f, 0.06f, 1.2f, 0.06f, 0x101012, 0, 0f);
                }
                B(-3.7f, 1.15f, -3.2f, 4f, 0.06f, 0.06f, 0x101012, 0, 0f);
                B(3.55f, 1.15f, -3.2f, 4f, 0.06f, 0.06f, 0x101012, 0, 0f);
                tree(-6f, -6f, 1.2f);
                tree(6.5f, -7f, 1.4f);
                break;
            }
            case 1: {
                room(5.5f, 3f, 11, 0.5f, 0x6B4A32, 15, 0.4f, 0xB8A080);
                lampY = 2.3f; lampZ = -2f;
                B(0, 0.01f, -1.5f, 3f, 0.02f, 2.2f, 0x5A1E1E, 0, 0f);
                B(0, 0.75f, -3.2f, 1.6f, 0.08f, 0.8f, 0x4A2E1A, 11, 0.5f);
                for (int i = 0; i < 4; i++) B(i % 2 == 0 ? -0.7f : 0.7f, 0.37f, i < 2 ? -3.5f : -2.9f, 0.08f, 0.74f, 0.08f, 0x3A2214, 11, 0.5f);
                B(0, 1.02f, -3.25f, 0.55f, 0.42f, 0.05f, 0x1A1410, 0, 0f);
                B(0, 1.02f, -3.22f, 0.45f, 0.32f, 0.02f, 0xCFC8B8, 0, 0f);
                B(2.0f, 0.6f, -3.6f, 0.9f, 1.2f, 0.55f, 0x3A2415, 11, 0.5f);
                add(CY, 0, 2.1f, -4.45f, 0.8f, 0.08f, 0.8f, 0, 90, 0xE8E0D0, 0, 0f, 0.15f);
                B(0, 2.1f, -4.4f, 0.04f, 0.28f, 0.03f, 0x151010, 0, 0f);
                B(0.1f, 2.05f, -4.4f, 0.2f, 0.04f, 0.03f, 0x151010, 0, 0f);
                E(-2.74f, 1.7f, -2.5f, 0.06f, 1.2f, 1.0f, 0x1C2538);
                S(0, 2.5f, -2f, 0.3f, 0.3f, 0.3f, 0xFFE0A0, 1f);
                C(0, 2.8f, -2f, 0.03f, 0.6f, 0.03f, 0x111111);
                break;
            }
            case 2: {
                room(5f, 3f, 2, 0.5f, 0x9A9A98, 3, 0.4f, 0xBFC4D8);
                lampY = 2.3f; lampZ = -2.4f;
                B(0, 0.75f, -2.8f, 1.5f, 0.08f, 0.9f, 0x6B4A2E, 11, 0.5f);
                for (int i = 0; i < 4; i++) B(i % 2 == 0 ? -0.65f : 0.65f, 0.37f, i < 2 ? -3.15f : -2.45f, 0.07f, 0.74f, 0.07f, 0x4A3220, 11, 0.5f);
                add(CY, -0.35f, 0.82f, -2.8f, 0.3f, 0.03f, 0.3f, 0, 0, 0xE8E8E8, 0, 0f, 0.25f);
                add(CY, 0.35f, 0.82f, -2.8f, 0.3f, 0.03f, 0.3f, 0, 0, 0xE8E8E8, 0, 0f, 0.25f);
                S(-0.35f, 0.88f, -2.8f, 0.18f, 0.1f, 0.18f, 0xF8F6F0, 0.4f);
                S(0.35f, 0.88f, -2.8f, 0.18f, 0.1f, 0.18f, 0xF8F6F0, 0.4f);
                B(1.8f, 0.5f, -4.0f, 1.0f, 1.0f, 0.7f, 0x2A2A2E, 0, 0f);
                E(1.8f, 1.02f, -3.9f, 0.25f, 0.03f, 0.25f, 0xFF6A20);
                B(-1.6f, 1.9f, -4.3f, 1.6f, 0.9f, 0.5f, 0x5A3A22, 11, 0.5f);
                add(CU, -0.7f, 1.9f, -3.9f, 0.04f, 0.9f, 0.5f, 40, 0, 0x4A2E1A, 11, 0.5f, 0f);
                add(CY, -1.6f, 0.4f, -4.0f, 0.6f, 0.8f, 0.6f, 0, 0, 0x6A6A70, 0, 0f, 0f);
                S(0, 2.5f, -2.4f, 0.26f, 0.26f, 0.26f, 0xFFE8B8, 1f);
                break;
            }
            case 3: {
                room(5f, 3f, 11, 0.5f, 0x5C4230, 15, 0.4f, 0xA88890);
                lampX = -0.2f; lampY = 1.1f; lampZ = -3.3f;
                lampR *= 0.8f; lampG *= 0.8f; lampB *= 0.7f;
                B(-1.6f, 0.35f, -3.2f, 1.2f, 0.5f, 2.2f, 0x7A6A8A, 0, 0f);
                B(-1.6f, 0.68f, -4.1f, 1.0f, 0.18f, 0.35f, 0xE0D8E0, 0, 0f);
                B(1.4f, 1.2f, -4.1f, 1.6f, 2.4f, 0.7f, 0x4A2E1E, 11, 0.5f);
                B(1.4f, 1.2f, -3.74f, 0.04f, 2.3f, 0.05f, 0x000000, 0, 0f);
                if (md == 1) add(CU, 0.75f, 1.2f, -3.45f, 0.04f, 2.3f, 0.65f, 35, 0, 0x4A2E1E, 11, 0.5f, 0f);
                B(-0.2f, 0.35f, -4.1f, 0.5f, 0.7f, 0.5f, 0x5A3A22, 11, 0.5f);
                S(-0.2f, 0.9f, -4.1f, 0.35f, 0.35f, 0.35f, 0xFFF0B0, 0.9f);
                B(-0.8f, 1.8f, -4.45f, 0.5f, 0.7f, 0.03f, 0xD0B040, 0, 0f);
                B(0.0f, 1.9f, -4.45f, 0.5f, 0.7f, 0.03f, 0x4060A0, 0, 0f);
                S(-1.1f, 0.8f, -2.6f, 0.3f, 0.3f, 0.28f, 0xF2EEEA, 0f);
                C(-1.18f, 1.02f, -2.6f, 0.07f, 0.25f, 0.05f, 0xF2EEEA);
                C(-1.02f, 1.02f, -2.6f, 0.07f, 0.25f, 0.05f, 0xF2EEEA);
                B(0.2f, 0.28f, -1.7f, 0.42f, 0.05f, 0.42f, 0x8A6A44, 11, 0.5f);
                B(0.2f, 0.52f, -1.5f, 0.42f, 0.45f, 0.05f, 0x8A6A44, 11, 0.5f);
                for (int i = 0; i < 4; i++) B(i % 2 == 0 ? 0.03f : 0.37f, 0.13f, i < 2 ? -1.88f : -1.52f, 0.05f, 0.26f, 0.05f, 0x6A4A2E, 11, 0.5f);
                break;
            }
            case 4: {
                setCam(0, 1.5f, 2.2f, 0, 0.9f, -2.6f);
                lampX = 0; lampY = 2.6f; lampZ = -2.2f;
                lampR = 0.45f; lampG = 0.55f; lampB = 0.85f;
                B(0, -0.1f, -3, 40, 0.2f, 30, 0x24331F, 6, 0.25f);
                add(CY, 0, 0.45f, -2.6f, 1.7f, 0.9f, 1.7f, 0, 0, 0x6A6A60, 12, 0.4f, 0f);
                add(CU, 0, 0.95f, -2.6f, 1.8f, 0.06f, 0.28f, 20, 0, 0x4A3A28, 11, 0.5f, 0f);
                add(CU, 0, 0.99f, -2.6f, 1.8f, 0.06f, 0.28f, -40, 0, 0x433424, 11, 0.5f, 0f);
                add(CU, 0, 1.03f, -2.6f, 1.8f, 0.06f, 0.28f, 75, 0, 0x4A3A28, 11, 0.5f, 0f);
                add(CY, 0, 0.88f, -2.6f, 1.78f, 0.12f, 1.78f, 0, 0, 0x701212, 0, 0f, 0f);
                add(CU, 0.5f, 1.07f, -2.3f, 0.3f, 0.03f, 0.9f, 15, 0, 0x8A1A1A, 0, 0f, 0f);
                B(0, 2f, -5.4f, 14, 4f, 0.4f, 0x8A8478, 1, 0.3f);
                E(2.2f, 1.9f, -5.17f, 0.8f, 1.0f, 0.05f, 0xD8A850);
                tree(-3.5f, -4.2f, 1.1f);
                tree(4f, -4.5f, 1.2f);
                tree(-6f, -2f, 1.0f);
                break;
            }
            case 5: {
                setCam(0, 1.5f, 1.8f, 0, 0.9f, -3f);
                lampX = 0; lampY = 1.5f; lampZ = -2.3f;
                room(3.6f, 3.2f, 12, 0.4f, 0x4A4A44, 12, 0.4f, 0x58584F);
                B(-1.72f, 1.5f, -2.0f, 0.05f, 3f, 0.05f, 0x2A2A2E, 0, 0f);
                B(-1.72f, 1.5f, -1.6f, 0.05f, 3f, 0.05f, 0x2A2A2E, 0, 0f);
                for (int i = 0; i < 6; i++) B(-1.72f, 0.4f + i * 0.5f, -1.8f, 0.05f, 0.05f, 0.45f, 0x2A2A2E, 0, 0f);
                C(0, 2.6f, -2.8f, 0.04f, 1.2f, 0.04f, 0x3A2A1E);
                add(CO, 0, 1.6f, -2.8f, 0.55f, 0.7f, 0.55f, 0, 0, 0xB8962A, 0, 0f, 0.35f);
                S(0, 1.28f, -2.8f, 0.14f, 0.14f, 0.14f, 0x8A6A1A, 0.2f);
                add(CY, -0.6f, 0.05f, -2.0f, 0.3f, 0.04f, 0.3f, 0, 0, 0xE8D8C8, 0, 0f, 0.1f);
                B(0.5f, 0.05f, -2.2f, 0.4f, 0.03f, 0.03f, 0xA01818, 0, 0f);
                S(0.9f, 0.1f, -2.4f, 0.28f, 0.2f, 0.28f, 0x111010, 0f);
                break;
            }
            case 6: {
                lampX = 0; lampY = 1.0f; lampZ = -3f;
                room(4f, 2.8f, 11, 0.5f, 0x4A3A28, 11, 0.5f, 0x5A4630);
                B(0, 0.7f, -3.3f, 1.8f, 0.08f, 0.9f, 0x3A2A1A, 11, 0.5f);
                for (int i = 0; i < 4; i++) B(i % 2 == 0 ? -0.8f : 0.8f, 0.35f, i < 2 ? -3.65f : -2.95f, 0.07f, 0.7f, 0.07f, 0x2A1E12, 11, 0.5f);
                S(0.3f, 0.95f, -3.3f, 0.22f, 0.3f, 0.22f, 0xFFB850, 1f);
                for (int i = 0; i < 6; i++) add(CU, -1.5f + i * 0.55f, 1.7f + (i % 2) * 0.25f, -4.44f, 0.45f, 0.6f, 0.02f, 0, 0, 0xD8D2C0, 0, 0f, 0.15f);
                E(-1.95f, 1.6f, -2.0f, 0.05f, 0.9f, 0.9f, 0x1A2438);
                B(1.3f, 0.25f, -2.2f, 0.4f, 0.5f, 0.4f, 0x3A2A1A, 11, 0.5f);
                break;
            }
            case 7: {
                setCam(0, 1.5f, 1.8f, 0, -0.1f, -4.3f);
                lampX = 0; lampY = 2.4f; lampZ = -1.5f;
                lampR *= 0.8f; lampG *= 0.8f; lampB *= 0.8f;
                B(0, -0.1f, 1.0f, 2.6f, 0.2f, 3.4f, 0x777770, 8, 0.4f);
                for (int i = 0; i < 7; i++) B(0, -0.1f - 0.22f * i - 0.22f, -0.7f - i * 0.5f, 2.6f, 0.2f, 0.5f, 0x707068, 8, 0.4f);
                B(-1.35f, 0.5f, -1.0f, 0.1f, 6f, 8f, 0x8A857A, 1, 0.3f);
                B(1.35f, 0.5f, -1.0f, 0.1f, 6f, 8f, 0x8A857A, 1, 0.3f);
                B(0, 3.0f, -1.0f, 2.8f, 0.1f, 8f, 0x1A1614, 1, 0.3f);
                B(0, -0.2f, -4.6f, 2.8f, 6f, 0.2f, 0x2A2A2E, 8, 0.4f);
                B(0, -0.55f, -4.4f, 1.5f, 2.0f, 0.15f, 0x30333A, 0, 0f);
                add(CY, 0, -0.45f, -4.3f, 0.55f, 0.04f, 0.55f, 0, 90, 0xC8201A, 0, 0f, 0.8f);
                B(0.45f, -0.6f, -4.3f, 0.06f, 0.1f, 0.03f, 0x000000, 0, 0f);
                S(0, 2.6f, -1.5f, 0.2f, 0.2f, 0.2f, 0xFFD890, 1f);
                break;
            }
            case 8: {
                room(5f, 3f, 2, 0.5f, 0x8A8A86, 1, 0.3f, 0x9A8E78);
                lampY = 2.2f; lampZ = -2.6f;
                B(0, 0.75f, -2.7f, 1.6f, 0.08f, 2.4f, 0x5A3A22, 11, 0.5f);
                for (int i = 0; i < 4; i++) B(i % 2 == 0 ? -0.7f : 0.7f, 0.37f, i < 2 ? -3.7f : -1.7f, 0.08f, 0.74f, 0.08f, 0x3A2214, 11, 0.5f);
                for (int i = 0; i < 3; i++) {
                    B(-1.1f, 0.45f, -3.5f + i * 0.9f, 0.4f, 0.06f, 0.4f, 0x4A2E1A, 11, 0.5f);
                    B(-1.3f, 0.75f, -3.5f + i * 0.9f, 0.05f, 0.6f, 0.4f, 0x4A2E1A, 11, 0.5f);
                }
                B(0, 0.6f, -4.3f, 2.2f, 1.2f, 0.4f, 0x3A2415, 11, 0.5f);
                S(0, 2.2f, -2.6f, 0.28f, 0.28f, 0.28f, 0xFFE0A0, 1f);
                break;
            }
            case 9: {
                room(4.5f, 3f, 11, 0.5f, 0x4A3A28, 1, 0.3f, 0x7A6E5A);
                lampX = 0.5f; lampY = 1.4f; lampZ = -3f;
                B(-1.95f, 1.2f, -2.2f, 0.5f, 2.4f, 4.4f, 0x3A2A1A, 11, 0.5f);
                B(1.95f, 1.2f, -2.2f, 0.5f, 2.4f, 4.4f, 0x3A2A1A, 11, 0.5f);
                int[] bc = {0x6A2A22, 0x2A4A6A, 0x4A5A2A, 0x6A5A2A, 0x3A2A4A, 0x5A3A2A};
                for (int r = 0; r < 5; r++) {
                    for (int i = 0; i < 12; i++) {
                        B(-1.68f, 0.35f + r * 0.45f, -4.2f + i * 0.34f, 0.08f, 0.32f, 0.14f, bc[(i + r) % 6], 0, 0f);
                        B(1.68f, 0.35f + r * 0.45f, -4.2f + i * 0.34f, 0.08f, 0.32f, 0.14f, bc[(i * 2 + r) % 6], 0, 0f);
                    }
                }
                B(0, 0.75f, -3.6f, 1.4f, 0.08f, 0.7f, 0x3A2A1A, 11, 0.5f);
                for (int i = 0; i < 4; i++) B(i % 2 == 0 ? -0.6f : 0.6f, 0.37f, i < 2 ? -3.85f : -3.35f, 0.07f, 0.74f, 0.07f, 0x2A1E12, 11, 0.5f);
                add(CU, 0, 0.85f, -3.6f, 0.55f, 0.12f, 0.4f, 8, 0, 0x4A2A18, 0, 0f, 0.12f);
                E(0, 0.92f, -3.6f, 0.12f, 0.01f, 0.12f, 0xB02820);
                S(0.5f, 1.0f, -3.4f, 0.18f, 0.24f, 0.18f, 0xFFB850, 1f);
                break;
            }
            case 10: {
                setCam(0, 1.5f, 3.0f, 0, 1.0f, -3f);
                lampX = 0; lampY = 2.0f; lampZ = -1.8f;
                C(0, -0.1f, -0.5f, 9f, 0.2f, 9f, 0x4A4A44);
                add(CY, 0, -0.09f, -0.5f, 9f, 0.2f, 9f, 0, 0, 0x4A4A44, 12, 0.4f, 0f);
                for (int i = 0; i < 12; i++) {
                    double a = Math.toRadians(i * 30);
                    float wx = (float) Math.sin(a) * 4.3f, wz = -0.5f + (float) Math.cos(a) * 4.3f;
                    add(CU, wx, 1.6f, wz, 3.4f, 3.2f, 0.3f, i * 30, 0, 0x4F4A44, 12, 0.4f, 0f);
                    for (int k = 0; k < 4; k++) {
                        float rr = 4.12f;
                        float ox = (float) Math.sin(a) * rr + (float) Math.cos(a) * (k - 1.5f) * 0.55f;
                        float oz = -0.5f + (float) Math.cos(a) * rr - (float) Math.sin(a) * (k - 1.5f) * 0.55f;
                        add(CU, ox, 0.9f + (k % 2) * 0.7f + (i % 3) * 0.25f, oz, 0.45f, 0.05f, 0.02f, i * 30, 0, 0xB03028, 0, 0f, 0.6f);
                    }
                }
                B(0, 0.55f, -3.0f, 1.4f, 1.1f, 0.8f, 0x4A2E1A, 11, 0.5f);
                add(CO, 0, 1.4f, -3.0f, 0.4f, 0.5f, 0.4f, 0, 0, 0xB8962A, 0, 0f, 0.35f);
                C(0, 1.6f, -3.0f, 0.12f, 0.15f, 0.12f, 0xA01818);
                B(0, 0.28f, -1.2f, 0.42f, 0.05f, 0.42f, 0x8A6A44, 11, 0.5f);
                B(0, 0.52f, -1.0f, 0.42f, 0.45f, 0.05f, 0x8A6A44, 11, 0.5f);
                for (int i = 0; i < 4; i++) B(i % 2 == 0 ? -0.17f : 0.17f, 0.13f, i < 2 ? -1.38f : -1.02f, 0.05f, 0.26f, 0.05f, 0x6A4A2E, 11, 0.5f);
                C(-1.9f, 0.45f, -2.2f, 0.12f, 0.9f, 0.12f, 0x2A2A2E);
                C(1.9f, 0.45f, -2.2f, 0.12f, 0.9f, 0.12f, 0x2A2A2E);
                S(-1.9f, 1.0f, -2.2f, 0.22f, 0.3f, 0.22f, 0xFF8A30, 1f);
                S(1.9f, 1.0f, -2.2f, 0.22f, 0.3f, 0.22f, 0xFF8A30, 1f);
                break;
            }
            default: {
                setCam(0, 1.5f, 3.2f, 0, 1.3f, -6f);
                lampX = 0; lampY = 3f; lampZ = 0;
                lampR = 0.45f; lampG = 0.5f; lampB = 0.8f;
                B(0, -0.1f, -8f, 40, 0.2f, 44f, 0x1E2A1C, 6, 0.25f);
                B(0, -0.05f, -8f, 4.5f, 0.1f, 44f, 0x2E2E32, 4, 0.5f);
                for (int i = 0; i < 8; i++) {
                    tree(-3.4f - (i % 2) * 1.2f, 1.5f - i * 2.6f, 1.0f + (i % 3) * 0.15f);
                    tree(3.4f + (i % 2) * 1.1f, 0.2f - i * 2.6f, 1.0f + ((i + 1) % 3) * 0.15f);
                }
                B(0, 2f, -20f, 7f, 4f, 2f, 0x403C38, 1, 0.3f);
                E(1.0f, 2.4f, -18.95f, 0.8f, 1.0f, 0.05f, 0xC89040);
                break;
            }
        }
        details(l, md);
        float amul = 1f;
        if (md == 2) amul = 1f;
        amb[0] *= amul;
    }

    /** Detail tambahan di semua adegan: sarang laba-laba, retakan, noda, lilin, bingkai. */
    private void details(int l, int md) {
        boolean indoor = l != 0 && l != 4 && l != 11;
        Random r = new Random(100 + l * 7 + md);
        if (indoor) {
            float w = l == 7 ? 4f : 5f;
            // sarang laba-laba di sudut
            for (int i = 0; i < 4; i++) {
                float sx = (i % 2 == 0 ? -1 : 1) * (w / 2 - 0.1f);
                add(CU, sx, 2.9f, -4.4f, 0.55f, 0.02f, 0.5f, 0, 0, 0xB8B4AC, 0, 0f, 0.5f);
                add(CU, sx, 2.75f, -4.4f, 0.25f, 0.3f, 0.02f, 0, 0, 0x908C84, 0, 0f, 0.4f);
            }
            // retakan dan noda di dinding belakang
            for (int i = 0; i < 5; i++) {
                float x = -2f + r.nextFloat() * 4f, y = 0.6f + r.nextFloat() * 1.8f;
                add(CU, x, y, -4.48f, 0.04f, 0.5f + r.nextFloat() * 0.6f, 0.02f, 0, 0, 0x0C0806, 0, 0f, 0f);
                add(CU, x + 0.08f, y - 0.2f, -4.48f, 0.3f, 0.03f, 0.02f, 20, 0, 0x0C0806, 0, 0f, 0f);
            }
            // papan lantai dan debu di lantai
            for (int i = 0; i < 6; i++) {
                add(CU, -1.5f + r.nextFloat() * 3f, 0.005f, -3f + r.nextFloat() * 5f, 0.5f + r.nextFloat() * 0.6f, 0.01f, 0.35f, r.nextFloat() * 90, 0, 0x120E0C, 0, 0f, 0f);
            }
            // bingkai foto miring dan lampu
            if (l != 5 && l != 7 && l != 10) {
                add(CU, -1.9f, 1.9f, -4.47f, 0.5f, 0.65f, 0.04f, 0, 0, 0x2A1C12, 0, 0f, 0f);
                add(CU, -1.9f, 1.9f, -4.44f, 0.4f, 0.55f, 0.02f, 0, 0, 0x706858, 0, 0f, 0f);
                add(CU, 1.8f, 2.0f, -4.47f, 0.45f, 0.35f, 0.04f, 0, 6, 0x2A1C12, 0, 0f, 0f);
            }
            // lilin / lampu kecil
            if (l == 1 || l == 3 || l == 8 || l == 9) {
                C(1.9f, 0.08f, -3.5f, 0.1f, 0.16f, 0.1f, 0xCFC8B0);
                E(1.9f, 0.2f, -3.5f, 0.05f, 0.09f, 0.05f, 0xFFC060);
            }
        }
        if (md == 1 || md == 3) {
            // noda darah di lantai dan dinding
            for (int i = 0; i < 5; i++) {
                float x = -1.8f + r.nextFloat() * 3.6f, z = -3.5f + r.nextFloat() * 5f;
                add(CU, x, 0.012f, z, 0.3f + r.nextFloat() * 0.5f, 0.01f, 0.25f + r.nextFloat() * 0.4f, r.nextFloat() * 180, 0, 0x4A0806, 0, 0f, 0f);
            }
            if (indoor) {
                for (int i = 0; i < 3; i++) {
                    float x = -2f + r.nextFloat() * 4f;
                    add(CU, x, 1.4f, -4.47f, 0.07f, 0.9f + r.nextFloat() * 0.8f, 0.02f, 0, 0, 0x520A08, 0, 0f, 0f);
                }
            }
        }
        if (l == 0 || l == 11 || l == 4) {
            // semak, batu, dan batu nisan kecil
            for (int i = 0; i < 9; i++) {
                float x = -7f + r.nextFloat() * 14f, z = -2f - r.nextFloat() * 8f;
                if (Math.abs(x) < 1.2f) continue;
                if (i % 3 == 0) B(x, 0.15f, z, 0.5f, 0.3f, 0.4f, 0x4A4A46, 1, 0.3f);
                else add(SP, x, 0.2f, z, 0.6f, 0.4f, 0.6f, 0, 0, 0x1A2E1A, 0, 0f, 0f);
            }
        }
    }

    private void drawParticles() {
        boolean out = loc == 0 || loc == 4 || loc == 11;
        GLES20.glUniform1f(uMode, 0f);
        useTex(0, 0f);
        if (out && mood != 2 && Cfg.rain) {
            for (int i = 0; i < 46; i++) {
                float fx = fr(i * 3.1f), fz = fr(i * 7.7f + 1.3f);
                float y = 5f - ((time * (7.5f + (i % 5)) + fr(i * 1.9f) * 5f) % 5f);
                Matrix.setIdentityM(m, 0);
                Matrix.translateM(m, 0, -5f + fx * 10f, y, 2f - fz * 9f);
                Matrix.scaleM(m, 0, 0.012f, 0.32f, 0.012f);
                draw(cube, 36, m, 0.6f, 0.65f, 0.75f, 1f, 0.5f);
            }
        } else if (!out) {
            for (int i = 0; i < 22; i++) {
                float fx = fr(i * 2.3f), fy = fr(i * 5.9f + 0.4f), fz = fr(i * 9.1f + 2.2f);
                Matrix.setIdentityM(m, 0);
                Matrix.translateM(m, 0, -2f + fx * 4f + (float) Math.sin(time * 0.3f + i) * 0.15f,
                        0.2f + ((fy * 2.4f + time * 0.05f) % 2.4f), 2.5f - fz * 6f);
                Matrix.scaleM(m, 0, 0.018f, 0.018f, 0.018f);
                draw(cube, 36, m, 0.85f, 0.8f, 0.7f, 1f, 0.45f);
            }
        }
    }

    private static float fr(float x) {
        float v = (float) Math.sin(x * 12.9898f) * 43758.5453f;
        return v - (float) Math.floor(v);
    }

    // ===== tokoh =====
    private static final int[] SHIRT = {0x1E3E78, 0xD8D4CC, 0xA9BEDC, 0x6A2430, 0x7A6E48, 0x060608, 0x0A0A0E};
    private static final int[] PANTS = {0x15151A, 0xDCD2C8, 0xE2CDBB, 0xD0A383, 0x3A382E, 0x060608, 0x0A0A0E};
    private static final int[] SKIN = {0xB88060, 0xDCD2C8, 0xE2CDBB, 0xD0A383, 0xB98A66, 0x060608, 0xBDBDBD};
    private static final int[] HAIR = {0x141416, 0x0A0A0C, 0x0C0A0A, 0x2A2222, 0xBEBEBE, 0x060608, 0x050505};
    private static final int[] SHOE = {0xF2F2F2, 0x777770, 0xCCCCCC, 0x222222, 0x222222, 0x060608, 0x0A0A0E};
    private static final float[] KSC = {1f, 1f, 0.92f, 0.98f, 0.97f, 1.25f, 1f};

    private void partX(FloatBuffer mesh, int count, float ox, float oy, float oz, float swing, float cx, float cy, float cz,
                       float sx, float sy, float sz, int color, float emis) {
        System.arraycopy(root, 0, m, 0, 16);
        Matrix.translateM(m, 0, ox, oy, oz);
        Matrix.rotateM(m, 0, (float) Math.toDegrees(swing), 1, 0, 0);
        Matrix.translateM(m, 0, cx, cy, cz);
        Matrix.scaleM(m, 0, sx, sy, sz);
        draw(mesh, count, m, ((color >> 16) & 255) / 255f, ((color >> 8) & 255) / 255f, (color & 255) / 255f, emis, 1f);
    }

    private void pm(FloatBuffer mesh, int count, float ox, float oy, float oz, float cx, float cy, float cz,
                    float sx, float sy, float sz, int color) {
        partX(mesh, count, ox, oy, oz, 0f, cx, cy, cz, sx, sy, sz, color, 0f);
    }

    private void drawActor(Story.Actor a) {
        int k = a.kind;
        if (k < 1 || k > 6) k = 1;
        int shirt = SHIRT[k], pants = PANTS[k], skin = SKIN[k], hair = HAIR[k], shoes = SHOE[k];
        boolean dress = k == 1 || k == 2 || k == 3;
        boolean longHair = k == 1 || k == 2;
        int faceTex = k == 5 ? 13 : (k == 6 ? 14 : 10);
        int fore = (k == 4) ? shirt : (dress ? skin : shirt);
        float armK = k == 5 ? 1.35f : 1f;
        float sc = a.scale * KSC[k];
        Matrix.setIdentityM(root, 0);
        Matrix.translateM(root, 0, a.x, a.y, a.z);
        Matrix.rotateM(root, 0, a.deg + (float) Math.sin(time * 0.7f + a.x) * 2f, 0, 1, 0);
        Matrix.scaleM(root, 0, sc, sc, sc);
        GLES20.glUniform1f(uMode, 0f);
        useTex(0, 0f);
        float breathe = (float) Math.sin(time * 1.4f + a.z) * 0.01f;
        // kaki
        pm(cyl8, 96, -0.1f, 0.85f, 0, 0, -0.43f, 0, 0.17f, 0.86f, 0.18f, pants);
        pm(cyl8, 96, 0.1f, 0.85f, 0, 0, -0.43f, 0, 0.17f, 0.86f, 0.18f, pants);
        pm(sphL, 288, -0.1f, 0.85f, 0, 0, -0.8f, -0.05f, 0.19f, 0.2f, 0.36f, shoes);
        pm(sphL, 288, 0.1f, 0.85f, 0, 0, -0.8f, -0.05f, 0.19f, 0.2f, 0.36f, shoes);
        // badan
        pm(cylT, 96, 0, 0.85f, 0, 0, 0.31f + breathe, 0, 0.45f, 0.62f, 0.27f, shirt);
        if (dress) {
            float len = k == 3 ? 0.78f : 0.7f;
            pm(cylT, 96, 0, 0.85f, 0, 0, -len * 0.42f, 0, 0.66f, -len, 0.5f, k == 3 ? 0x2A1A1E : shirt);
        }
        pm(sphL, 288, -0.265f, 1.42f, 0, 0, 0, 0, 0.17f, 0.17f, 0.17f, shirt);
        pm(sphL, 288, 0.265f, 1.42f, 0, 0, 0, 0, 0.17f, 0.17f, 0.17f, shirt);
        pm(cylT, 96, -0.29f, 1.42f, 0, 0, -0.14f * armK, 0, 0.13f, 0.3f * armK, 0.14f, shirt);
        pm(cylT, 96, 0.29f, 1.42f, 0, 0, -0.14f * armK, 0, 0.13f, 0.3f * armK, 0.14f, shirt);
        pm(cyl8, 96, -0.29f, 1.42f, 0, 0, -0.4f * armK, 0, 0.105f, 0.28f * armK, 0.12f, fore);
        pm(cyl8, 96, 0.29f, 1.42f, 0, 0, -0.4f * armK, 0, 0.105f, 0.28f * armK, 0.12f, fore);
        pm(sphL, 288, -0.29f, 1.42f, 0, 0, -0.58f * armK, 0, 0.11f, 0.14f, 0.11f, skin);
        pm(sphL, 288, 0.29f, 1.42f, 0, 0, -0.58f * armK, 0, 0.11f, 0.14f, 0.11f, skin);
        pm(cyl8, 96, 0, 1.45f, 0, 0, 0.05f, 0, 0.1f, 0.12f, 0.1f, skin);
        // kepala
        GLES20.glUniform1f(uMode, 2f);
        useTex(faceTex, 1f);
        pm(sphere, 840, 0, 1.45f, 0, 0, 0.22f, 0, 0.25f, 0.31f, 0.27f, skin);
        GLES20.glUniform1f(uMode, 0f);
        useTex(0, 0f);
        if (k != 5) {
            pm(sphL, 288, -0.125f, 1.45f, 0, 0, 0.22f, 0, 0.04f, 0.07f, 0.05f, skin);
            pm(sphL, 288, 0.125f, 1.45f, 0, 0, 0.22f, 0, 0.04f, 0.07f, 0.05f, skin);
        }
        if (longHair) {
            pm(sphere, 840, 0, 1.45f, 0, 0, 0.2f, 0.07f, 0.3f, 0.42f, 0.3f, hair);
            pm(sphere, 840, 0, 1.45f, 0, 0, 0.08f, 0.11f, 0.28f, 0.7f, 0.2f, hair);
            if (k == 1) pm(sphL, 288, 0, 1.45f, 0, 0.05f, 0.2f, -0.125f, 0.2f, 0.36f, 0.05f, hair);
            else pm(sphL, 288, 0, 1.45f, 0, 0, 0.33f, -0.1f, 0.27f, 0.1f, 0.1f, hair);
        } else if (k == 3) {
            pm(sphere, 840, 0, 1.45f, 0, 0, 0.3f, 0.012f, 0.265f, 0.2f, 0.29f, hair);
            pm(sphL, 288, 0, 1.45f, 0, 0, 0.48f, 0.1f, 0.14f, 0.14f, 0.14f, hair);
        } else if (k != 5) {
            pm(sphere, 840, 0, 1.45f, 0, 0, 0.3f, 0.012f, 0.265f, 0.2f, 0.29f, hair);
            pm(sphere, 840, 0, 1.45f, 0, 0, 0.23f, 0.06f, 0.262f, 0.2f, 0.2f, hair);
        }
        if (k == 4) {
            pm(sphL, 288, -0.33f, 0.9f, 0, 0, 0, -0.1f, 0.1f, 0.12f, 0.1f, 0x3A2A1A);
            partX(cube, 36, -0.33f, 0.78f, 0f, 0f, 0, 0, -0.1f, 0.13f, 0.18f, 0.13f, 0xFFC060, 1f);
        }
        if (k == 2) {
            pm(sphere, 840, 0.1f, 1.0f, 0, 0, 0, -0.22f, 0.24f, 0.26f, 0.2f, 0xF2EEEA);
            pm(cyl8, 96, 0.1f, 1.0f, 0, -0.06f, 0.2f, -0.2f, 0.06f, 0.24f, 0.05f, 0xF2EEEA);
            pm(cyl8, 96, 0.1f, 1.0f, 0, 0.06f, 0.2f, -0.2f, 0.06f, 0.24f, 0.05f, 0xF2EEEA);
        }
    }

    // ===== jumpscare =====
    private void drawScare(float t) {
        float p = Math.min(1f, t / 0.11f);
        p = p * p * (3f - 2f * p);
        float d = 4.2f + (0.85f - 4.2f) * p;
        float ex = cam[0], ey = cam[1], ez = cam[2];
        float fx = cam[3] - ex, fy = cam[4] - ey, fz = cam[5] - ez;
        float fl = (float) Math.sqrt(fx * fx + fy * fy + fz * fz);
        fx /= fl; fy /= fl; fz /= fl;
        float jit = t < 1.0f ? 0.05f : 0.01f;
        float px = ex + fx * d + (rnd.nextFloat() - 0.5f) * jit;
        float py = ey + fy * d - 0.1f + (rnd.nextFloat() - 0.5f) * jit;
        float pz = ez + fz * d;
        float yaw = (float) Math.toDegrees(Math.atan2(fx, fz));
        GLES20.glClear(GLES20.GL_DEPTH_BUFFER_BIT);
        Matrix.setIdentityM(root, 0);
        Matrix.translateM(root, 0, px, py, pz);
        Matrix.rotateM(root, 0, yaw, 0, 1, 0);
        GLES20.glUniform1f(uMode, 0f);
        useTex(0, 0f);
        float grow = 1f + 0.15f * (float) Math.sin(t * 30f);
        if (scareKind == 0) {
            pm(sphere, 840, 0, 0, 0.12f, 0, 0.1f, 0.3f, 1.5f, 1.9f, 0.9f, 0x050304);
            pm(cylT, 96, 0, -0.1f, 0.05f, 0, -1.3f, 0, 1.3f, 1.4f, 0.5f, 0xD8D4CC);
            GLES20.glUniform1f(uMode, 2f);
            useTex(14, 1f);
            partX(sphere, 840, 0, 0, 0, 0, 0, 0.15f, 0, 0.85f * grow, 1.1f * grow, 0.8f, 0xE4E4E0, 0.55f);
            GLES20.glUniform1f(uMode, 0f);
            useTex(0, 0f);
            pm(cube, 36, 0, 0, 0, -0.5f, 0.1f, -0.2f, 0.12f, 1.4f, 0.1f, 0x050304);
            pm(cube, 36, 0, 0, 0, 0.5f, 0.1f, -0.2f, 0.12f, 1.4f, 0.1f, 0x050304);
        } else if (scareKind == 1) {
            pm(sphere, 840, 0, 0, 0, 0, 0.1f, 0, 1.5f * grow, 1.9f * grow, 1.1f, 0x020203);
            pm(cylT, 96, 0, -0.1f, 0, 0, -1.4f, 0, 2.6f, 1.6f, 0.9f, 0x020203);
            if (t > 0.14f) partX(sphL, 288, 0, 0, 0, 0, 0, -0.35f, -0.52f, 0.7f, 0.1f + 0.35f * Math.min(1f, (t - 0.14f) * 3f), 0.1f, 0xE8E8E0, 1f);
        } else {
            // tangan pucat menjulur ke kamera
            pm(cyl8, 96, 0, 0, 0, 0, -1.1f, 0.2f, 0.38f, 2.4f, 0.38f, 0xCFC8C0);
            pm(sphere, 840, 0, 0, 0, 0, 0.3f, 0, 0.75f * grow, 0.8f, 0.3f, 0xD8D2CA);
            for (int i = 0; i < 5; i++) {
                float ang = -40f + i * 20f;
                float fxo = (float) Math.sin(Math.toRadians(ang)) * 0.45f;
                float fyo = 0.72f + (float) Math.cos(Math.toRadians(ang)) * 0.15f + (i == 0 || i == 4 ? -0.2f : 0f);
                System.arraycopy(root, 0, m, 0, 16);
                Matrix.translateM(m, 0, fxo, fyo, 0f);
                Matrix.rotateM(m, 0, -ang * 0.8f, 0, 0, 1);
                Matrix.scaleM(m, 0, 0.13f, 0.62f, 0.13f);
                draw(cube, 36, m, 0.84f, 0.8f, 0.76f, 0f, 1f);
            }
        }
    }

    // ===== siklus GL =====
    @Override
    public void onSurfaceCreated(GL10 gl, EGLConfig config) {
        prog = GLES20.glCreateProgram();
        GLES20.glAttachShader(prog, shader(GLES20.GL_VERTEX_SHADER, VS));
        GLES20.glAttachShader(prog, shader(GLES20.GL_FRAGMENT_SHADER, FS));
        GLES20.glLinkProgram(prog);
        aPos = GLES20.glGetAttribLocation(prog, "aPos");
        aNrm = GLES20.glGetAttribLocation(prog, "aNrm");
        uVP = GLES20.glGetUniformLocation(prog, "uVP");
        uModel = GLES20.glGetUniformLocation(prog, "uModel");
        uColor = GLES20.glGetUniformLocation(prog, "uColor");
        uEmis = GLES20.glGetUniformLocation(prog, "uEmis");
        uAlpha = GLES20.glGetUniformLocation(prog, "uAlpha");
        uAmb = GLES20.glGetUniformLocation(prog, "uAmb");
        uLampPos = GLES20.glGetUniformLocation(prog, "uLampPos");
        uLampCol = GLES20.glGetUniformLocation(prog, "uLampCol");
        uCam = GLES20.glGetUniformLocation(prog, "uCam");
        uFog = GLES20.glGetUniformLocation(prog, "uFog");
        uFogD = GLES20.glGetUniformLocation(prog, "uFogD");
        uFlash = GLES20.glGetUniformLocation(prog, "uFlash");
        uTex = GLES20.glGetUniformLocation(prog, "uTex");
        uTs = GLES20.glGetUniformLocation(prog, "uTs");
        uMode = GLES20.glGetUniformLocation(prog, "uMode");
        uSnap = GLES20.glGetUniformLocation(prog, "uSnap");
        uRes = GLES20.glGetUniformLocation(prog, "uRes");
        uTime = GLES20.glGetUniformLocation(prog, "uTime");
        uFx = GLES20.glGetUniformLocation(prog, "uFx");
        uBright = GLES20.glGetUniformLocation(prog, "uBright");
        for (int i = 0; i < texIds.length; i++) texIds[i] = makeTex(i);
        cube = buf(makeCube());
        cyl8 = buf(makeCyl(8, 1f, 1f));
        cylT = buf(makeCyl(8, 0.8f, 1f));
        sphere = buf(makeSphere(10, 14));
        sphL = buf(makeSphere(6, 8));
        cone = buf(makeCone());
        GLES20.glEnable(GLES20.GL_DEPTH_TEST);
        GLES20.glEnable(GLES20.GL_BLEND);
        GLES20.glBlendFunc(GLES20.GL_SRC_ALPHA, GLES20.GL_ONE_MINUS_SRC_ALPHA);
        last = 0;
        synchronized (lock) {
            pDirty = true;
        }
    }

    @Override
    public void onSurfaceChanged(GL10 gl, int width, int height) {
        GLES20.glViewport(0, 0, width, height);
        aspect = width / (float) Math.max(1, height);
        surfW = width;
        surfH = height;
    }

    private void draw(FloatBuffer mesh, int count, float[] model, float r, float g, float b, float emis, float alpha) {
        GLES20.glUniformMatrix4fv(uModel, 1, false, model, 0);
        GLES20.glUniform3f(uColor, r, g, b);
        GLES20.glUniform1f(uEmis, emis);
        GLES20.glUniform1f(uAlpha, alpha);
        mesh.position(0);
        GLES20.glVertexAttribPointer(aPos, 3, GLES20.GL_FLOAT, false, 24, mesh);
        GLES20.glEnableVertexAttribArray(aPos);
        mesh.position(3);
        GLES20.glVertexAttribPointer(aNrm, 3, GLES20.GL_FLOAT, false, 24, mesh);
        GLES20.glEnableVertexAttribArray(aNrm);
        GLES20.glDrawArrays(GLES20.GL_TRIANGLES, 0, count);
    }

    private void useTex(int t, float ts) {
        if (t != curTex) {
            GLES20.glActiveTexture(GLES20.GL_TEXTURE0);
            GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, texIds[t]);
            curTex = t;
        }
        GLES20.glUniform1f(uTs, t == 0 ? 0f : ts);
    }

    private FloatBuffer meshOf(int id) {
        switch (id) {
            case CY: return cyl8;
            case SP: return sphere;
            case CO: return cone;
            case CT: return cylT;
            case SL: return sphL;
            default: return cube;
        }
    }

    private int countOf(int id) {
        switch (id) {
            case CY: case CT: return 96;
            case SP: return 840;
            case SL: return 288;
            case CO: return 36;
            default: return 36;
        }
    }

    @Override
    public void onDrawFrame(GL10 gl) {
        long now = System.nanoTime();
        float dt = last == 0 ? 0.016f : Math.min(0.1f, (now - last) / 1e9f);
        last = now;
        time += dt;
        sceneT += dt;
        synchronized (lock) {
            if (pDirty) {
                loc = pLoc;
                mood = pMood;
                actors = pActors;
                pDirty = false;
                build(loc, mood);
                sceneT = 0f;
            }
            if (pScare >= 0) {
                scareKind = pScare;
                scareT = 0f;
                pScare = -1;
            }
            if (pBlack > 0f) {
                blackT = pBlack;
                pBlack = 0f;
            }
        }
        if (scareT >= 0f) {
            scareT += dt;
            if (scareT > 1.3f) scareT = -1f;
        }
        float lightMul = 1f;
        if (blackT > 0f) {
            blackT -= dt;
            lightMul = blackT > 0.5f ? 0.03f : 0.03f + (0.5f - blackT) * 1.9f;
            if (blackT <= 0f) lightMul = 1f;
        }

        GLES20.glClearColor(fog[0], fog[1], fog[2], 1f);
        GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT | GLES20.GL_DEPTH_BUFFER_BIT);
        GLES20.glUseProgram(prog);
        curTex = -1;

        float ease = Math.max(0f, 1f - sceneT / 1.6f);
        float swayK = Cfg.sway ? 1f : 0f;
        float sx = (float) Math.sin(sceneT * 0.35f) * 0.1f * swayK;
        float sy = (float) Math.sin(sceneT * 0.5f) * 0.03f * swayK;
        float push = Math.min(sceneT * 0.025f, 0.3f);
        float sh = scareT >= 0f ? (Cfg.scare == 1 ? 0.05f : 0.12f) * (1f - Math.min(1f, scareT / 1.3f)) : 0f;
        float shx = (rnd.nextFloat() - 0.5f) * sh, shy = (rnd.nextFloat() - 0.5f) * sh;
        float ex = cam[0] + sx + shx, ey = cam[1] + sy + shy, ez = cam[2] + ease * ease * 0.9f - push;
        Matrix.setLookAtM(view, 0, ex, ey, ez, cam[3], cam[4], cam[5], 0, 1, 0);
        Matrix.perspectiveM(proj, 0, 62f, aspect, 0.05f, 80f);
        Matrix.multiplyMM(vp, 0, proj, 0, view, 0);
        GLES20.glUniformMatrix4fv(uVP, 1, false, vp, 0);
        GLES20.glUniform3f(uCam, ex, ey, ez);
        GLES20.glUniform3f(uFog, fog[0], fog[1], fog[2]);
        GLES20.glUniform1f(uFogD, 1f / fogRange);
        GLES20.glUniform3f(uAmb, amb[0] * lightMul, amb[1] * lightMul, amb[2] * lightMul);
        float flick = 0.88f + 0.12f * (float) Math.sin(time * 19f) * (float) Math.sin(time * 7.3f);
        if (mood == 1) flick *= 0.85f + 0.15f * (float) Math.sin(time * 41f);
        flick *= lightMul;
        GLES20.glUniform3f(uLampPos, lampX, lampY, lampZ);
        GLES20.glUniform3f(uLampCol, lampR * flick, lampG * flick, lampB * flick);
        float flash = 0f;
        if (scareT >= 0f && scareT < 0.14f) flash = 0.55f * (1f - scareT / 0.14f);
        GLES20.glUniform1f(uFlash, flash);
        GLES20.glUniform1i(uTex, 0);
        GLES20.glUniform1f(uMode, 0f);
        GLES20.glUniform1f(uSnap, Cfg.wobble ? 120f : 0f);
        GLES20.glUniform2f(uRes, surfW, surfH);
        GLES20.glUniform1f(uTime, time);
        GLES20.glUniform4f(uFx, Cfg.dither ? 1f : 0f, Cfg.scan ? 1f : 0f, Cfg.grain ? 1f : 0f, Cfg.vignette ? 1f : 0f);
        GLES20.glUniform1f(uBright, Cfg.bright);

        for (int i = 0; i < props.size(); i++) {
            Prop p = props.get(i);
            Matrix.setIdentityM(m, 0);
            Matrix.translateM(m, 0, p.x, p.y, p.z);
            if (p.ry != 0f) Matrix.rotateM(m, 0, p.ry, 0, 1, 0);
            if (p.rx != 0f) Matrix.rotateM(m, 0, p.rx, 1, 0, 0);
            Matrix.scaleM(m, 0, p.sx, p.sy, p.sz);
            useTex(p.tex, p.ts);
            draw(meshOf(p.mesh), countOf(p.mesh), m, ((p.col >> 16) & 255) / 255f, ((p.col >> 8) & 255) / 255f, (p.col & 255) / 255f, p.emis, 1f);
        }
        for (Story.Actor a : actors) drawActor(a);
        drawParticles();
        if (scareT >= 0f) drawScare(scareT);
    }
}
