package com.shiyin.audio.ui;

import android.content.Context;
import android.content.res.ColorStateList;
import android.content.res.Configuration;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.os.SystemClock;
import android.util.AttributeSet;
import android.view.Choreographer;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.ColorUtils;

import com.shiyin.audio.R;

/**
 * 1.0.6 iOS 26 / Coolapk style Liquid Glass bottom navigation, drawn with Canvas only.
 *
 * <p>The capsule is a clean milky glass plate at 90% opacity (10% see-through) with a soft top
 * gloss, a crisp hairline edge and a subtle contact shadow. The page behind is never captured or
 * rendered into the bar. The selected-tab slider is a single glass pill: at rest it shows only a
 * thin light outline; on a long press or while dragging it elastically scales up so that it
 * visibly overflows the capsule, follows the finger with damping, then springs back onto the
 * target tab and settles to rest. There is no liquid fusion and no real-time shader pass.</p>
 */
public class LiquidNavView extends ViewGroup {
    public interface OnTabSelectedListener {
        void onTabSelected(int index);
    }

    private static final float SPRING_STIFFNESS = 520f;
    private static final float SPRING_DAMPING = 34f;
    private static final float OVERSHOOT_DAMPING = 0.32f;
    /** Elastic swell when long-pressing or sliding; subtler since 1.0.7 (less bounce/overflow). */
    private static final float SCALE_STIFFNESS = 320f;
    private static final float SCALE_DAMPING = 21f;
    /** 1.0 -> 1.18 at swell=1 (~4dp overflow); overshoot is capped at 1.10. */
    private static final float SCALE_GROW = 0.18f;
    private static final long LONG_PRESS_MS = 210L;
    private static final float OUTER_PAD_DP = 16f;

    private final Context context;
    private final float touchSlop;

    // Canvas paints
    private final Paint bodyFill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint bodyGloss = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint bodySheen = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint bodyShade = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint bodyHairline = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint bodyRim = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint shadowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint sliderIdleStroke = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint sliderGlow = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint sliderFill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint sliderGloss = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint sliderShade = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint sliderRim = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final int idleStrokeBaseAlpha;

    private final RectF bodyRect = new RectF();
    private final RectF sliderRect = new RectF();
    private final RectF tempRect = new RectF();

    // Geometry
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
    private float pointerX = 0f;
    private float pointerY = 0f;

    // Elastic swell (long press + drag)
    private float swell = 0f;
    private float swellVelocity = 0f;
    private float swellTarget = 0f;
    private long downTimeMs = 0L;
    private boolean swellFired = false;

    // Slider rect computed every frame, in view pixels
    private float visCx = 0f;
    private float visCy = 0f;
    private float visHalfW = 1f;
    private float visHalfH = 1f;

    private boolean dragging = false;
    private boolean moved = false;
    private boolean frameRunning = false;
    private float downX = 0f;
    private float grabOffset = 0f;
    private float lastFrameNanos = 0f;

    private final Choreographer choreographer = Choreographer.getInstance();
    private final Choreographer.FrameCallback frameCallback = new Choreographer.FrameCallback() {
        @Override
        public void doFrame(long nanos) {
            step(nanos);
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

        bodyFill.setStyle(Paint.Style.FILL);
        bodyGloss.setStyle(Paint.Style.FILL);
        bodySheen.setStyle(Paint.Style.FILL);
        bodyShade.setStyle(Paint.Style.FILL);
        bodyHairline.setStyle(Paint.Style.STROKE);
        bodyHairline.setStrokeWidth(1f * density);
        bodyRim.setStyle(Paint.Style.STROKE);
        bodyRim.setStrokeWidth(1.15f * density);
        shadowPaint.setStyle(Paint.Style.FILL);

        sliderIdleStroke.setStyle(Paint.Style.STROKE);
        sliderIdleStroke.setStrokeWidth(1.1f * density);
        sliderIdleStroke.setColor(ContextCompat.getColor(context, R.color.nav_slider_idle));
        idleStrokeBaseAlpha = Color.alpha(sliderIdleStroke.getColor());
        sliderGlow.setStyle(Paint.Style.FILL);
        sliderFill.setStyle(Paint.Style.FILL);
        sliderGloss.setStyle(Paint.Style.FILL);
        sliderShade.setStyle(Paint.Style.FILL);
        sliderRim.setStyle(Paint.Style.STROKE);
        sliderRim.setStrokeWidth(1.4f * density);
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
        updateSliderGeometry();
        invalidate();
        startFrame();
    }

    public int getSelectedTab() {
        return selected;
    }

    // ---------------------------------------------------------------------
    // Children
    // ---------------------------------------------------------------------

    private int tabCount() {
        return getChildCount();
    }

    private View tabAt(int i) {
        return getChildAt(i);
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
        // Every tab cell keeps a fixed 1.5 : 1 (width : height) ratio and stays centred on
        // phones and tablets alike. OUTER_PAD_DP leaves room for the swelling slider and shadow.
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
        setMeasuredDimension(width, height);
    }

    @Override
    protected void onLayout(boolean changed, int l, int t, int r, int b) {
        int w = r - l;
        int h = b - t;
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
        if (changed) {
            cellWidth = cellWidth();
            targetLeft = contentLeft() + selected * cellWidth;
            if (!dragging && Math.abs(sliderLeft - targetLeft) > 0.5f) {
                sliderLeft = targetLeft;
                springVelocity = 0f;
            }
            updateSliderGeometry();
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
        springVelocity = 0f;
        updateSliderGeometry();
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
                swellFired = false;
                swellTarget = 0f;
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
                if (!moved && Math.abs(x - downX) > touchSlop) {
                    moved = true;
                    // Sliding also makes the slider elastically swell, just like a long press.
                    swellTarget = 1f;
                }
                if (moved) {
                    float rawCenter = x - grabOffset;
                    float minCenter = contentLeft() + cellWidth / 2f;
                    float maxCenter = contentRight() - cellWidth / 2f;
                    float nextCenter = rawCenter;
                    if (nextCenter < minCenter) nextCenter = minCenter - (minCenter - nextCenter) * OVERSHOOT_DAMPING;
                    if (nextCenter > maxCenter) nextCenter = maxCenter + (nextCenter - maxCenter) * OVERSHOOT_DAMPING;
                    float prevCenter = sliderLeft + cellWidth / 2f;
                    springVelocity = (nextCenter - prevCenter) * 18f;
                    sliderLeft = nextCenter - cellWidth / 2f;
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
                swellFired = false;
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
    // Frame loop: spring + elastic swell only (no shader, no backdrop sampling)
    // ---------------------------------------------------------------------

    private void startFrame() {
        if (frameRunning) return;
        frameRunning = true;
        lastFrameNanos = 0L;
        choreographer.postFrameCallback(frameCallback);
    }

    private void step(long nanos) {
        float dtReal = lastFrameNanos == 0L ? 1f / 60f : (nanos - lastFrameNanos) / 1_000_000_000f;
        lastFrameNanos = nanos;
        float realDt = Math.max(1f / 240f, Math.min(0.1f, dtReal));
        float dt = Math.max(1f / 240f, Math.min(0.05f, dtReal));

        // Long press without moving also swells the slider.
        if (dragging && !moved && !swellFired
                && SystemClock.uptimeMillis() - downTimeMs >= LONG_PRESS_MS) {
            swellFired = true;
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
        }

        boolean swellActive = false;
        float sDisp = swell - swellTarget;
        if (Math.abs(sDisp) > 0.002f || Math.abs(swellVelocity) > 0.01f) {
            float acc = -SCALE_STIFFNESS * sDisp - SCALE_DAMPING * swellVelocity;
            swellVelocity += acc * dt;
            swell += swellVelocity * dt;
            // Clamp runaway overshoot; a little bounce above 1 is welcome.
            if (swell > 1.10f) {
                swell = 1.10f;
                swellVelocity = 0f;
            } else if (swell < -0.15f) {
                swell = -0.15f;
                swellVelocity = 0f;
            }
            swellActive = true;
        } else {
            swell = swellTarget;
            swellVelocity = 0f;
        }

        boolean settled = !dragging && !springActive;
        float alphaTarget = (dragging || !settled) ? 1f : 0f;
        float rate = alphaTarget > pressAlpha ? 12f : 3.2f; // form quickly, fade slowly
        pressAlpha += (alphaTarget - pressAlpha) * Math.min(1f, realDt * rate);
        if (Math.abs(pressAlpha - alphaTarget) < 0.004f) pressAlpha = alphaTarget;

        boolean more = springActive || dragging || pressAlpha != alphaTarget || swellActive;
        updateSliderGeometry();
        invalidate();
        if (more) {
            choreographer.postFrameCallback(frameCallback);
        } else {
            frameRunning = false;
            lastFrameNanos = 0L;
        }
    }

    // ---------------------------------------------------------------------
    // Slider geometry
    // ---------------------------------------------------------------------

    private void updateSliderGeometry() {
        int w = getWidth();
        int h = getHeight();
        if (w <= 0 || h <= 0) return;
        float bodyT = outerPad;
        float bodyB = h - outerPad;
        float cy0 = (bodyT + bodyB) / 2f;
        float cell = cellWidth();
        float bodyHalfH = (bodyB - bodyT) / 2f;
        float grow = 1f + SCALE_GROW * swell;
        float baseHalfH = bodyHalfH - 3f * density;
        float baseHalfW = cell / 2f - 2.5f * density;
        float cx0 = sliderLeft + cell / 2f;
        // Swelling is centred on the touch point; as swell returns to 0 this collapses to cx0.
        float growC = 1f + 0.04f * Math.max(0f, swell);
        visCx = pointerX + (cx0 - pointerX) * growC;
        visCy = cy0 + (pointerY - cy0) * 0.04f * Math.max(0f, swell);
        visHalfW = baseHalfW * grow;
        visHalfH = baseHalfH * grow;
    }

    private static int withAlpha(int color, float factor) {
        return ColorUtils.setAlphaComponent(color, Math.max(0, Math.min(255, Math.round(Color.alpha(color) * factor))));
    }

    private static int alphaWhite(float alpha) {
        return Color.argb(Math.max(0, Math.min(255, Math.round(alpha * 255f))), 255, 255, 255);
    }

    private static int alphaBlack(float alpha) {
        return Color.argb(Math.max(0, Math.min(255, Math.round(alpha * 255f))), 0, 0, 0);
    }

    private boolean isNight() {
        return (getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK)
                == Configuration.UI_MODE_NIGHT_YES;
    }

    // ---------------------------------------------------------------------
    // Canvas drawing
    // ---------------------------------------------------------------------

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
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

        // ---- soft contact shadow (layered, nothing sampled from behind) ----
        float shadowSpread = 7f * d;
        int shadowLayers = 6;
        for (int i = shadowLayers; i >= 1; i--) {
            float grow = shadowSpread * i / shadowLayers;
            float a = (night ? 0.075f : 0.045f) * (1.15f - (i - 1) / (float) shadowLayers);
            shadowPaint.setColor(alphaBlack(a));
            tempRect.set(bodyL - grow * 0.35f, bodyT + 3f * d,
                    bodyR + grow * 0.35f, bodyB + 3f * d + grow);
            canvas.drawRoundRect(tempRect, radius + grow * 0.5f, radius + grow * 0.5f, shadowPaint);
        }

        // ---- milky glass capsule: 90% opaque (10% see-through), no page content drawn ----
        bodyFill.setColor(ContextCompat.getColor(context, R.color.nav_fill));
        canvas.drawRoundRect(bodyRect, radius, radius, bodyFill);

        // vertical gloss: bright top, clear middle
        bodyGloss.setShader(new LinearGradient(0f, bodyT, 0f, bodyB,
                new int[]{
                        alphaWhite(night ? 0.11f : 0.58f),
                        alphaWhite(night ? 0.025f : 0.16f),
                        alphaWhite(0f)
                }, new float[]{0f, 0.42f, 0.78f}, Shader.TileMode.CLAMP));
        canvas.drawRoundRect(bodyRect, radius, radius, bodyGloss);
        bodyGloss.setShader(null);

        // top-left sheen
        bodySheen.setShader(new RadialGradient(
                bodyL + (bodyR - bodyL) * 0.22f, bodyT + (bodyB - bodyT) * 0.02f,
                (bodyR - bodyL) * 0.55f,
                new int[]{alphaWhite(night ? 0.12f : 0.46f), alphaWhite(0f)},
                new float[]{0f, 1f}, Shader.TileMode.CLAMP));
        canvas.drawRoundRect(bodyRect, radius, radius, bodySheen);
        bodySheen.setShader(null);

        // faint inner shade along the bottom edge
        bodyShade.setShader(new LinearGradient(0f, bodyB - 18f * d, 0f, bodyB,
                new int[]{alphaBlack(0f), alphaBlack(night ? 0.22f : 0.045f)},
                new float[]{0f, 1f}, Shader.TileMode.CLAMP));
        canvas.drawRoundRect(bodyRect, radius, radius, bodyShade);
        bodyShade.setShader(null);

        // outer hairline for crisp separation on bright backgrounds
        bodyHairline.setColor(ContextCompat.getColor(context, R.color.glass_hairline));
        float in = 0.5f * d;
        tempRect.set(bodyRect.left + in, bodyRect.top + in, bodyRect.right - in, bodyRect.bottom - in);
        canvas.drawRoundRect(tempRect, radius - in, radius - in, bodyHairline);

        // bright glass rim
        int accent = ContextCompat.getColor(context, R.color.accent);
        int violet = ContextCompat.getColor(context, R.color.accent_violet);
        bodyRim.setShader(new LinearGradient(bodyL, bodyT, bodyR, bodyB,
                new int[]{
                        alphaWhite(night ? 0.42f : 0.95f),
                        withAlpha(ContextCompat.getColor(context, R.color.glass_stroke), night ? 0.55f : 0.42f),
                        withAlpha(accent, night ? 0.16f : 0.12f),
                        withAlpha(violet, night ? 0.20f : 0.16f)
                }, new float[]{0f, 0.42f, 0.80f, 1f}, Shader.TileMode.CLAMP));
        float rimIn = 1.2f * d;
        tempRect.set(bodyRect.left + rimIn, bodyRect.top + rimIn, bodyRect.right - rimIn, bodyRect.bottom - rimIn);
        canvas.drawRoundRect(tempRect, radius - rimIn, radius - rimIn, bodyRim);
        bodyRim.setShader(null);

        drawSlider(canvas, d, night, accent, violet);
    }

    private void drawSlider(Canvas canvas, float d, boolean night, int accent, int violet) {
        float w = Math.max(1f, visHalfW * 2f);
        float h = Math.max(1f, visHalfH * 2f);
        sliderRect.set(visCx - w / 2f, visCy - h / 2f, visCx + w / 2f, visCy + h / 2f);
        float radius = Math.min(w, h) / 2f;

        // Idle: only a thin light outline (plus nothing inside so the capsule stays clean).
        float p = pressAlpha;
        int idleAlpha = Math.round(idleStrokeBaseAlpha * (1f - p * 0.85f));
        if (idleAlpha > 3) {
            sliderIdleStroke.setAlpha(idleAlpha);
            canvas.drawRoundRect(sliderRect, radius, radius, sliderIdleStroke);
        }
        if (p <= 0.01f) return;

        // Colored soft lift shadow around the enlarged pill, also spilling outside the capsule.
        int glowLayers = 4;
        float glowSpread = 6f * d;
        for (int i = glowLayers; i >= 1; i--) {
            float grow = glowSpread * i / glowLayers;
            float a = 0.075f * p * (1f - (i - 1) / (float) glowLayers);
            sliderGlow.setColor(withAlpha(accent, a));
            tempRect.set(sliderRect.left - grow * 0.7f, sliderRect.top - grow * 0.45f + 2f * d,
                    sliderRect.right + grow * 0.7f, sliderRect.bottom + grow * 0.85f + 2f * d);
            canvas.drawRoundRect(tempRect, radius + grow * 0.7f, radius + grow * 0.7f, sliderGlow);
        }

        // Milky glass body, tinted lightly by the accent colours.
        sliderFill.setShader(new LinearGradient(sliderRect.left, sliderRect.top, sliderRect.right, sliderRect.bottom,
                new int[]{
                        withAlpha(accent, 0.36f * p),
                        alphaWhite((night ? 0.20f : 0.86f) * p),
                        withAlpha(violet, 0.30f * p)
                }, new float[]{0f, 0.48f, 1f}, Shader.TileMode.CLAMP));
        canvas.drawRoundRect(sliderRect, radius, radius, sliderFill);
        sliderFill.setShader(null);

        // Top gloss
        float glossBottom = sliderRect.top + h * 0.58f;
        sliderGloss.setShader(new LinearGradient(0f, sliderRect.top, 0f, glossBottom,
                new int[]{alphaWhite((night ? 0.22f : 0.62f) * p), alphaWhite(0f)},
                new float[]{0f, 1f}, Shader.TileMode.CLAMP));
        canvas.drawRoundRect(sliderRect, radius, radius, sliderGloss);
        sliderGloss.setShader(null);

        // Bottom inner shade
        sliderShade.setShader(new LinearGradient(0f, sliderRect.bottom - h * 0.34f, 0f, sliderRect.bottom,
                new int[]{alphaBlack(0f), alphaBlack((night ? 0.26f : 0.06f) * p)},
                new float[]{0f, 1f}, Shader.TileMode.CLAMP));
        canvas.drawRoundRect(sliderRect, radius, radius, sliderShade);
        sliderShade.setShader(null);

        // Bright glass rim
        float rimIn = 0.7f * d;
        tempRect.set(sliderRect.left + rimIn, sliderRect.top + rimIn,
                sliderRect.right - rimIn, sliderRect.bottom - rimIn);
        sliderRim.setShader(new LinearGradient(sliderRect.left, sliderRect.top, sliderRect.right, sliderRect.bottom,
                new int[]{
                        withAlpha(Color.WHITE, 0.95f * p),
                        withAlpha(accent, 0.80f * p),
                        withAlpha(Color.WHITE, 0.70f * p),
                        withAlpha(violet, 0.85f * p)
                }, new float[]{0f, 0.34f, 0.62f, 1f}, Shader.TileMode.CLAMP));
        canvas.drawRoundRect(tempRect, Math.max(1f, radius - rimIn), Math.max(1f, radius - rimIn), sliderRim);
        sliderRim.setShader(null);
    }

    /** Styles one tab (icon + optional label) for the active/inactive state. */
    public static void styleTab(ViewGroup tab, ImageView icon, TextView text, boolean active) {
        int iconColor = ContextCompat.getColor(tab.getContext(), active ? R.color.accent : R.color.text_secondary);
        // Deeper accent for the label: keeps contrast on the bright glass in light mode.
        int labelColor = ContextCompat.getColor(tab.getContext(), active ? R.color.accent_text : R.color.text_secondary);
        if (text != null) text.setTextColor(labelColor);
        icon.setImageTintList(ColorStateList.valueOf(iconColor));
    }
}