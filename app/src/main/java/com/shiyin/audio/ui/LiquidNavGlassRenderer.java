package com.shiyin.audio.ui;

import android.graphics.Bitmap;
import android.graphics.SurfaceTexture;
import android.opengl.EGL14;
import android.opengl.EGLConfig;
import android.opengl.EGLContext;
import android.opengl.EGLDisplay;
import android.opengl.EGLSurface;
import android.opengl.GLES20;
import android.opengl.GLUtils;
import android.os.Handler;
import android.os.HandlerThread;
import android.util.Log;
import android.view.Choreographer;
import android.view.TextureView;

import java.util.concurrent.atomic.AtomicReference;

/**
 * 1.0.5 real-time shader renderer for the Liquid Glass bottom navigation.
 *
 * <p>A transparent {@link TextureView} hosts an OpenGL ES 2.0 context. Every frame the fragment
 * shader rebuilds the whole glass from signed distance fields: the pill body and the slider are
 * blended with a smooth union (liquid adhesion), normals come from finite differences of that
 * field, specular highlights are lit from a virtual light that follows the device attitude, the
 * captured page behind the nav is sampled with a normal-driven refraction offset, and R/B are
 * sampled at slightly different offsets for a faint spectral fringe. Nothing is a static bitmap
 * or a plain blur; every deformation is computed per frame from the live animation state.</p>
 */
final class LiquidNavGlassRenderer implements TextureView.SurfaceTextureListener {
    private static final String TAG = "LiquidNavGL";

    interface Callback {
        void onGlActiveChanged(boolean active);
    }

    /** Live animation snapshot written by LiquidNavView on the UI thread. All values are pixels. */
    static final class State {
        volatile int width;
        volatile int height;
        volatile float bodyCx;
        volatile float bodyCy;
        volatile float bodyHalfW;
        volatile float bodyHalfH;
        volatile float bodyR;
        volatile float sliderCx;
        volatile float sliderCy;
        volatile float sliderHalfW;
        volatile float sliderHalfH;
        volatile float sliderR;
        volatile float press;
        volatile float scale;
        volatile float fuseK;
        volatile float touchX;
        volatile float touchY;
        volatile float lightX;
        volatile float lightY;
        volatile float night;
        volatile float density;
        volatile boolean continuous;
    }

    static final class Backdrop {
        final Bitmap bitmap;
        final float padPx;

        Backdrop(Bitmap bitmap, float padPx) {
            this.bitmap = bitmap;
            this.padPx = padPx;
        }
    }

    private static final String VERTEX_SHADER =
            "attribute vec2 aPos;\n" +
            "uniform vec2 uRes;\n" +
            "varying vec2 vPix;\n" +
            "void main() {\n" +
            "    gl_Position = vec4(aPos, 0.0, 1.0);\n" +
            "    vPix = vec2((aPos.x * 0.5 + 0.5) * uRes.x, (0.5 - aPos.y * 0.5) * uRes.y);\n" +
            "}\n";

    private static final String FRAGMENT_SHADER =
            "precision highp float;\n" +
            "varying vec2 vPix;\n" +
            "uniform vec2 uRes;\n" +
            "uniform vec2 uBodyC;\n" +
            "uniform vec2 uBodyHalf;\n" +
            "uniform float uBodyR;\n" +
            "uniform vec2 uSliderC;\n" +
            "uniform vec2 uSliderHalf;\n" +
            "uniform float uSliderR;\n" +
            "uniform float uPress;\n" +
            "uniform float uScale;\n" +
            "uniform float uFuseK;\n" +
            "uniform vec2 uTouch;\n" +
            "uniform vec2 uLight;\n" +
            "uniform float uNight;\n" +
            "uniform float uTime;\n" +
            "uniform float uDensity;\n" +
            "uniform float uHasBg;\n" +
            "uniform vec2 uBgRes;\n" +
            "uniform float uBgPad;\n" +
            "uniform sampler2D uBg;\n" +
            "\n" +
            "float sdRoundBox(vec2 p, vec2 b, float r) {\n" +
            "    vec2 q = abs(p) - b + r;\n" +
            "    return length(max(q, 0.0)) + min(max(q.x, q.y), 0.0) - r;\n" +
            "}\n" +
            "float smin(float a, float b, float k) {\n" +
            "    float kk = max(k, 0.0001);\n" +
            "    float h = clamp(0.5 + 0.5 * (b - a) / kk, 0.0, 1.0);\n" +
            "    return mix(b, a, h) - kk * h * (1.0 - h);\n" +
            "}\n" +
            "float dBody(vec2 p) { return sdRoundBox(p - uBodyC, uBodyHalf, uBodyR); }\n" +
            "float dSlider(vec2 p) { return sdRoundBox(p - uSliderC, uSliderHalf, uSliderR); }\n" +
            "float dGlass(vec2 p) { return smin(dBody(p), dSlider(p), uFuseK); }\n" +
            "vec2 gGlass(vec2 p) {\n" +
            "    float e = 1.0;\n" +
            "    return vec2(dGlass(p + vec2(e, 0.0)) - dGlass(p - vec2(e, 0.0)),\n" +
            "                dGlass(p + vec2(0.0, e)) - dGlass(p - vec2(0.0, e))) * 0.5;\n" +
            "}\n" +
            "vec2 gSlider(vec2 p) {\n" +
            "    float e = 1.0;\n" +
            "    return vec2(dSlider(p + vec2(e, 0.0)) - dSlider(p - vec2(e, 0.0)),\n" +
            "                dSlider(p + vec2(0.0, e)) - dSlider(p - vec2(0.0, e))) * 0.5;\n" +
            "}\n" +
            "vec3 fallbackBg(vec2 p) {\n" +
            "    float t = clamp(p.y / max(uRes.y, 1.0), 0.0, 1.0);\n" +
            "    vec3 top = mix(vec3(0.955, 0.965, 0.99), vec3(0.055, 0.07, 0.12), uNight);\n" +
            "    vec3 bot = mix(vec3(0.90, 0.925, 0.98), vec3(0.03, 0.04, 0.075), uNight);\n" +
            "    vec3 c = mix(top, bot, t);\n" +
            "    vec2 oc = p - vec2(uRes.x * 0.22, uRes.y * 0.35);\n" +
            "    float orb = exp(-dot(oc, oc) / (2.0 * pow(uRes.x * 0.30, 2.0)));\n" +
            "    vec3 ac = mix(vec3(1.0, 0.45, 0.62), vec3(0.55, 0.36, 1.0), smoothstep(0.0, 1.0, p.x / max(uRes.x, 1.0)));\n" +
            "    c += ac * orb * mix(0.16, 0.20, uNight);\n" +
            "    return c;\n" +
            "}\n" +
            "vec3 sampleBg(vec2 uvPx) {\n" +
            "    if (uHasBg > 0.5) {\n" +
            "        vec2 uv = clamp(uvPx / uBgRes, vec2(0.001), vec2(0.999));\n" +
            "        return texture2D(uBg, uv).rgb;\n" +
            "    }\n" +
            "    return fallbackBg(uvPx - vec2(uBgPad));\n" +
            "}\n" +
            "// Small soft-kernel around the refracted sample: keeps busy pages readable behind the\n" +
            "// glass while the SDF-based refraction, dispersion and lighting still do the real work.\n" +
            "vec3 sampleBgSoft(vec2 uvPx, float r) {\n" +
            "    vec2 d1 = vec2(r, r) * 0.55;\n" +
            "    vec3 c = sampleBg(uvPx) * 0.40;\n" +
            "    c += sampleBg(uvPx + vec2(d1.x, d1.y)) * 0.15;\n" +
            "    c += sampleBg(uvPx + vec2(-d1.x, d1.y)) * 0.15;\n" +
            "    c += sampleBg(uvPx + vec2(d1.x, -d1.y)) * 0.15;\n" +
            "    c += sampleBg(uvPx + vec2(-d1.x, -d1.y)) * 0.15;\n" +
            "    return c;\n" +
            "}\n" +
            "\n" +
            "void main() {\n" +
            "    vec2 p = vPix;\n" +
            "    float dp = uDensity;\n" +
            "    float dB = dBody(p);\n" +
            "    float dS = dSlider(p);\n" +
            "    float dG = smin(dB, dS, uFuseK);\n" +
            "    float aa = 1.0;\n" +
            "    float cov = 1.0 - smoothstep(-aa, aa, dG);\n" +
            "\n" +
            "    // ---- SDF gradient normals (finite differences, updated every frame) ----\n" +
            "    vec2 gg = gGlass(p);\n" +
            "    float gLen = length(gg);\n" +
            "    vec2 gDir = gLen > 1e-4 ? gg / gLen : vec2(0.0);\n" +
            "    float bevel = 11.0 * dp;\n" +
            "    float edgeT = clamp((dG + bevel) / bevel, 0.0, 1.0);\n" +
            "    float edgeSlope = edgeT * edgeT;\n" +
            "\n" +
            "    float lens = clamp(uPress * 0.85 + uScale, 0.0, 1.35);\n" +
            "    float sliderBevel = (11.0 + 7.0 * uScale) * dp;\n" +
            "    float sIn = clamp(-dS / sliderBevel, 0.0, 1.0);\n" +
            "    float sSlope = 1.0 - sIn;\n" +
            "    sSlope = sSlope * sSlope * lens;\n" +
            "    vec2 gs = gSlider(p);\n" +
            "    float sLen = length(gs);\n" +
            "    vec2 gsDir = sLen > 1e-4 ? gs / sLen : vec2(0.0);\n" +
            "\n" +
            "    vec3 N = normalize(vec3(gDir * edgeSlope * 1.25 + gsDir * sSlope * 1.05, 1.0));\n" +
            "\n" +
            "    // ---- virtual light above the screen, tilting with device attitude ----\n" +
            "    vec3 L = normalize(vec3(-0.42 + uLight.x * 0.55, -0.62 + uLight.y * 0.42, 0.78));\n" +
            "    vec3 V = vec3(0.0, 0.0, 1.0);\n" +
            "    vec3 Hv = normalize(L + V);\n" +
            "    float ndh = max(dot(N, Hv), 0.0);\n" +
            "    float formed = clamp(uPress * 0.9 + uScale * 0.9, 0.0, 1.3);\n" +
            "    float specSharp = pow(ndh, mix(42.0, 16.0, clamp(uScale, 0.0, 1.0)));\n" +
            "    float specSoft = pow(ndh, 5.0);\n" +
            "    float spec = specSharp * 1.05 * (0.25 + 0.75 * edgeT) * formed;\n" +
            "    spec += specSoft * 0.32 * (0.35 + 0.65 * edgeT) * formed;\n" +
            "\n" +
            "    // ---- refraction: sample the page behind the glass with a normal driven offset ----\n" +
            "    float thickness = (9.0 + 8.0 * uScale) * dp;\n" +
            "    float refrGain = thickness * (0.62 + 0.35 * uPress + 0.50 * uScale);\n" +
            "    vec2 refr = -N.xy * refrGain;\n" +
            "    float edgeDisp = clamp(edgeSlope * 0.75 + sSlope * 0.85, 0.0, 1.0);\n" +
            "    float disp = (0.025 + 0.11 * clamp(uPress * 0.6 + uScale, 0.0, 1.2)) * edgeDisp;\n" +
            "\n" +
            "    vec2 base = p + vec2(uBgPad);\n" +
            "    float softR = (5.5 + 2.5 * uPress + 4.5 * uScale) * dp;\n" +
            "    vec3 bgc;\n" +
            "    bgc.r = sampleBgSoft(base + refr * (1.0 + disp), softR).r;\n" +
            "    bgc.g = sampleBgSoft(base + refr, softR).g;\n" +
            "    bgc.b = sampleBgSoft(base + refr * (1.0 - disp), softR).b;\n" +
            "\n" +
            "    // ---- very light tint, clearer in the middle, slightly thicker at the rim ----\n" +
            "    vec3 tintCol = mix(vec3(1.0), vec3(0.075, 0.095, 0.16), uNight);\n" +
            "    float tintA = mix(0.18, 0.34, uNight) + edgeSlope * mix(0.045, 0.05, uNight);\n" +
            "    tintA *= mix(1.0, 0.70, clamp(formed, 0.0, 1.0));\n" +
            "    vec3 col = mix(bgc, tintCol, clamp(tintA, 0.0, 1.0));\n" +
            "\n" +
            "    float bodyTop = uBodyC.y - uBodyHalf.y;\n" +
            "    float bodyHh = max(uBodyHalf.y * 2.0, 1.0);\n" +
            "    float vy = clamp((p.y - bodyTop) / bodyHh, 0.0, 1.0);\n" +
            "    col += vec3(1.0) * (1.0 - smoothstep(0.0, 0.55, vy)) * mix(0.04, 0.028, uNight);\n" +
            "\n" +
            "    // ---- touch light field (restrained, pooled under the finger) ----\n" +
            "    vec3 accent = vec3(1.0, 0.369, 0.541);\n" +
            "    vec3 violet = vec3(0.545, 0.361, 1.0);\n" +
            "    vec2 tp = p - uTouch;\n" +
            "    float poolR = (46.0 + 14.0 * uScale) * dp;\n" +
            "    float pool = exp(-dot(tp, tp) / (2.0 * poolR * poolR)) * clamp(uPress * 0.9 + uScale * 0.6, 0.0, 1.2);\n" +
            "    vec3 poolCol = mix(accent, violet, clamp(0.45 + 0.25 * (p.x - uSliderC.x) / max(uSliderHalf.x, 1.0), 0.0, 1.0));\n" +
            "    float insideSlider = 1.0 - smoothstep(-aa, aa, dS);\n" +
            "    // Blend toward the accent instead of adding light: stays visible even on a white page.\n" +
            "    col = mix(col, poolCol, clamp(pool * 0.20, 0.0, 0.30));\n" +
            "    col = mix(col, mix(poolCol, vec3(1.0), 0.22), clamp(insideSlider * formed * 0.10, 0.0, 0.20));\n" +
            "    col = mix(col, mix(accent, violet, 0.5 + 0.5 * sin((p.x + p.y) / max(dp * 90.0, 1.0))), clamp(sSlope * 0.15 * formed, 0.0, 0.26));\n" +
            "\n" +
            "    // ---- specular ----\n" +
            "    col += vec3(1.0) * spec;\n" +
            "\n" +
            "    // ---- rim / hairline ----\n" +
            "    float hairW = 1.15 * dp;\n" +
            "    vec2 l2 = normalize(vec2(-0.5 + uLight.x * 0.6, -0.8 + uLight.y * 0.45));\n" +
            "    float facing = clamp(dot(gDir, l2) * 0.5 + 0.5, 0.0, 1.0);\n" +
            "    float rimMask = 1.0 - smoothstep(0.0, hairW, abs(dG + hairW * 0.45));\n" +
            "    float idleRimA = mix(0.13, 0.13, uNight);\n" +
            "    vec3 idleRimCol = mix(vec3(0.04, 0.07, 0.13), vec3(1.0), uNight);\n" +
            "    vec3 rimCol = mix(idleRimCol, vec3(1.0), clamp(facing * formed * 0.85, 0.0, 1.0));\n" +
            "    float rimA = rimMask * (idleRimA + formed * (0.32 + 0.48 * facing));\n" +
            "    col = mix(col, rimCol, clamp(rimA, 0.0, 1.0));\n" +
            "\n" +
            "    float fres = pow(1.0 - clamp(N.z, 0.0, 1.0), 1.6);\n" +
            "    col += vec3(1.0) * fres * 0.34 * clamp(uPress + uScale, 0.0, 1.0);\n" +
            "    col += mix(accent, violet, smoothstep(0.2, 0.9, p.x / max(uRes.x, 1.0))) * fres * 0.14 * formed;\n" +
            "\n" +
            "    // ---- slider outline: idle hairline, formed bright edge ----\n" +
            "    float slLine = 1.0 - smoothstep(0.0, hairW, abs(dS + hairW * 0.45));\n" +
            "    float slIdleA = mix(0.34, 0.27, uNight) * (1.0 - 0.72 * clamp(uPress, 0.0, 1.0));\n" +
            "    vec3 slIdleCol = mix(accent, vec3(1.0), uNight * 0.9);\n" +
            "    col = mix(col, slIdleCol, clamp(slLine * slIdleA, 0.0, 1.0));\n" +
            "    float slFormRim = (1.0 - smoothstep(0.0, hairW * 1.5, abs(dS))) * clamp(formed, 0.0, 1.0);\n" +
            "    vec3 slRimCol = mix(mix(accent, vec3(1.0), 0.30 + 0.35 * facing), violet, 0.30 * (1.0 - facing));\n" +
            "    col = mix(col, slRimCol, clamp(slFormRim * (0.45 + 0.40 * facing), 0.0, 1.0));\n" +
            "\n" +
            "    // ---- compose: soft contact shadow, mostly under the bottom edge ----\n" +
            "    float glassA = cov * mix(0.82, 0.86, uNight);\n" +
            "    float shBlur = 12.0 * dp;\n" +
            "    vec2 shP = p - (uBodyC + vec2(0.0, 4.0 * dp));\n" +
            "    float dSh = sdRoundBox(shP, uBodyHalf - vec2(1.5 * dp, 1.0 * dp), uBodyR);\n" +
            "    float sh = 1.0 - smoothstep(-1.0, shBlur, dSh);\n" +
            "    float lower = smoothstep(uBodyC.y - uBodyHalf.y * 0.15, uBodyC.y + uBodyHalf.y + shBlur * 0.35, p.y);\n" +
            "    float shA = sh * (1.0 - cov) * (0.02 + 0.115 * lower) * mix(0.85, 1.30, uNight);\n" +
            "    vec3 outRgb = col * glassA;\n" +
            "    float outA = glassA + shA * (1.0 - glassA);\n" +
            "    gl_FragColor = vec4(outRgb, outA);\n" +
            "}\n";

    private final Callback callback;
    final State state = new State();
    private final AtomicReference<Backdrop> pendingBackdrop = new AtomicReference<>();

    private HandlerThread thread;
    private Handler handler;
    private Choreographer choreographer;
    private volatile boolean running;
    private boolean glReady;

    private EGLDisplay eglDisplay = EGL14.EGL_NO_DISPLAY;
    private EGLContext eglContext = EGL14.EGL_NO_CONTEXT;
    private EGLSurface eglSurface = EGL14.EGL_NO_SURFACE;
    private int program = 0;
    private int quadVbo = 0;
    private int bgTexture = 0;
    private int bgTexW = 0;
    private int bgTexH = 0;
    private boolean backdropDirty = false;
    private Backdrop activeBackdrop;
    private float bgPad = 0f;
    private boolean hasBackdrop = false;
    private long startNanos = 0L;

    // GL thread only
    private boolean framePending = false;
    private final Choreographer.FrameCallback frameCallback = new Choreographer.FrameCallback() {
        @Override
        public void doFrame(long frameTimeNanos) {
            framePending = false;
            if (!running || !glReady) return;
            drawFrame();
            if (state.continuous) scheduleFrame();
        }
    };

    // uniform locations
    private int uRes, uBodyC, uBodyHalf, uBodyR, uSliderC, uSliderHalf, uSliderR, uPress, uScale,
            uFuseK, uTouch, uLight, uNight, uTime, uDensity, uHasBg, uBgRes, uBgPad, uBg;

    LiquidNavGlassRenderer(Callback callback) {
        this.callback = callback;
    }

    void setBackdrop(Bitmap bitmap, float padPx) {
        pendingBackdrop.set(new Backdrop(bitmap, padPx));
        requestRender();
    }

    void requestRender() {
        Handler h = handler;
        if (h == null || !running) return;
        h.post(new Runnable() {
            @Override
            public void run() {
                scheduleFrame();
            }
        });
    }

    // ---------------------------------------------------------------------
    // TextureView.SurfaceTextureListener
    // ---------------------------------------------------------------------

    @Override
    public void onSurfaceTextureAvailable(SurfaceTexture surface, int width, int height) {
        Log.i(TAG, "surface available " + width + "x" + height);
        if (thread != null) return;
        thread = new HandlerThread("LiquidNavGL");
        thread.start();
        handler = new Handler(thread.getLooper());
        running = true;
        handler.post(new Runnable() {
            @Override
            public void run() {
                choreographer = Choreographer.getInstance();
                startNanos = System.nanoTime();
                if (initEgl(surface)) {
                    glReady = true;
                    callback.onGlActiveChanged(true);
                    scheduleFrame();
                } else {
                    Log.w(TAG, "EGL init failed, staying on Canvas fallback");
                    releaseEgl();
                    running = false;
                    thread.quitSafely();
                    thread = null;
                    handler = null;
                }
            }
        });
    }

    @Override
    public void onSurfaceTextureSizeChanged(SurfaceTexture surface, int width, int height) {
        requestRender();
    }

    @Override
    public boolean onSurfaceTextureDestroyed(SurfaceTexture surface) {
        shutdown();
        return true;
    }

    @Override
    public void onSurfaceTextureUpdated(SurfaceTexture surface) {
    }

    void shutdown() {
        running = false;
        Handler h = handler;
        HandlerThread t = thread;
        if (h != null) {
            h.post(new Runnable() {
                @Override
                public void run() {
                    glReady = false;
                    releaseEgl();
                }
            });
        }
        if (t != null) {
            t.quitSafely();
        }
        thread = null;
        handler = null;
        if (glReady) {
            glReady = false;
            callback.onGlActiveChanged(false);
        }
    }

    // ---------------------------------------------------------------------
    // EGL / GL setup
    // ---------------------------------------------------------------------

    private boolean initEgl(Object surfaceTexture) {
        try {
            eglDisplay = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY);
            int[] version = new int[2];
            if (!EGL14.eglInitialize(eglDisplay, version, 0, version, 1)) {
                Log.w(TAG, "eglInitialize failed");
                return false;
            }
            int[] configAttribs = {
                    EGL14.EGL_RED_SIZE, 8,
                    EGL14.EGL_GREEN_SIZE, 8,
                    EGL14.EGL_BLUE_SIZE, 8,
                    EGL14.EGL_ALPHA_SIZE, 8,
                    EGL14.EGL_RENDERABLE_TYPE, 0x0004 /* EGL_OPENGL_ES2_BIT */,
                    EGL14.EGL_SURFACE_TYPE, EGL14.EGL_WINDOW_BIT,
                    EGL14.EGL_NONE
            };
            EGLConfig[] configs = new EGLConfig[1];
            int[] numConfigs = new int[1];
            if (!EGL14.eglChooseConfig(eglDisplay, configAttribs, 0, configs, 0, 1, numConfigs, 0)
                    || numConfigs[0] <= 0) {
                Log.w(TAG, "eglChooseConfig failed");
                return false;
            }
            int[] ctxAttribs = {EGL14.EGL_CONTEXT_CLIENT_VERSION, 2, EGL14.EGL_NONE};
            eglContext = EGL14.eglCreateContext(eglDisplay, configs[0], EGL14.EGL_NO_CONTEXT,
                    ctxAttribs, 0);
            if (eglContext == EGL14.EGL_NO_CONTEXT) {
                Log.w(TAG, "eglCreateContext failed 0x" + Integer.toHexString(EGL14.eglGetError()));
                return false;
            }
            int[] surfAttribs = {EGL14.EGL_NONE};
            eglSurface = EGL14.eglCreateWindowSurface(eglDisplay, configs[0], surfaceTexture,
                    surfAttribs, 0);
            if (eglSurface == EGL14.EGL_NO_SURFACE) {
                Log.w(TAG, "eglCreateWindowSurface failed 0x" + Integer.toHexString(EGL14.eglGetError()));
                return false;
            }
            if (!EGL14.eglMakeCurrent(eglDisplay, eglSurface, eglSurface, eglContext)) {
                Log.w(TAG, "eglMakeCurrent failed");
                return false;
            }
            return initProgram();
        } catch (Throwable t) {
            Log.w(TAG, "initEgl exception", t);
            return false;
        }
    }

    private boolean initProgram() {
        int vs = compile(GLES20.GL_VERTEX_SHADER, VERTEX_SHADER);
        int fs = compile(GLES20.GL_FRAGMENT_SHADER, FRAGMENT_SHADER);
        if (vs == 0 || fs == 0) return false;
        program = GLES20.glCreateProgram();
        GLES20.glAttachShader(program, vs);
        GLES20.glAttachShader(program, fs);
        GLES20.glBindAttribLocation(program, 0, "aPos");
        GLES20.glLinkProgram(program);
        int[] linked = new int[1];
        GLES20.glGetProgramiv(program, GLES20.GL_LINK_STATUS, linked, 0);
        GLES20.glDeleteShader(vs);
        GLES20.glDeleteShader(fs);
        if (linked[0] == 0) {
            Log.w(TAG, "link failed: " + GLES20.glGetProgramInfoLog(program));
            return false;
        }
        uRes = GLES20.glGetUniformLocation(program, "uRes");
        uBodyC = GLES20.glGetUniformLocation(program, "uBodyC");
        uBodyHalf = GLES20.glGetUniformLocation(program, "uBodyHalf");
        uBodyR = GLES20.glGetUniformLocation(program, "uBodyR");
        uSliderC = GLES20.glGetUniformLocation(program, "uSliderC");
        uSliderHalf = GLES20.glGetUniformLocation(program, "uSliderHalf");
        uSliderR = GLES20.glGetUniformLocation(program, "uSliderR");
        uPress = GLES20.glGetUniformLocation(program, "uPress");
        uScale = GLES20.glGetUniformLocation(program, "uScale");
        uFuseK = GLES20.glGetUniformLocation(program, "uFuseK");
        uTouch = GLES20.glGetUniformLocation(program, "uTouch");
        uLight = GLES20.glGetUniformLocation(program, "uLight");
        uNight = GLES20.glGetUniformLocation(program, "uNight");
        uTime = GLES20.glGetUniformLocation(program, "uTime");
        uDensity = GLES20.glGetUniformLocation(program, "uDensity");
        uHasBg = GLES20.glGetUniformLocation(program, "uHasBg");
        uBgRes = GLES20.glGetUniformLocation(program, "uBgRes");
        uBgPad = GLES20.glGetUniformLocation(program, "uBgPad");
        uBg = GLES20.glGetUniformLocation(program, "uBg");

        float[] quad = {-1f, -1f, 1f, -1f, -1f, 1f, 1f, 1f};
        int[] buf = new int[1];
        GLES20.glGenBuffers(1, buf, 0);
        quadVbo = buf[0];
        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, quadVbo);
        java.nio.FloatBuffer fb = java.nio.ByteBuffer.allocateDirect(quad.length * 4)
                .order(java.nio.ByteOrder.nativeOrder()).asFloatBuffer();
        fb.put(quad).position(0);
        GLES20.glBufferData(GLES20.GL_ARRAY_BUFFER, quad.length * 4, fb, GLES20.GL_STATIC_DRAW);
        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, 0);

        int[] tex = new int[1];
        GLES20.glGenTextures(1, tex, 0);
        bgTexture = tex[0];
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, bgTexture);
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR);
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR);
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE);
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE);

        GLES20.glDisable(GLES20.GL_DEPTH_TEST);
        GLES20.glDisable(GLES20.GL_CULL_FACE);
        GLES20.glDisable(GLES20.GL_BLEND);
        Log.i(TAG, "GL program ready");
        return true;
    }

    private int compile(int type, String src) {
        int sh = GLES20.glCreateShader(type);
        GLES20.glShaderSource(sh, src);
        GLES20.glCompileShader(sh);
        int[] ok = new int[1];
        GLES20.glGetShaderiv(sh, GLES20.GL_COMPILE_STATUS, ok, 0);
        if (ok[0] == 0) {
            Log.w(TAG, "shader compile failed: " + GLES20.glGetShaderInfoLog(sh));
            GLES20.glDeleteShader(sh);
            return 0;
        }
        return sh;
    }

    private void releaseEgl() {
        if (eglDisplay != EGL14.EGL_NO_DISPLAY) {
            try {
                EGL14.eglMakeCurrent(eglDisplay, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE,
                        EGL14.EGL_NO_CONTEXT);
                if (eglSurface != EGL14.EGL_NO_SURFACE) EGL14.eglDestroySurface(eglDisplay, eglSurface);
                if (eglContext != EGL14.EGL_NO_CONTEXT) EGL14.eglDestroyContext(eglDisplay, eglContext);
                EGL14.eglReleaseThread();
                EGL14.eglTerminate(eglDisplay);
            } catch (Throwable ignored) {
            }
        }
        eglDisplay = EGL14.EGL_NO_DISPLAY;
        eglContext = EGL14.EGL_NO_CONTEXT;
        eglSurface = EGL14.EGL_NO_SURFACE;
        program = 0;
        quadVbo = 0;
        bgTexture = 0;
        glReady = false;
    }

    private void scheduleFrame() {
        if (!running || !glReady || framePending || choreographer == null) return;
        framePending = true;
        choreographer.postFrameCallback(frameCallback);
    }

    private void uploadBackdropIfNeeded() {
        Backdrop bd = pendingBackdrop.getAndSet(null);
        if (bd != null) {
            activeBackdrop = bd;
            backdropDirty = true;
        }
        if (!backdropDirty || activeBackdrop == null) return;
        backdropDirty = false;
        Bitmap bmp = activeBackdrop.bitmap;
        if (bmp == null || bmp.isRecycled()) return;
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, bgTexture);
        GLES20.glPixelStorei(GLES20.GL_UNPACK_ALIGNMENT, 1);
        if (bmp.getWidth() != bgTexW || bmp.getHeight() != bgTexH) {
            GLUtils.texImage2D(GLES20.GL_TEXTURE_2D, 0, bmp, 0);
            bgTexW = bmp.getWidth();
            bgTexH = bmp.getHeight();
        } else {
            GLUtils.texSubImage2D(GLES20.GL_TEXTURE_2D, 0, 0, 0, bmp);
        }
        hasBackdrop = true;
        bgPad = activeBackdrop.padPx;
    }

    private void drawFrame() {
        State s = state;
        int w = s.width;
        int h = s.height;
        if (w <= 0 || h <= 0) return;
        uploadBackdropIfNeeded();

        GLES20.glViewport(0, 0, w, h);
        GLES20.glClearColor(0f, 0f, 0f, 0f);
        GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT);

        GLES20.glUseProgram(program);
        GLES20.glDisable(GLES20.GL_BLEND);

        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, quadVbo);
        GLES20.glEnableVertexAttribArray(0);
        GLES20.glVertexAttribPointer(0, 2, GLES20.GL_FLOAT, false, 0, 0);

        GLES20.glUniform2f(uRes, w, h);
        GLES20.glUniform2f(uBodyC, s.bodyCx, s.bodyCy);
        GLES20.glUniform2f(uBodyHalf, s.bodyHalfW, s.bodyHalfH);
        GLES20.glUniform1f(uBodyR, s.bodyR);
        GLES20.glUniform2f(uSliderC, s.sliderCx, s.sliderCy);
        GLES20.glUniform2f(uSliderHalf, Math.max(s.sliderHalfW, 1f), Math.max(s.sliderHalfH, 1f));
        GLES20.glUniform1f(uSliderR, s.sliderR);
        GLES20.glUniform1f(uPress, s.press);
        GLES20.glUniform1f(uScale, s.scale);
        GLES20.glUniform1f(uFuseK, s.fuseK);
        GLES20.glUniform2f(uTouch, s.touchX, s.touchY);
        GLES20.glUniform2f(uLight, s.lightX, s.lightY);
        GLES20.glUniform1f(uNight, s.night);
        GLES20.glUniform1f(uTime, (System.nanoTime() - startNanos) / 1_000_000_000f);
        GLES20.glUniform1f(uDensity, s.density);
        GLES20.glUniform1f(uHasBg, hasBackdrop ? 1f : 0f);
        GLES20.glUniform2f(uBgRes, Math.max(bgTexW, 1), Math.max(bgTexH, 1));
        GLES20.glUniform1f(uBgPad, bgPad);
        GLES20.glActiveTexture(GLES20.GL_TEXTURE0);
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, bgTexture);
        GLES20.glUniform1i(uBg, 0);

        GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4);
        GLES20.glDisableVertexAttribArray(0);
        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, 0);

        EGL14.eglSwapBuffers(eglDisplay, eglSurface);
    }
}