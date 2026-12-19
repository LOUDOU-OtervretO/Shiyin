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
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import java.util.Random;
import android.util.AttributeSet;
import android.view.Choreographer;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewConfiguration;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.ColorUtils;

import com.shiyin.audio.R;

/**
 * iOS-style liquid glass bottom navigation.
 *
 * Idle: the slider is just a hairline outline; the glass body stays clear with no glow.
 * Press: the slider "forms" - a soft light field fades in and the rim gets stronger.
 * Drag: the slider follows the finger with damped elastic overshoot and stretches slightly
 * along the motion; the light field pools under the finger.
 * Release: a damped spring with a touch of rebound snaps the slider onto the target tab,
 * then the light field fades back to the idle outline.
 */
public class LiquidNavView extends ViewGroup {
    public interface OnTabSelectedListener {
        void onTabSelected(int index);
    }

    private static final float SPRING_STIFFNESS = 520f;
    private static final float SPRING_DAMPING = 30f;
    private static final float OVERSHOOT_DAMPING = 0.32f;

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
    private float lightX = 0f;

    private boolean dragging = false;
    private boolean moved = false;
    private boolean frameRunning = false;
    private float downX = 0f;
    private float grabOffset = 0f;
    private float lastFrameNanos = 0f;
    private final float touchSlop;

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
        setWillNotDraw(false);
        setClipChildren(false);
        touchSlop = ViewConfiguration.get(context).getScaledTouchSlop();
        float d = getResources().getDisplayMetrics().density;

        bodyPaint.setStyle(Paint.Style.FILL);
        // Soft drop shadow drawn by the view itself (API 28+). Elevation shadows render as
        // hard rectangles on some GPUs, so the nav never relies on android:elevation.
        bodyPaint.setShadowLayer(9f * d, 0f, 3f * d, 0x2E000000);

        rimPaint.setStyle(Paint.Style.STROKE);
        rimPaint.setStrokeWidth(1f * d);

        sliderIdleStroke.setStyle(Paint.Style.STROKE);
        sliderIdleStroke.setStrokeWidth(1f * d);
        sliderIdleStroke.setColor(ContextCompat.getColor(context, R.color.nav_slider_idle));

        sliderFill.setStyle(Paint.Style.FILL);
        sliderStroke.setStyle(Paint.Style.STROKE);
        sliderStroke.setStrokeWidth(1f * d);
        glossPaint.setStyle(Paint.Style.STROKE);
        glossPaint.setStrokeWidth(1f * d);
    }

    public void setOnTabSelectedListener(OnTabSelectedListener l) {
        listener = l;
    }

    public void setSelectedTab(int index, boolean animate) {
        int n = getChildCount();
        if (n == 0) return;
        selected = Math.max(0, Math.min(index, n - 1));
        hovered = selected;
        targetLeft = getPaddingLeft() + selected * cellWidth();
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

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        float d = getResources().getDisplayMetrics().density;
        int widthMode = MeasureSpec.getMode(widthMeasureSpec);
        int widthSize = MeasureSpec.getSize(widthMeasureSpec);
        int heightMode = MeasureSpec.getMode(heightMeasureSpec);
        int heightSize = MeasureSpec.getSize(heightMeasureSpec);
        int height = heightMode == MeasureSpec.UNSPECIFIED ? Math.round(64f * d) : heightSize;
        int n = getChildCount();
        int childHeight = Math.max(1, height - getPaddingTop() - getPaddingBottom());
        // 1.0.4: every tab cell is a fixed 1.5 : 1 (width : height) rectangle so the bar keeps the
        // same proportions on phones and tablets. With wrap_content the bar is exactly as wide as
        // its three cells and the parent centres it; an explicit width still divides evenly.
        int cell = Math.round(childHeight * 1.5f);
        int width;
        if (widthMode == MeasureSpec.EXACTLY) {
            width = widthSize;
            if (n > 0) cell = Math.max(1, (width - getPaddingLeft() - getPaddingRight()) / n);
        } else {
            int maxInner = widthSize - getPaddingLeft() - getPaddingRight();
            if (n > 0 && maxInner > 0 && cell * n > maxInner) cell = Math.max(1, maxInner / n);
            width = getPaddingLeft() + getPaddingRight() + cell * n;
        }
        cellPx = cell;
        for (int i = 0; i < n; i++) {
            View child = getChildAt(i);
            if (child.getVisibility() == GONE) continue;
            child.measure(MeasureSpec.makeMeasureSpec(cellPx, MeasureSpec.EXACTLY),
                    MeasureSpec.makeMeasureSpec(childHeight, MeasureSpec.EXACTLY));
        }
        setMeasuredDimension(width, height);
    }

    @Override
    protected void onLayout(boolean changed, int l, int t, int r, int b) {
        int n = getChildCount();
        int top = getPaddingTop();
        int bottom = b - t - getPaddingBottom();
        int left = getPaddingLeft();
        int cell = cellPx > 0 ? cellPx : Math.round(cellWidth());
        for (int i = 0; i < n; i++) {
            View child = getChildAt(i);
            if (child.getVisibility() == GONE) continue;
            child.layout(left, top, left + cell, bottom);
            left += cell;
        }
    }

    private float cellWidth() {
        if (cellPx > 0) return cellPx;
        int n = getChildCount();
        if (n == 0) return 1f;
        return Math.max(1f, (getWidth() - getPaddingLeft() - getPaddingRight()) / (float) n);
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        cellWidth = cellWidth();
        targetLeft = getPaddingLeft() + selected * cellWidth;
        sliderLeft = targetLeft;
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
                downX = event.getX();
                float center = sliderLeft + cellWidth / 2f;
                // Grab the slider where the finger touched it; if the finger lands outside
                // the current slider, center the slider on the finger once it moves.
                grabOffset = Math.abs(downX - center) <= cellWidth / 2f ? downX - center : 0f;
                lightX = downX;
                hovered = selected;
                startFrame();
                return true;
            case MotionEvent.ACTION_MOVE:
                if (!dragging) return false;
                float x = event.getX();
                lightX = Math.max(getPaddingLeft(), Math.min(getWidth() - getPaddingRight(), x));
                if (!moved && Math.abs(x - downX) > touchSlop) moved = true;
                if (moved) {
                    float rawCenter = x - grabOffset;
                    float minCenter = getPaddingLeft() + cellWidth / 2f;
                    float maxCenter = getWidth() - getPaddingRight() - cellWidth / 2f;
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
                invalidate();
                return true;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                if (!dragging) return false;
                dragging = false;
                int released;
                if (event.getActionMasked() != MotionEvent.ACTION_UP) {
                    released = selected;
                } else if (!moved) {
                    // Quick tap: the slider has not moved yet, so pick the tab under the finger.
                    released = indexForCenter(event.getX());
                } else {
                    released = indexForCenter(sliderLeft + cellWidth / 2f);
                }
                hovered = released;
                selectTab(released);
                targetLeft = getPaddingLeft() + released * cellWidth;
                springVelocity = Math.max(-6000f, Math.min(6000f, springVelocity));
                startFrame();
                return true;
            default:
                return super.onTouchEvent(event);
        }
    }

    private int indexForCenter(float center) {
        int n = getChildCount();
        if (n == 0) return 0;
        int idx = Math.round((center - getPaddingLeft() - cellWidth / 2f) / cellWidth);
        return Math.max(0, Math.min(n - 1, idx));
    }

    private void selectTab(int index) {
        if (index == selected) return;
        selected = index;
        if (listener != null) listener.onTabSelected(index);
    }

    // ---------------------------------------------------------------------
    // Frame loop: damped spring + light field fade
    // ---------------------------------------------------------------------

    private void startFrame() {
        if (frameRunning) return;
        frameRunning = true;
        lastFrameNanos = 0L;
        choreographer.postFrameCallback(frameCallback);
    }

    private void step(long nanos) {
        frameRunning = false;
        float dt = lastFrameNanos == 0L ? 1f / 60f : (nanos - lastFrameNanos) / 1_000_000_000f;
        lastFrameNanos = nanos;
        // Frame time is capped loosely: the fade must stay wall-clock correct even when a slow
        // device drops frames, otherwise the press glow lingers for seconds.
        float realDt = Math.max(1f / 240f, Math.min(0.1f, dt));
        dt = Math.max(1f / 240f, Math.min(0.05f, dt));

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

        boolean settled = !dragging && !springActive;
        float alphaTarget = (dragging || !settled) ? 1f : 0f;
        float rate = alphaTarget > pressAlpha ? 12f : 3.2f; // form quickly, fade slowly
        pressAlpha += (alphaTarget - pressAlpha) * Math.min(1f, realDt * rate);
        if (Math.abs(pressAlpha - alphaTarget) < 0.004f) pressAlpha = alphaTarget;

        invalidate();
        if (springActive || dragging || pressAlpha != alphaTarget) startFrame();
    }

    // ---------------------------------------------------------------------
    // Drawing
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
            int a = 2 + (Math.abs(v - 128) >> 3); // 2..17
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
        float d = getResources().getDisplayMetrics().density;
        float radius = 28f * d;
        float w = getWidth();
        float h = getHeight();
        boolean night = isNight();
        bodyRect.set(0f, 0f, w, h);

        // 1) Glass plate: translucent fill with its own soft drop shadow.
        bodyPaint.setColor(ContextCompat.getColor(getContext(), R.color.nav_fill));
        canvas.drawRoundRect(bodyRect, radius, radius, bodyPaint);

        // 2) Frost: tiled grain breaks up whatever is behind the plate so it reads frosted,
        //    not merely transparent.
        grainPaint.setShader(grainShader());
        grainPaint.setAlpha(night ? 110 : 150);
        canvas.drawRoundRect(bodyRect, radius, radius, grainPaint);
        grainPaint.setAlpha(255);
        grainPaint.setShader(null);

        // 3) Soft top light -> faint bottom depth.
        glossPaint.setStyle(Paint.Style.FILL);
        glossPaint.setShader(new LinearGradient(0f, 0f, 0f, h,
                new int[]{
                        withAlpha(Color.WHITE, night ? 0.08f : 0.60f),
                        withAlpha(Color.WHITE, 0f),
                        withAlpha(Color.BLACK, night ? 0f : 0.03f)
                }, new float[]{0f, 0.55f, 1f}, Shader.TileMode.CLAMP));
        canvas.drawRoundRect(bodyRect, radius, radius, glossPaint);
        glossPaint.setShader(null);

        // 4) Specular bloom coming from the upper-left, like light grazing a thick lens.
        sheenPaint.setShader(new RadialGradient(w * 0.26f, -h * 0.18f, w * 0.55f,
                new int[]{
                        withAlpha(Color.WHITE, night ? 0.15f : 0.62f),
                        withAlpha(Color.WHITE, 0f)
                }, new float[]{0f, 1f}, Shader.TileMode.CLAMP));
        canvas.drawRoundRect(bodyRect, radius, radius, sheenPaint);
        sheenPaint.setShader(null);

        // 5) Inner shade at the bottom edge: gives the slab visible thickness.
        innerShadePaint.setShader(new LinearGradient(0f, h - 22f * d, 0f, h,
                new int[]{
                        withAlpha(Color.BLACK, 0f),
                        withAlpha(Color.BLACK, night ? 0.28f : 0.06f)
                }, new float[]{0f, 1f}, Shader.TileMode.CLAMP));
        canvas.drawRoundRect(bodyRect, radius, radius, innerShadePaint);
        innerShadePaint.setShader(null);

        // 6) Outer hairline so the edge stays defined on bright backgrounds.
        hairlinePaint.setStyle(Paint.Style.STROKE);
        hairlinePaint.setStrokeWidth(1f * d);
        hairlinePaint.setColor(ContextCompat.getColor(getContext(), R.color.glass_hairline));
        float in = 0.5f * d;
        innerRect.set(in, in, w - in, h - in);
        canvas.drawRoundRect(innerRect, radius - in, radius - in, hairlinePaint);

        // 7) Rim: hairline that brightens along the top-left, barely-there violet at the far edge.
        rimPaint.setShader(new LinearGradient(0f, 0f, w, h,
                new int[]{
                        withAlpha(ContextCompat.getColor(getContext(), R.color.glass_highlight), night ? 1.0f : 0.85f),
                        withAlpha(ContextCompat.getColor(getContext(), R.color.glass_stroke), night ? 0.6f : 0.5f),
                        withAlpha(ContextCompat.getColor(getContext(), R.color.accent_violet), 0.28f)
                },
                new float[]{0f, 0.55f, 1f}, Shader.TileMode.CLAMP));
        float in2 = 1.2f * d;
        innerRect.set(in2, in2, w - in2, h - in2);
        canvas.drawRoundRect(innerRect, radius - in2, radius - in2, rimPaint);
        rimPaint.setShader(null);

        drawSlider(canvas, d, night);
    }

    private void drawSlider(Canvas canvas, float d, boolean night) {
        float inset = 3f * d;
        float w = cellWidth * (1f + stretch * 2f);
        float h = getHeight() - inset * 2f - stretch * 8f * d;
        float cy = getHeight() / 2f;
        float left = sliderLeft + (cellWidth - w) / 2f + inset * 0.5f;
        float right = sliderLeft + (cellWidth + w) / 2f - inset * 0.5f;
        sliderRect.set(left, cy - h / 2f, right, cy + h / 2f);
        float radius = h / 2f;

        // Idle hairline: always present, softens as the slider forms.
        int idleAlpha = Math.round(255f * (1f - pressAlpha * 0.8f));
        if (idleAlpha > 0) {
            sliderIdleStroke.setAlpha(idleAlpha);
            canvas.drawRoundRect(sliderRect, radius, radius, sliderIdleStroke);
            sliderIdleStroke.setAlpha(255);
        }

        if (pressAlpha <= 0.01f) return;
        float p = pressAlpha;
        int accent = ContextCompat.getColor(getContext(), R.color.accent);
        int violet = ContextCompat.getColor(getContext(), R.color.accent_violet);

        // Raised lens: a soft accent-tinted shadow under the formed slider (drawn by the view
        // itself, never android:elevation).
        sliderShadowPaint.setStyle(Paint.Style.FILL);
        sliderShadowPaint.setColor(withAlpha(accent, 0.22f * p));
        sliderShadowPaint.setShadowLayer(12f * d, 0f, 3f * d, withAlpha(accent, 0.5f * p));
        canvas.drawRoundRect(sliderRect, radius, radius, sliderShadowPaint);
        sliderShadowPaint.clearShadowLayer();

        // Light field pooled under the finger, fading toward the slider edges.
        float lx = Math.max(sliderRect.left, Math.min(sliderRect.right, lightX));
        float lightRadius = Math.max(w * 0.8f, h * 1.3f);
        sliderFill.setShader(new RadialGradient(lx, cy, lightRadius,
                new int[]{
                        withAlpha(accent, 0.34f * p),
                        withAlpha(violet, 0.18f * p),
                        withAlpha(violet, 0f)
                }, new float[]{0f, 0.5f, 1f}, Shader.TileMode.CLAMP));
        canvas.drawRoundRect(sliderRect, radius, radius, sliderFill);
        sliderFill.setShader(null);

        // Rim: stronger refraction while pressed, tinted pink -> white -> violet.
        sliderStroke.setShader(new LinearGradient(sliderRect.left, sliderRect.top,
                sliderRect.right, sliderRect.bottom,
                new int[]{
                        withAlpha(accent, 0.7f * p),
                        withAlpha(Color.WHITE, 0.45f * p),
                        withAlpha(violet, 0.7f * p)
                }, new float[]{0f, 0.5f, 1f}, Shader.TileMode.CLAMP));
        canvas.drawRoundRect(sliderRect, radius, radius, sliderStroke);
        sliderStroke.setShader(null);

        // Inner top highlight so the formed slider reads as a glass lens.
        innerRect.set(sliderRect.left + d, sliderRect.top + d, sliderRect.right - d, sliderRect.bottom - d);
        glossPaint.setShader(new LinearGradient(0f, sliderRect.top, 0f, sliderRect.top + h * 0.6f,
                new int[]{
                        withAlpha(Color.WHITE, 0.36f * p),
                        withAlpha(Color.WHITE, 0f)
                }, new float[]{0f, 1f}, Shader.TileMode.CLAMP));
        canvas.drawRoundRect(innerRect, Math.max(1f, radius - d), Math.max(1f, radius - d), glossPaint);
        glossPaint.setShader(null);

        // Faint shade along the lower inside edge so the slider reads as a convex lens.
        innerShadePaint.setShader(new LinearGradient(0f, sliderRect.top + h * 0.5f, 0f, sliderRect.bottom,
                new int[]{
                        withAlpha(Color.BLACK, 0f),
                        withAlpha(Color.BLACK, (night ? 0.24f : 0.07f) * p)
                }, new float[]{0f, 1f}, Shader.TileMode.CLAMP));
        canvas.drawRoundRect(innerRect, Math.max(1f, radius - d), Math.max(1f, radius - d), innerShadePaint);
        innerShadePaint.setShader(null);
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
