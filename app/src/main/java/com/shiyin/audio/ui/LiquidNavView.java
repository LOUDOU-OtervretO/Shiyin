package com.shiyin.audio.ui;

import android.content.Context;
import android.content.res.ColorStateList;
import android.content.res.Configuration;
import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.PorterDuff;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;
import android.os.SystemClock;
import android.text.TextUtils;
import android.util.AttributeSet;
import android.util.Log;
import android.view.Choreographer;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.TextureView;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.view.ViewParent;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.ColorUtils;

import com.shiyin.audio.R;

import java.util.Random;

/**
 * 1.0.5 iOS-style Liquid Glass bottom navigation, rendered by a real-time shader.
 *
 * <p>The glass pill and its slider are signed distance fields on the GPU. While pressed the two
 * fields melt together with a smooth union, normals come from the live distance gradient, and the
 * page behind the bar is sampled with a normal-driven refraction offset plus a faint R/B spectral
 * fringe. Idle keeps only a hairline rim and a clear interior with no glow; pressing forms a soft
 * light pool; a long press elastically swells the slider around the finger; dragging carries it
 * with damped motion that fuses with the pill edge near the ends; releasing springs it back and
 * lets every deformation, refraction, dispersion and highlight decay together.</p>
 *
 * <p>If EGL/GLES is unavailable the view falls back to the original Canvas glass drawing.</p>
 */
public class LiquidNavView extends ViewGroup implements SensorEventListener {
    public interface OnTabSelectedListener {
        void onTabSelected(int index);
    }

    private static final String TAG = "LiquidNavView";

    private static final float SPRING_STIFFNESS = 520f;
    private static final float SPRING_DAMPING = 30f;
    private static final float OVERSHOOT_DAMPING = 0.32f;
    /** Elastic swell that happens while the finger rests on the slider. */
    private static final float SCALE_STIFFNESS = 300f;
    private static final float SCALE_DAMPING = 15.5f;
    private static final long LONG_PRESS_MS = 210L;
    private static final float OUTER_PAD_DP = 16f;

    private final Context context;
    private final float touchSlop;

    // ---- GL renderer ------------------------------------------------------
    private TextureView glassView;
    private LiquidNavGlassRenderer renderer;
    private volatile boolean glActive = false;

    // ---- Canvas fallback paints ------------------------------------------
    private final Paint bodyPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint rimPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint sliderIdleStroke = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint sliderFill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint sliderStroke = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint glossPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint grainPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint sheenPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint innerShadePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint hairlinePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint sliderShadowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private Bitmap grainBitmap;
    private BitmapShader grainShader;
    private final RectF bodyRect = new RectF();
    private final RectF sliderRect = new RectF();
    private final RectF innerRect = new RectF();

    // ---- geometry ---------------------------------------------------------
    private float outerPad = 42f;
    private float density = 2.625f;

    private OnTabSelectedListener listener;
    private int selected = 0;
    private int hovered = 0;

    private int cellPx = 0;
    private float cellWidth = 1f;
    private float sliderLeft = 0f;
    private float targetLeft = 0f;
    private float springVelocity = 0f;
    private float pressAlpha = 0f;
    private float stretch = 0f;
    private float pointerX = 0f;
    private float pointerY = 0f;

    // long-press elastic swell
    private float swell = 0f;
    private float swellVelocity = 0f;
    private float swellTarget = 0f;
    private long downTimeMs = 0L;
    private boolean longPressTriggered = false;

    // visual slider rect computed for both the shader and the Canvas fallback
    private float visCx = 0f;
    private float visCy = 0f;
    private float visHalfW = 1f;
    private float visHalfH = 1f;

    // virtual light (device tilt via accelerometer, smoothed)
    private float tiltTargetX = 0f;
    private float tiltTargetY = 0f;
    private float tiltX = 0f;
    private float tiltY = 0f;
    private SensorManager sensorManager;
    private boolean sensorRegistered = false;

    private boolean dragging = false;
    private boolean moved = false;
    private boolean frameRunning = false;
    private float downX = 0f;
    private float grabOffset = 0f;
    private float lastFrameNanos = 0f;

    // backdrop capture
    private final Bitmap[] capturePool = new Bitmap[2];
    private int captureIndex = 0;
    private boolean captureScheduled = false;
    private long lastCaptureMs = 0L;
    private boolean firstCaptureDone = false;

    private final Choreographer choreographer = Choreographer.getInstance();
    private final Choreographer.FrameCallback frameCallback = new Choreographer.FrameCallback() {
        @Override
        public void doFrame(long nanos) {
            step(nanos);
        }
    };

    private final Runnable captureRunnable = new Runnable() {
        @Override
        public void run() {
            captureScheduled = false;
            captureBackdropNow();
        }
    };

    public LiquidNavView(Context context) {
        this(context, null);
    }

    public LiquidNavView(Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
        this.context = context;
        setWillNotDraw(false);
        setClipChildren(false);
        touchSlop = ViewConfiguration.get(context).getScaledTouchSlop();
        density = getResources().getDisplayMetrics().density;
        outerPad = OUTER_PAD_DP * density;

        bodyPaint.setStyle(Paint.Style.FILL);
        bodyPaint.setShadowLayer(9f * density, 0f, 3f * density, 0x2E000000);
        rimPaint.setStyle(Paint.Style.STROKE);
        rimPaint.setStrokeWidth(1f * density);
        sliderIdleStroke.setStyle(Paint.Style.STROKE);
        sliderIdleStroke.setStrokeWidth(1f * density);
        sliderIdleStroke.setColor(ContextCompat.getColor(context, R.color.nav_slider_idle));
        sliderFill.setStyle(Paint.Style.FILL);
        sliderStroke.setStyle(Paint.Style.STROKE);
        sliderStroke.setStrokeWidth(1f * density);
        glossPaint.setStyle(Paint.Style.STROKE);
        glossPaint.setStrokeWidth(1f * density);
        sliderShadowPaint.setStyle(Paint.Style.FILL);

        // The real-time glass layer sits under every tab child (index 0).
        renderer = new LiquidNavGlassRenderer(new LiquidNavGlassRenderer.Callback() {
            @Override
            public void onGlActiveChanged(final boolean active) {
                post(new Runnable() {
                    @Override
                    public void run() {
                        glActive = active;
                        pushRenderState();
                        invalidate();
                        if (active) requestBackdropRefresh(true);
                    }
                });
            }
        });
        glassView = new TextureView(context);
        glassView.setOpaque(false);
        glassView.setSurfaceTextureListener(renderer);
        addView(glassView, 0, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));
    }

    public void setOnTabSelectedListener(OnTabSelectedListener l) {
        listener = l;
    }

    public void setSelectedTab(int index, boolean animate) {
        int n = tabCount();
        if (n == 0) return;
        selected = Math.max(0, Math.min(index, n - 1));
        hovered = selected;
        targetLeft = contentLeft() + selected * cellWidth();
        if (!animate) {
            sliderLeft = targetLeft;
            springVelocity = 0f;
        }
        invalidate();
        startFrame();
    }

    public int getSelectedTab() {
        return selected;
    }

    // ---------------------------------------------------------------------
    // Child helpers: index 0 is the TextureView glass layer
    // ---------------------------------------------------------------------

    private int tabCount() {
        return Math.max(0, getChildCount() - (glassView != null ? 1 : 0));
    }

    private View tabAt(int i) {
        return getChildAt(i + (glassView != null ? 1 : 0));
    }

    private float contentLeft() {
        return outerPad + getPaddingLeft();
    }

    private float contentRight() {
        return getWidth() - outerPad - getPaddingRight();
    }

    @Override
    public void onViewAdded(View child) {
        super.onViewAdded(child);
        if (child == glassView) return;
        // Tabs never take clicks themselves; the container handles the whole gesture.
        child.setClickable(false);
        child.setFocusable(false);
    }

    // ---------------------------------------------------------------------
    // Measure / layout
    // ---------------------------------------------------------------------

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        density = getResources().getDisplayMetrics().density;
        outerPad = OUTER_PAD_DP * density;
        int widthMode = MeasureSpec.getMode(widthMeasureSpec);
        int widthSize = MeasureSpec.getSize(widthMeasureSpec);
        int heightMode = MeasureSpec.getMode(heightMeasureSpec);
        int heightSize = MeasureSpec.getSize(heightMeasureSpec);
        int height = heightMode == MeasureSpec.UNSPECIFIED ? Math.round(96f * density) : heightSize;
        int n = tabCount();
        // 1.0.4/1.0.5: every tab cell is a fixed 1.5 : 1 (width : height) rectangle so the bar
        // keeps the same proportions and stays centred on phones and tablets alike.
        // 1.0.5: the view adds a transparent OUTER_PAD_DP border on every side for the realtime
        // shader's contact shadow and liquid fusion; the glass body itself is 64dp tall.
        int outer = Math.round(outerPad);
        int bodyHeight = Math.max(1, height - outer * 2);
        int childHeight = Math.max(1, bodyHeight - getPaddingTop() - getPaddingBottom());
        int cell = Math.round(childHeight * 1.5f);
        int width;
        if (widthMode == MeasureSpec.EXACTLY) {
            width = widthSize;
            if (n > 0) {
                cell = Math.max(1, (width - outer * 2 - getPaddingLeft() - getPaddingRight()) / n);
            }
        } else {
            int maxInner = widthSize - outer * 2 - getPaddingLeft() - getPaddingRight();
            if (n > 0 && maxInner > 0 && cell * n > maxInner) cell = Math.max(1, maxInner / n);
            width = outer * 2 + getPaddingLeft() + getPaddingRight() + cell * n;
        }
        cellPx = cell;
        for (int i = 0; i < n; i++) {
            View child = tabAt(i);
            if (child == null || child.getVisibility() == GONE) continue;
            child.measure(MeasureSpec.makeMeasureSpec(cellPx, MeasureSpec.EXACTLY),
                    MeasureSpec.makeMeasureSpec(childHeight, MeasureSpec.EXACTLY));
        }
        if (glassView != null) {
            glassView.measure(MeasureSpec.makeMeasureSpec(width, MeasureSpec.EXACTLY),
                    MeasureSpec.makeMeasureSpec(height, MeasureSpec.EXACTLY));
        }
        setMeasuredDimension(width, height);
    }

    @Override
    protected void onLayout(boolean changed, int l, int t, int r, int b) {
        int w = r - l;
        int h = b - t;
        if (glassView != null) glassView.layout(0, 0, w, h);
        int n = tabCount();
        int top = Math.round(outerPad) + getPaddingTop();
        int left = Math.round(outerPad) + getPaddingLeft();
        int cell = cellPx > 0 ? cellPx : Math.round(cellWidth());
        int childHeight = h - Math.round(outerPad) * 2 - getPaddingTop() - getPaddingBottom();
        for (int i = 0; i < n; i++) {
            View child = tabAt(i);
            if (child == null || child.getVisibility() == GONE) continue;
            child.layout(left, top, left + cell, top + childHeight);
            left += cell;
        }
        if (changed || !firstCaptureDone) {
            pushRenderState();
            requestBackdropRefresh(firstCaptureDone);
        }
    }

    private float cellWidth() {
        if (cellPx > 0) return cellPx;
        int n = tabCount();
        if (n == 0) return 1f;
        return Math.max(1f, (getWidth() - outerPad * 2 - getPaddingLeft() - getPaddingRight()) / (float) n);
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        density = getResources().getDisplayMetrics().density;
        outerPad = OUTER_PAD_DP * density;
        cellWidth = cellWidth();
        targetLeft = contentLeft() + selected * cellWidth;
        sliderLeft = targetLeft;
        pushRenderState();
        requestBackdropRefresh(true);
    }

    // ---------------------------------------------------------------------
    // Backdrop capture: draws the sibling views that sit behind the nav
    // ---------------------------------------------------------------------

    /** Ask for a fresh capture of the page behind the nav (throttled unless immediate). */
    public void requestBackdropRefresh() {
        requestBackdropRefresh(false);
    }

    public void requestBackdropRefresh(boolean immediate) {
        if (captureScheduled || getWidth() <= 0 || getHeight() <= 0) return;
        long now = SystemClock.uptimeMillis();
        long delay = immediate ? 0L : Math.max(0L, 220L - (now - lastCaptureMs));
        captureScheduled = true;
        postDelayed(captureRunnable, delay);
    }

    private void captureBackdropNow() {
        ViewParent vp = getParent();
        if (!(vp instanceof ViewGroup)) return;
        int w = getWidth();
        int h = getHeight();
        if (w <= 0 || h <= 0 || getVisibility() != VISIBLE) return;
        int pad = Math.round(outerPad);
        int bw = w + pad * 2;
        int bh = h + pad * 2;
        try {
            Bitmap bmp = capturePool[captureIndex];
            if (bmp == null || bmp.isRecycled() || bmp.getWidth() != bw || bmp.getHeight() != bh) {
                bmp = Bitmap.createBitmap(bw, bh, Bitmap.Config.ARGB_8888);
                capturePool[captureIndex] = bmp;
            }
            captureIndex ^= 1;
            Canvas c = new Canvas(bmp);
            c.drawColor(Color.TRANSPARENT, PorterDuff.Mode.CLEAR);
            // bitmap pixel = parent coordinate - nav left/top + pad
            c.translate(pad - getLeft(), pad - getTop());
            ViewGroup parent = (ViewGroup) vp;
            for (int i = 0; i < parent.getChildCount(); i++) {
                View ch = parent.getChildAt(i);
                if (ch == this || ch.getVisibility() != VISIBLE) continue;
                ch.draw(c);
            }
            lastCaptureMs = SystemClock.uptimeMillis();
            firstCaptureDone = true;
            renderer.setBackdrop(bmp, pad);
        } catch (Throwable t) {
            Log.w(TAG, "backdrop capture failed", t);
        }
    }

    // ---------------------------------------------------------------------
    // Touch
    // ---------------------------------------------------------------------

    @Override
    public boolean onInterceptTouchEvent(MotionEvent ev) {
        return true;
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                if (!isEnabled()) return false;
                if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(true);
                dragging = true;
                moved = false;
                longPressTriggered = false;
                downTimeMs = SystemClock.uptimeMillis();
                downX = event.getX();
                pointerX = downX;
                pointerY = event.getY();
                float center = sliderLeft + cellWidth / 2f;
                grabOffset = Math.abs(downX - center) <= cellWidth / 2f ? downX - center : 0f;
                hovered = selected;
                startFrame();
                return true;
            case MotionEvent.ACTION_MOVE:
                if (!dragging) return false;
                float x = event.getX();
                pointerX = Math.max(contentLeft(), Math.min(contentRight(), x));
                pointerY = event.getY();
                if (!moved && Math.abs(x - downX) > touchSlop) moved = true;
                if (moved) {
                    // Moving before the long press fires cancels the swell; once it has fired the
                    // swelled slider rides with the finger until release.
                    if (!longPressTriggered) swellTarget = 0f;
                    float rawCenter = x - grabOffset;
                    float minCenter = contentLeft() + cellWidth / 2f;
                    float maxCenter = contentRight() - cellWidth / 2f;
                    float nextCenter = rawCenter;
                    if (nextCenter < minCenter) nextCenter = minCenter - (minCenter - nextCenter) * OVERSHOOT_DAMPING;
                    if (nextCenter > maxCenter) nextCenter = maxCenter + (nextCenter - maxCenter) * OVERSHOOT_DAMPING;
                    float prevCenter = sliderLeft + cellWidth / 2f;
                    springVelocity = (nextCenter - prevCenter) * 18f;
                    sliderLeft = nextCenter - cellWidth / 2f;
                    stretch = Math.min(0.14f, Math.abs(x - downX) / (getWidth() * 7f));
                    int idx = indexForCenter(rawCenter);
                    if (idx != hovered) {
                        hovered = idx;
                        selectTab(idx);
                    }
                }
                startFrame();
                return true;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                if (!dragging) return false;
                dragging = false;
                swellTarget = 0f;
                longPressTriggered = false;
                int released;
                if (event.getActionMasked() != MotionEvent.ACTION_UP) {
                    released = selected;
                } else if (!moved) {
                    released = indexForCenter(event.getX());
                } else {
                    released = indexForCenter(sliderLeft + cellWidth / 2f);
                }
                hovered = released;
                selectTab(released);
                targetLeft = contentLeft() + released * cellWidth;
                springVelocity = Math.max(-6000f, Math.min(6000f, springVelocity));
                startFrame();
                return true;
            default:
                return super.onTouchEvent(event);
        }
    }

    private int indexForCenter(float center) {
        int n = tabCount();
        if (n == 0) return 0;
        int idx = Math.round((center - contentLeft() - cellWidth / 2f) / cellWidth);
        return Math.max(0, Math.min(n - 1, idx));
    }

    private void selectTab(int index) {
        if (index == selected) return;
        selected = index;
        if (listener != null) listener.onTabSelected(index);
    }

    // ---------------------------------------------------------------------
    // Frame loop: spring, light field, elastic swell
    // ---------------------------------------------------------------------

    private void startFrame() {
        if (frameRunning) return;
        frameRunning = true;
        lastFrameNanos = 0L;
        choreographer.postFrameCallback(frameCallback);
    }

    private void step(long nanos) {
        frameRunning = false;
        float dtReal = lastFrameNanos == 0L ? 1f / 60f : (nanos - lastFrameNanos) / 1_000_000_000f;
        lastFrameNanos = nanos;
        float realDt = Math.max(1f / 240f, Math.min(0.1f, dtReal));
        float dt = Math.max(1f / 240f, Math.min(0.05f, dtReal));

        // Long press on the slider: it swells elastically around the finger.
        if (dragging && !moved && !longPressTriggered
                && SystemClock.uptimeMillis() - downTimeMs >= LONG_PRESS_MS) {
            longPressTriggered = true;
            swellTarget = 1f;
            try {
                performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
            } catch (Throwable ignored) {
            }
        }

        boolean springActive = false;
        if (!dragging) {
            float displacement = sliderLeft - targetLeft;
            if (Math.abs(displacement) > 0.4f || Math.abs(springVelocity) > 8f) {
                float accel = -SPRING_STIFFNESS * displacement - SPRING_DAMPING * springVelocity;
                springVelocity += accel * dt;
                sliderLeft += springVelocity * dt;
                springActive = true;
            } else {
                sliderLeft = targetLeft;
                springVelocity = 0f;
            }
            stretch += (0f - stretch) * Math.min(1f, dt * 10f);
        }

        boolean swellActive = false;
        float sDisp = swell - swellTarget;
        if (Math.abs(sDisp) > 0.002f || Math.abs(swellVelocity) > 0.01f) {
            float acc = -SCALE_STIFFNESS * sDisp - SCALE_DAMPING * swellVelocity;
            swellVelocity += acc * dt;
            swell += swellVelocity * dt;
            // Clamp runaway overshoot; a little bounce above 1 is welcome.
            if (swell > 1.35f) {
                swell = 1.35f;
                swellVelocity = 0f;
            } else if (swell < -0.25f) {
                swell = -0.25f;
                swellVelocity = 0f;
            }
            swellActive = true;
        } else {
            swell = swellTarget;
            swellVelocity = 0f;
        }

        // Smooth device-tilt light
        tiltX += (tiltTargetX - tiltX) * Math.min(1f, dt * 8f);
        tiltY += (tiltTargetY - tiltY) * Math.min(1f, dt * 8f);

        boolean settled = !dragging && !springActive;
        float alphaTarget = (dragging || !settled) ? 1f : 0f;
        float rate = alphaTarget > pressAlpha ? 12f : 3.2f; // form quickly, fade slowly
        pressAlpha += (alphaTarget - pressAlpha) * Math.min(1f, realDt * rate);
        if (Math.abs(pressAlpha - alphaTarget) < 0.004f) pressAlpha = alphaTarget;

        boolean more = springActive || dragging || pressAlpha != alphaTarget || swellActive;
        pushRenderState();
        renderer.state.continuous = more;
        renderer.requestRender();
        invalidate();
        if (more) startFrame();
    }

    // ---------------------------------------------------------------------
    // Render state
    // ---------------------------------------------------------------------

    private void pushRenderState() {
        if (renderer == null) return;
        int w = getWidth();
        int h = getHeight();
        if (w <= 0 || h <= 0) return;
        float d = density;
        float bodyL = outerPad;
        float bodyT = outerPad;
        float bodyR = w - outerPad;
        float bodyB = h - outerPad;
        float cy0 = (bodyT + bodyB) / 2f;
        float cell = cellWidth();
        float baseHalfH = (bodyB - bodyT) / 2f - 3f * d;
        float baseHalfW = cell / 2f - 2.5f * d;

        // Elastic swell scales the slider around the touch point.
        float grow = 1f + 0.16f * swell;
        float growC = 1f + 0.10f * swell;
        float cx0 = sliderLeft + cell / 2f;
        float cx = pointerX + (cx0 - pointerX) * growC;
        float cy = cy0 + (pointerY - cy0) * 0.08f * swell;
        float halfW = baseHalfW * grow + stretch * cell;
        float halfH = baseHalfH * grow;

        visCx = cx;
        visCy = cy;
        visHalfW = halfW;
        visHalfH = halfH;

        // Liquid adhesion: the union radius grows as the slider nears the pill edge or swells.
        float gap = Math.min(Math.min(cx - halfW - bodyL, bodyR - (cx + halfW)),
                Math.min(cy - halfH - bodyT, bodyB - (cy + halfH)));
        float prox = 1f - Math.max(0f, Math.min(1f, gap / (9f * d)));
        float fuseK = pressAlpha * (1.2f * d + 3.0f * d * prox)
                + Math.max(0f, swell) * 5.0f * d * (0.5f + 1.0f * prox);
        if (fuseK < 0.05f * d) fuseK = 0f;

        LiquidNavGlassRenderer.State s = renderer.state;
        s.width = w;
        s.height = h;
        s.bodyCx = (bodyL + bodyR) / 2f;
        s.bodyCy = cy0;
        s.bodyHalfW = (bodyR - bodyL) / 2f;
        s.bodyHalfH = (bodyB - bodyT) / 2f;
        s.bodyR = s.bodyHalfH;
        s.sliderCx = cx;
        s.sliderCy = cy;
        s.sliderHalfW = halfW;
        s.sliderHalfH = halfH;
        s.sliderR = Math.min(halfW, halfH);
        s.press = pressAlpha;
        s.scale = swell;
        s.fuseK = fuseK;
        s.touchX = pointerX;
        s.touchY = pointerY;
        s.lightX = tiltX;
        s.lightY = tiltY;
        s.night = isNight() ? 1f : 0f;
        s.density = d;
    }

    // ---------------------------------------------------------------------
    // Sensor: virtual light follows device attitude
    // ---------------------------------------------------------------------

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        try {
            sensorManager = (SensorManager) context.getSystemService(Context.SENSOR_SERVICE);
            if (sensorManager != null) {
                Sensor accel = sensorManager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER);
                if (accel != null) {
                    sensorManager.registerListener(this, accel, SensorManager.SENSOR_DELAY_UI);
                    sensorRegistered = true;
                }
            }
        } catch (Throwable ignored) {
        }
    }

    @Override
    protected void onDetachedFromWindow() {
        if (sensorRegistered && sensorManager != null) {
            try {
                sensorManager.unregisterListener(this);
            } catch (Throwable ignored) {
            }
            sensorRegistered = false;
        }
        if (renderer != null) renderer.shutdown();
        super.onDetachedFromWindow();
    }

    @Override
    public void onSensorChanged(SensorEvent event) {
        if (event.sensor == null || event.sensor.getType() != Sensor.TYPE_ACCELEROMETER) return;
        float ax = event.values[0] / 9.81f;
        float ay = event.values[1] / 9.81f;
        tiltTargetX = Math.max(-1f, Math.min(1f, ax));
        tiltTargetY = Math.max(-1f, Math.min(1f, ay));
        if (pressAlpha > 0.01f || swell > 0.01f) startFrame();
    }

    @Override
    public void onAccuracyChanged(Sensor sensor, int accuracy) {
    }

    // ---------------------------------------------------------------------
    // Canvas fallback drawing (used only when the GL layer is not active)
    // ---------------------------------------------------------------------

    private static int withAlpha(int color, float factor) {
        return ColorUtils.setAlphaComponent(color, Math.max(0, Math.min(255, Math.round(Color.alpha(color) * factor))));
    }

    private boolean isNight() {
        return (getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK)
                == Configuration.UI_MODE_NIGHT_YES;
    }

    /** Fine frost grain tiled inside the plate; deterministic so it never flickers between frames. */
    private Bitmap grain() {
        if (grainBitmap != null) return grainBitmap;
        int size = 96;
        Bitmap bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
        int[] px = new int[size * size];
        Random rnd = new Random(0x5EED5EEDL);
        for (int i = 0; i < px.length; i++) {
            int v = rnd.nextInt(256);
            int a = 2 + (Math.abs(v - 128) >> 3);
            px[i] = (v > 127 ? 0x00FFFFFF : 0x00000000) | (a << 24);
        }
        bmp.setPixels(px, 0, size, 0, 0, size, size);
        grainBitmap = bmp;
        return bmp;
    }

    private BitmapShader grainShader() {
        if (grainShader == null) {
            grainShader = new BitmapShader(grain(), Shader.TileMode.REPEAT, Shader.TileMode.REPEAT);
        }
        return grainShader;
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        if (glActive) return;
        float d = density;
        float w = getWidth();
        float h = getHeight();
        float bodyL = outerPad;
        float bodyT = outerPad;
        float bodyR = w - outerPad;
        float bodyB = h - outerPad;
        float radius = (bodyB - bodyT) / 2f;
        boolean night = isNight();
        bodyRect.set(bodyL, bodyT, bodyR, bodyB);

        bodyPaint.setColor(ContextCompat.getColor(context, R.color.nav_fill));
        canvas.drawRoundRect(bodyRect, radius, radius, bodyPaint);

        grainPaint.setShader(grainShader());
        grainPaint.setAlpha(night ? 110 : 150);
        canvas.drawRoundRect(bodyRect, radius, radius, grainPaint);
        grainPaint.setAlpha(255);
        grainPaint.setShader(null);

        glossPaint.setStyle(Paint.Style.FILL);
        glossPaint.setShader(new LinearGradient(0f, bodyT, 0f, bodyB,
                new int[]{
                        withAlpha(Color.WHITE, night ? 0.08f : 0.60f),
                        withAlpha(Color.WHITE, 0f),
                        withAlpha(Color.BLACK, night ? 0f : 0.03f)
                }, new float[]{0f, 0.55f, 1f}, Shader.TileMode.CLAMP));
        canvas.drawRoundRect(bodyRect, radius, radius, glossPaint);
        glossPaint.setShader(null);

        sheenPaint.setShader(new RadialGradient(bodyL + (bodyR - bodyL) * 0.26f, bodyT - (bodyB - bodyT) * 0.18f,
                (bodyR - bodyL) * 0.55f,
                new int[]{
                        withAlpha(Color.WHITE, night ? 0.15f : 0.62f),
                        withAlpha(Color.WHITE, 0f)
                }, new float[]{0f, 1f}, Shader.TileMode.CLAMP));
        canvas.drawRoundRect(bodyRect, radius, radius, sheenPaint);
        sheenPaint.setShader(null);

        innerShadePaint.setShader(new LinearGradient(0f, bodyB - 22f * d, 0f, bodyB,
                new int[]{
                        withAlpha(Color.BLACK, 0f),
                        withAlpha(Color.BLACK, night ? 0.28f : 0.06f)
                }, new float[]{0f, 1f}, Shader.TileMode.CLAMP));
        canvas.drawRoundRect(bodyRect, radius, radius, innerShadePaint);
        innerShadePaint.setShader(null);

        hairlinePaint.setStyle(Paint.Style.STROKE);
        hairlinePaint.setStrokeWidth(1f * d);
        hairlinePaint.setColor(ContextCompat.getColor(context, R.color.glass_hairline));
        float in = 0.5f * d;
        innerRect.set(bodyRect.left + in, bodyRect.top + in, bodyRect.right - in, bodyRect.bottom - in);
        canvas.drawRoundRect(innerRect, radius - in, radius - in, hairlinePaint);

        rimPaint.setShader(new LinearGradient(bodyL, bodyT, bodyR, bodyB,
                new int[]{
                        withAlpha(ContextCompat.getColor(context, R.color.glass_highlight), night ? 1.0f : 0.85f),
                        withAlpha(ContextCompat.getColor(context, R.color.glass_stroke), night ? 0.6f : 0.5f),
                        withAlpha(ContextCompat.getColor(context, R.color.accent_violet), 0.28f)
                },
                new float[]{0f, 0.55f, 1f}, Shader.TileMode.CLAMP));
        float in2 = 1.2f * d;
        innerRect.set(bodyRect.left + in2, bodyRect.top + in2, bodyRect.right - in2, bodyRect.bottom - in2);
        canvas.drawRoundRect(innerRect, radius - in2, radius - in2, rimPaint);
        rimPaint.setShader(null);

        drawSlider(canvas, d, night);
    }

    private void drawSlider(Canvas canvas, float d, boolean night) {
        float w = Math.max(1f, visHalfW * 2f);
        float h = Math.max(1f, visHalfH * 2f);
        sliderRect.set(visCx - w / 2f, visCy - h / 2f, visCx + w / 2f, visCy + h / 2f);
        float radius = Math.min(w, h) / 2f;

        int idleAlpha = Math.round(255f * (1f - pressAlpha * 0.8f));
        if (idleAlpha > 0) {
            sliderIdleStroke.setAlpha(idleAlpha);
            canvas.drawRoundRect(sliderRect, radius, radius, sliderIdleStroke);
            sliderIdleStroke.setAlpha(255);
        }
        if (pressAlpha <= 0.01f) return;
        float p = pressAlpha;
        int accent = ContextCompat.getColor(context, R.color.accent);
        int violet = ContextCompat.getColor(context, R.color.accent_violet);

        sliderShadowPaint.setColor(withAlpha(accent, 0.22f * p));
        sliderShadowPaint.setShadowLayer(12f * d, 0f, 3f * d, withAlpha(accent, 0.5f * p));
        canvas.drawRoundRect(sliderRect, radius, radius, sliderShadowPaint);
        sliderShadowPaint.clearShadowLayer();

        float lx = Math.max(sliderRect.left, Math.min(sliderRect.right, pointerX));
        float lightRadius = Math.max(w * 0.8f, h * 1.3f);
        sliderFill.setShader(new RadialGradient(lx, visCy, lightRadius,
                new int[]{
                        withAlpha(accent, 0.34f * p),
                        withAlpha(violet, 0.18f * p),
                        withAlpha(violet, 0f)
                }, new float[]{0f, 0.5f, 1f}, Shader.TileMode.CLAMP));
        canvas.drawRoundRect(sliderRect, radius, radius, sliderFill);
        sliderFill.setShader(null);

        sliderStroke.setShader(new LinearGradient(sliderRect.left, sliderRect.top,
                sliderRect.right, sliderRect.bottom,
                new int[]{
                        withAlpha(accent, 0.7f * p),
                        withAlpha(Color.WHITE, 0.45f * p),
                        withAlpha(violet, 0.7f * p)
                }, new float[]{0f, 0.5f, 1f}, Shader.TileMode.CLAMP));
        canvas.drawRoundRect(sliderRect, radius, radius, sliderStroke);
        sliderStroke.setShader(null);

        innerRect.set(sliderRect.left + d, sliderRect.top + d, sliderRect.right - d, sliderRect.bottom - d);
        glossPaint.setStyle(Paint.Style.FILL);
        glossPaint.setShader(new LinearGradient(0f, sliderRect.top, 0f, sliderRect.top + h * 0.6f,
                new int[]{
                        withAlpha(Color.WHITE, 0.36f * p),
                        withAlpha(Color.WHITE, 0f)
                }, new float[]{0f, 1f}, Shader.TileMode.CLAMP));
        canvas.drawRoundRect(innerRect, Math.max(1f, radius - d), Math.max(1f, radius - d), glossPaint);
        glossPaint.setShader(null);
    }

    /** Styles one tab (icon + label) for the active/inactive state. */
    public static void styleTab(ViewGroup tab, ImageView icon, TextView text, boolean active) {
        int iconColor = ContextCompat.getColor(tab.getContext(), active ? R.color.accent : R.color.text_secondary);
        // Deeper accent for the label: keeps contrast on the bright glass in light mode.
        int labelColor = ContextCompat.getColor(tab.getContext(), active ? R.color.accent_text : R.color.text_secondary);
        text.setTextColor(labelColor);
        icon.setImageTintList(ColorStateList.valueOf(iconColor));
    }
}