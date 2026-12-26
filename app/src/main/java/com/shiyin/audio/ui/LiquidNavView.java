package com.shiyin.audio.ui;

import android.content.Context;
import android.content.res.ColorStateList;
import android.content.res.Configuration;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorMatrix;
import android.graphics.ColorMatrixColorFilter;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffXfermode;
import android.graphics.RectF;
import android.graphics.RenderEffect;
import android.graphics.RenderNode;
import android.graphics.RuntimeShader;
import android.graphics.Shader;
import android.os.Build;
import android.os.SystemClock;
import android.util.AttributeSet;
import android.util.Log;
import android.util.TypedValue;
import android.view.Choreographer;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.view.ViewParent;
import android.view.ViewTreeObserver;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.annotation.Nullable;
import androidx.annotation.RequiresApi;
import androidx.core.content.ContextCompat;

import com.shiyin.audio.R;

import java.util.IdentityHashMap;

/**
 * Liquid Glass bottom navigation — faithful Android View port of the three-layer pipeline used by
 * Coolapk's liquid glass tab bar (fork of Kyant0/AndroidLiquidGlass `LiquidBottomTabs`, Apache-2.0)
 * and Apple's WWDC25 Liquid Glass material principles.
 *
 * Layer 1 (onDraw + child views):
 *   Bar glass = vibrancy(1.5) -> blur(8dp) -> lens(24dp, 24dp) applied ONLY to the raw background
 *   backdrop; containerColor (40% #FAFAFA / #121212) and 0.5dp specular highlight are drawn AFTER
 *   refraction, and the real child tabs are drawn at fixed positions (alpha=1, scale=1, never moved).
 * Layer 2 (offscreen tabsBackdrop, sampled only inside the droplet):
 *   Own glass capsule (blur(8dp) + vibrancy + lens(24dp*p) + containerColor) + labels/icons drawn
 *   at their exact fixed positions, scaled around their own tab center by lerp(1, 1.2, p) and
 *   tinted to the selected accent colors. Covers Layer 1 labels cleanly inside the droplet.
 * Layer 3 (droplet lens, drawn above Layer 1):
 *   Combines [opaque page backdrop + Layer 2 tabsBackdrop] aligned in screen space (inverse
 *   layerBlock transform so background doesn't smear when the droplet stretches) and applies
 *   ONLY lens(10dp*p, 14dp*p) — NO blur and NO milky surface paint on the lens. Surface wash fades
 *   out on press (Black/White 0.1*(1-p) + Black 0.03*p), with Kyant0 drop shadow, inner shadow
 *   (radius 8dp*p, offsetY = radius, black 0.15*p) and 0.5dp directional highlight (alpha p).
 *
 * Motion: Kyant0 DampedDragAnimation spring specs (value 1.0/1000, press 1.0/1000,
 * scaleX 0.6/250, scaleY 0.7/250, velocity 0.5/300, pressedScale = 78/56 for both axes), closed-form
 * analytic spring integration using real wall-clock dt (never runs in slow motion on slow frames).
 * Drag updates targetValue incrementally (targetValue + dx/tabWidth) with zero touchSlop deadzone.
 * Pages switch on release to round(targetValue), never mid-drag. Labels never change coordinates.
 *
 * Performance: pure GPU RenderNode / RenderEffect (zero CPU pixel loops, zero Bitmap allocations).
 * Static bar glass and backdrop are only re-recorded when the background actually changes (scroll /
 * page update); tabsBackdrop only re-records when quantized press step changes. Choreographer stops
 * posting frames the moment all springs settle; no self-sustaining OnDraw invalidation loops.
 */
public class LiquidNavView extends ViewGroup {
    private static final String TAG = "LiquidNavView";

    public interface OnTabSelectedListener {
        void onTabSelected(int index);
    }

    // ---- geometry (dp) ----
    private static final float DEFAULT_HEIGHT_DP = 108f;
    private static final float BODY_HEIGHT_DP = 62f;
    private static final float BODY_BOTTOM_INSET_DP = 20f;
    private static final float SIDE_GUTTER_DP = 4f;
    private static final float DROP_REST_H_DP = 56f;

    // ---- optical parameters (Kyant0 exact) ----
    private static final float BAR_BLUR_DP = 8f;
    private static final float BAR_LENS_DP = 24f;
    private static final float DROP_LENS_HEIGHT_DP = 10f;
    private static final float DROP_LENS_AMOUNT_DP = 14f;
    private static final float VIBRANCY_SATURATION = 1.5f;
    private static final int PRESS_QUANT_STEPS = 64;

    // ---- motion (Kyant0 DampedDragAnimation spring specs) ----
    private static final float PRESSED_SCALE = 78f / 56f; // both X and Y -> 78dp from 56dp
    private static final float STRETCH_LIMIT = 0.2f;
    private static final float SETTLE_FRACTION = 0.025f;

    private final Context context;
    private final float density;
    private final float touchSlop;
    private final Choreographer choreographer;

    private float sideGutterPx;
    private float bodyHeightPx;
    private float bodyTop;
    private float bodyBottom;
    private float dropRestH;

    private int selected = 0;
    private OnTabSelectedListener listener;
    private boolean positioned;

    // ---- spring animation state ----
    private final Spring sValue;     // tab index (float)
    private final Spring sVelocity;  // normalized velocity (bar-widths/sec) for liquid stretch
    private final Spring sPress;     // 0..1 press progress
    private final Spring sScaleX;    // 1..pressedScale (0.6 damping)
    private final Spring sScaleY;    // 1..pressedScale (0.7 damping)

    private boolean frameScheduled;
    private long lastFrameNs;

    private boolean fingerDown;
    private boolean dragging;
    private boolean releasePending;
    private long releaseStartMs;
    private long lastMoveUptimeMs;
    private float downX;
    private float downY;
    private float lastX;
    private float dragTarget;
    private int activePointerId = MotionEvent.INVALID_POINTER_ID;

    // ---- derived droplet state applied every draw ----
    private float dropCenterX;
    private float dropScaleX = 1f;
    private float dropScaleY = 1f;
    private float pressProgress;

    // ---- paints (preallocated) ----
    private final Paint barSurfacePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint fallbackBarPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint fallbackDropPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint fallbackDropStroke = new Paint(Paint.ANTI_ALIAS_FLAG);

    private final Path barClipPath = new Path();
    private final Path dropClipPath = new Path();
    private final RectF tmpRect = new RectF();
    private final int[] selfScreenLoc = new int[2];
    private final int[] childScreenLoc = new int[2];

    private final IdentityHashMap<TextView, Float> defaultTextSizes = new IdentityHashMap<>();
    private final IdentityHashMap<TextView, Float> lastAppliedTextSizes = new IdentityHashMap<>();

    // ---- backdrop caching / self-limiting invalidation ----
    private volatile boolean backdropDirty = true;
    private long lastSelfInvalidateMs = 0L;
    private boolean tabsCacheValid = false;
    private int lastTabsPStep = -1;
    private boolean lastTabsNight = false;

    private GpuRenderer gpu;
    private boolean gpuFailed;

    private final ViewTreeObserver.OnScrollChangedListener scrollListener =
            new ViewTreeObserver.OnScrollChangedListener() {
                @Override
                public void onScrollChanged() {
                    backdropDirty = true;
                    invalidateGlass();
                }
            };

    /**
     * Sync background when other views draw for external reasons (new cover art loaded, tab switch,
     * etc.). Never calls bare invalidate() in a self-triggering loop: our own invalidations are
     * timestamped and ignored for 80ms, bounding catch-up work to a single extra frame.
     */
    private final ViewTreeObserver.OnPreDrawListener preDrawListener =
            new ViewTreeObserver.OnPreDrawListener() {
                @Override
                public boolean onPreDraw() {
                    long now = SystemClock.uptimeMillis();
                    if (now - lastSelfInvalidateMs > 80L) {
                        backdropDirty = true;
                        invalidateGlass();
                    }
                    return true;
                }
            };

    private final Choreographer.FrameCallback frameCallback = new Choreographer.FrameCallback() {
        @Override
        public void doFrame(long frameTimeNanos) {
            onFrame(frameTimeNanos);
        }
    };

    public LiquidNavView(Context context) {
        this(context, null);
    }

    public LiquidNavView(Context context, @Nullable AttributeSet attrs) {
        this(context, attrs, 0);
    }

    public LiquidNavView(Context context, @Nullable AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
        this.context = context;
        this.density = context.getResources().getDisplayMetrics().density;
        this.touchSlop = ViewConfiguration.get(context).getScaledTouchSlop();
        this.choreographer = Choreographer.getInstance();

        this.sideGutterPx = SIDE_GUTTER_DP * density;
        this.bodyHeightPx = BODY_HEIGHT_DP * density;
        this.dropRestH = DROP_REST_H_DP * density;

        this.sValue = new Spring(1.0f, 1000f, 0.001f, 0.02f, 0f);
        this.sVelocity = new Spring(0.5f, 300f, 0.01f, 0.3f, 0f);
        this.sPress = new Spring(1.0f, 1000f, 0.001f, 0.02f, 0f);
        this.sScaleX = new Spring(0.6f, 250f, 0.001f, 0.02f, 1f);
        this.sScaleY = new Spring(0.7f, 250f, 0.001f, 0.02f, 1f);

        setWillNotDraw(false);
        setClipChildren(false);
        setClipToPadding(false);
        applyThemeColors();
        computeDropletState();
    }

    private void applyThemeColors() {
        boolean night = isNight();
        // Kyant0 containerColor: #FAFAFA at 40% (0x66) light, #121212 at 40% dark
        barSurfacePaint.setColor(night ? 0x66121212 : 0x66FAFAFA);

        fallbackBarPaint.setColor(night ? 0x991A1C24 : 0x8CFAFAFA);
        fallbackDropPaint.setColor(night ? 0x2EFFFFFF : 0x1A0B1220);
        fallbackDropStroke.setColor(night ? 0x33FFFFFF : 0x220B1220);
        fallbackDropStroke.setStyle(Paint.Style.STROKE);
        fallbackDropStroke.setStrokeWidth(Math.max(1f, 0.5f * density));
        tabsCacheValid = false;
        if (Build.VERSION.SDK_INT >= 33) {
            markGpuTintDirty();
        }
    }

    private boolean isNight() {
        int mode = getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK;
        return mode == Configuration.UI_MODE_NIGHT_YES;
    }

    // ------------------------------------------------------------------
    // Public API (compatible with MainActivity)
    // ------------------------------------------------------------------

    public void setOnTabSelectedListener(OnTabSelectedListener l) {
        listener = l;
    }

    public void invalidateBackdrop() {
        backdropDirty = true;
        invalidateGlass();
    }

    public void setSelectedTab(int index, boolean animate) {
        int n = tabCount();
        if (n == 0) return;
        selected = Math.max(0, Math.min(index, n - 1));
        dragTarget = selected;
        backdropDirty = true;
        if (!animate || fingerDown || !positioned) {
            sValue.snapTo(selected);
            sVelocity.snapTo(0f);
            sPress.snapTo(0f);
            sScaleX.snapTo(1f);
            sScaleY.snapTo(1f);
            releasePending = false;
            computeDropletState();
            tabsCacheValid = false;
            invalidateGlass();
            return;
        }
        // Kyant0 animateToValue: lift, glide, then release once settled.
        pressSprings();
        sValue.animateTo(selected);
        releasePending = true;
        releaseStartMs = SystemClock.uptimeMillis();
        tabsCacheValid = false;
        scheduleFrames();
        invalidateGlass();
    }

    public int getSelectedTab() {
        return selected;
    }

    public static void styleTab(ViewGroup tab, ImageView icon, TextView text, boolean active) {
        if (tab == null) return;
        tab.setSelected(active);
        int iconColor = ContextCompat.getColor(tab.getContext(),
                active ? R.color.accent : R.color.text_secondary);
        int labelColor = ContextCompat.getColor(tab.getContext(),
                active ? R.color.accent_text : R.color.text_secondary);
        if (text != null) text.setTextColor(labelColor);
        if (icon != null) icon.setImageTintList(ColorStateList.valueOf(iconColor));
        ViewParent p = tab.getParent();
        if (p instanceof LiquidNavView) {
            ((LiquidNavView) p).onTabColorsChanged();
        }
    }

    private void onTabColorsChanged() {
        tabsCacheValid = false;
        markGpuTintDirty();
    }

    @RequiresApi(33)
    private void markGpuTintDirty() {
        if (gpu != null) gpu.tintColorsDirty = true;
    }

    private void invalidateGlass() {
        lastSelfInvalidateMs = SystemClock.uptimeMillis();
        super.invalidate();
    }

    // ------------------------------------------------------------------
    // Lifecycle
    // ------------------------------------------------------------------

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        ViewTreeObserver vto = getRootView().getViewTreeObserver();
        vto.addOnScrollChangedListener(scrollListener);
        vto.addOnPreDrawListener(preDrawListener);
        backdropDirty = true;
        normalizeLayerOneChildren();
        positioned = false;
    }

    @Override
    protected void onDetachedFromWindow() {
        try {
            ViewTreeObserver vto = getRootView().getViewTreeObserver();
            if (vto.isAlive()) {
                vto.removeOnScrollChangedListener(scrollListener);
                vto.removeOnPreDrawListener(preDrawListener);
            }
        } catch (Throwable ignored) {
        }
        choreographer.removeFrameCallback(frameCallback);
        frameScheduled = false;
        fingerDown = false;
        dragging = false;
        releasePending = false;
        super.onDetachedFromWindow();
    }

    @Override
    protected void onConfigurationChanged(Configuration newConfig) {
        super.onConfigurationChanged(newConfig);
        applyThemeColors();
        backdropDirty = true;
        invalidateGlass();
    }

    private void normalizeLayerOneChildren() {
        for (int i = 0; i < getChildCount(); i++) {
            View c = getChildAt(i);
            if (c == null) continue;
            if (c.getAlpha() != 1f) c.setAlpha(1f);
            if (c.getScaleX() != 1f) c.setScaleX(1f);
            if (c.getScaleY() != 1f) c.setScaleY(1f);
            if (c.getTranslationX() != 0f) c.setTranslationX(0f);
            if (c.getTranslationY() != 0f) c.setTranslationY(0f);
            c.setClickable(false);
            c.setFocusable(false);
        }
    }

    @Override
    public void onViewAdded(View child) {
        super.onViewAdded(child);
        child.setClickable(false);
        child.setFocusable(false);
        tabsCacheValid = false;
    }

    @Override
    public void onViewRemoved(View child) {
        super.onViewRemoved(child);
        tabsCacheValid = false;
    }

    // ------------------------------------------------------------------
    // Measure & Layout — fixed cells, labels never move
    // ------------------------------------------------------------------

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        int widthMode = MeasureSpec.getMode(widthMeasureSpec);
        int widthSize = MeasureSpec.getSize(widthMeasureSpec);
        int heightMode = MeasureSpec.getMode(heightMeasureSpec);
        int heightSize = MeasureSpec.getSize(heightMeasureSpec);

        int width = widthMode == MeasureSpec.UNSPECIFIED ? Math.round(340f * density) : widthSize;
        int height = heightMode == MeasureSpec.EXACTLY ? heightSize : Math.round(DEFAULT_HEIGHT_DP * density);
        height = Math.max(Math.round(bodyHeightPx + 40f * density), height);

        int n = Math.max(1, tabCount());
        float bodyL = sideGutterPx + getPaddingLeft();
        float bodyR = width - sideGutterPx - getPaddingRight();
        float cellW = Math.max(1f, (bodyR - bodyL) / n);
        int cellPx = Math.max(1, Math.round(cellW));
        int childH = Math.max(1, Math.round(bodyHeightPx - 4f * density));
        float minLabelPx = 8.8f * density;
        float maxTextW = Math.max(8f * density, cellPx - 10f * density);

        for (int i = 0; i < tabCount(); i++) {
            View child = getChildAt(i);
            if (child == null || child.getVisibility() == GONE) continue;
            child.measure(MeasureSpec.makeMeasureSpec(cellPx, MeasureSpec.EXACTLY),
                    MeasureSpec.makeMeasureSpec(childH, MeasureSpec.EXACTLY));

            TextView label = findLabel(child);
            if (label != null && label.getText() != null && label.getText().length() > 0) {
                Float def = defaultTextSizes.get(label);
                Float lastApplied = lastAppliedTextSizes.get(label);
                if (def == null || lastApplied == null
                        || Math.abs(label.getTextSize() - lastApplied) > 0.3f) {
                    def = label.getTextSize();
                    defaultTextSizes.put(label, def);
                }
                float cur = label.getTextSize();
                float wAtCur = label.getPaint().measureText(label.getText().toString());
                float wDef = cur > 1f ? wAtCur * (def / cur) : wAtCur;
                float target = def;
                if (wDef > maxTextW && wDef > 1f) {
                    target = Math.max(minLabelPx, def * (maxTextW / wDef) * 0.97f);
                }
                if (Math.abs(cur - target) > 0.2f) {
                    label.setTextSize(TypedValue.COMPLEX_UNIT_PX, target);
                    lastAppliedTextSizes.put(label, target);
                    child.measure(MeasureSpec.makeMeasureSpec(cellPx, MeasureSpec.EXACTLY),
                            MeasureSpec.makeMeasureSpec(childH, MeasureSpec.EXACTLY));
                } else {
                    lastAppliedTextSizes.put(label, cur);
                }
            }
        }
        setMeasuredDimension(width, height);
    }

    private TextView findLabel(View v) {
        if (v instanceof TextView) {
            Object tag = v.getTag();
            return "navLabel".equals(tag) ? (TextView) v : null;
        }
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) {
                TextView found = findLabel(g.getChildAt(i));
                if (found != null) return found;
            }
        }
        return null;
    }

    @Override
    protected void onLayout(boolean changed, int l, int t, int r, int b) {
        bodyBottom = getHeight() - BODY_BOTTOM_INSET_DP * density - getPaddingBottom();
        bodyTop = bodyBottom - bodyHeightPx;

        int n = tabCount();
        float bl = bodyLeft();
        float cw = cellWidth();
        int top = Math.round(bodyTop + 2f * density);
        int bottom = Math.round(bodyBottom - 2f * density);
        for (int i = 0; i < n; i++) {
            View child = getChildAt(i);
            int left = Math.round(bl + i * cw);
            int right = Math.round(bl + (i + 1) * cw);
            if (child != null && child.getVisibility() != GONE) {
                child.layout(left, top, right, bottom);
            }
        }
        if (!positioned) {
            sValue.snapTo(selected);
        }
        normalizeLayerOneChildren();
        computeDropletState();
        backdropDirty = true;
        tabsCacheValid = false;
        positioned = true;
        invalidateGlass();
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        bodyBottom = h - BODY_BOTTOM_INSET_DP * density - getPaddingBottom();
        bodyTop = bodyBottom - bodyHeightPx;
        positioned = false;
        backdropDirty = true;
        tabsCacheValid = false;
        computeDropletState();
    }

    private int tabCount() {
        return getChildCount();
    }

    private float bodyLeft() {
        return sideGutterPx + getPaddingLeft();
    }

    private float bodyRight() {
        return getWidth() - sideGutterPx - getPaddingRight();
    }

    private float cellWidth() {
        int n = Math.max(1, tabCount());
        return Math.max(1f, (bodyRight() - bodyLeft()) / n);
    }

    private float bodyCenterY() {
        return (bodyTop + bodyBottom) * 0.5f;
    }

    private int indexFromX(float x) {
        int n = tabCount();
        if (n <= 0) return 0;
        float rel = (x - bodyLeft()) / Math.max(1f, cellWidth());
        return Math.max(0, Math.min(n - 1, (int) Math.floor(rel)));
    }

    // ------------------------------------------------------------------
    // Touch & gesture — Kyant0 DampedDragAnimation + DragGestureInspector
    // ------------------------------------------------------------------

    @Override
    public boolean onInterceptTouchEvent(MotionEvent ev) {
        return isEnabled();
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        if (!isEnabled()) return false;
        int action = event.getActionMasked();
        switch (action) {
            case MotionEvent.ACTION_DOWN: {
                ViewParent parent = getParent();
                if (parent != null) parent.requestDisallowInterceptTouchEvent(true);
                activePointerId = event.getPointerId(0);
                fingerDown = true;
                dragging = false;
                releasePending = false;
                downX = lastX = event.getX();
                downY = event.getY();
                int tapIdx = indexFromX(event.getX());
                int curCell = Math.max(0, Math.min(tabCount() - 1,
                        Math.round(clamp(sValue.value(), 0f, Math.max(0, tabCount() - 1)))));
                pressSprings();
                if (tapIdx != curCell) {
                    // Finger pressed another cell directly: lift and glide droplet there while held.
                    dragTarget = tapIdx;
                    sValue.animateTo(tapIdx);
                } else {
                    dragTarget = sValue.target();
                }
                sVelocity.animateTo(0f);
                lastMoveUptimeMs = SystemClock.uptimeMillis();
                try {
                    performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                } catch (Throwable ignored) {
                }
                scheduleFrames();
                invalidateGlass();
                return true;
            }
            case MotionEvent.ACTION_MOVE: {
                if (!fingerDown) return true;
                int pIdx = event.findPointerIndex(activePointerId);
                if (pIdx < 0) pIdx = 0;
                float x = event.getX(pIdx);
                float y = event.getY(pIdx);
                float dx = x - lastX;
                lastX = x;
                if (Math.abs(x - downX) > touchSlop * 0.35f || Math.abs(y - downY) > touchSlop * 0.6f) {
                    dragging = true;
                }
                // Incremental target update with zero deadzone (Kyant0 targetValue + dx/tabWidth).
                if (dx != 0f) {
                    float maxV = Math.max(0, tabCount() - 1);
                    dragTarget = clamp(dragTarget + dx / Math.max(1f, cellWidth()), 0f, maxV);
                    sValue.animateTo(dragTarget);
                }
                lastMoveUptimeMs = SystemClock.uptimeMillis();
                scheduleFrames();
                return true;
            }
            case MotionEvent.ACTION_UP: {
                if (!fingerDown) return super.onTouchEvent(event);
                fingerDown = false;
                dragging = false;
                float maxV = Math.max(0, tabCount() - 1);
                int target = Math.round(clamp(dragTarget, 0f, maxV));
                sValue.animateTo(target);
                sVelocity.animateTo(0f);
                releasePending = true;
                releaseStartMs = SystemClock.uptimeMillis();
                commitSelection(target);
                maybeFinishRelease();
                scheduleFrames();
                invalidateGlass();
                return true;
            }
            case MotionEvent.ACTION_CANCEL: {
                fingerDown = false;
                dragging = false;
                float maxV = Math.max(0, tabCount() - 1);
                int target = Math.max(0, Math.min((int) maxV, selected));
                dragTarget = target;
                sValue.animateTo(target);
                sVelocity.animateTo(0f);
                releasePending = true;
                releaseStartMs = SystemClock.uptimeMillis();
                maybeFinishRelease();
                scheduleFrames();
                invalidateGlass();
                return true;
            }
            default:
                return true;
        }
    }

    private void commitSelection(int target) {
        if (target == selected) {
            invalidateGlass();
            return;
        }
        selected = target;
        if (listener != null) {
            listener.onTabSelected(target);
        }
        // MainActivity.applyTab calls styleTab which updates colors; keep fallback color refresh too.
        tabsCacheValid = false;
        invalidateGlass();
    }

    private void pressSprings() {
        sPress.animateTo(1f);
        sScaleX.animateTo(PRESSED_SCALE);
        sScaleY.animateTo(PRESSED_SCALE);
    }

    private void maybeFinishRelease() {
        if (!releasePending || fingerDown || dragging) return;
        int n = Math.max(1, tabCount());
        float threshold = Math.max((n - 1f) * SETTLE_FRACTION, 0.001f);
        boolean arrived = Math.abs(sValue.value() - sValue.target()) <= threshold;
        boolean timedOut = SystemClock.uptimeMillis() - releaseStartMs > 1200L;
        if (arrived || timedOut) {
            releasePending = false;
            sPress.animateTo(0f);
            sScaleX.animateTo(1f);
            sScaleY.animateTo(1f);
        }
    }

    private void scheduleFrames() {
        if (frameScheduled) return;
        frameScheduled = true;
        lastFrameNs = 0L;
        choreographer.postFrameCallback(frameCallback);
    }

    private void onFrame(long frameTimeNanos) {
        frameScheduled = false;
        long prev = lastFrameNs;
        float dt = prev == 0L ? 1f / 60f : (frameTimeNanos - prev) * 1e-9f;
        this.lastFrameNs = frameTimeNanos;
        if (dt <= 0f) dt = 1f / 60f;
        if (dt > 0.1f) dt = 0.1f; // cap only pause-size jumps; closed-form solver is exact for any dt

        float prevVal = sValue.value();
        boolean valueMoved = sValue.update(dt);
        int n = Math.max(1, tabCount());
        if (sValue.isRunning()) {
            float perSec = (sValue.value() - prevVal) / Math.max(dt, 0.001f);
            float normalized = perSec / Math.max(1f, n - 1f);
            sVelocity.animateTo(clamp(normalized, -30f, 30f));
        } else if (valueMoved || fingerDown) {
            // Finger holding still (or value arrived): liquid stretch relaxes to zero.
            if (SystemClock.uptimeMillis() - lastMoveUptimeMs > 32L) {
                sVelocity.animateTo(0f);
            }
        }
        sVelocity.update(dt);
        sPress.update(dt);
        sScaleX.update(dt);
        sScaleY.update(dt);

        computeDropletState();
        maybeFinishRelease();

        boolean more = sValue.isRunning() || sVelocity.isRunning() || sPress.isRunning()
                || sScaleX.isRunning() || sScaleY.isRunning() || releasePending;
        if (more) {
            frameScheduled = true;
            choreographer.postFrameCallback(frameCallback);
        }
        invalidateGlass();
    }

    private void computeDropletState() {
        int n = Math.max(1, tabCount());
        float val = clamp(sValue.value(), 0f, n - 1f);
        dropCenterX = bodyLeft() + (val + 0.5f) * cellWidth();
        pressProgress = clamp(sPress.value(), 0f, 1f);

        float v = sVelocity.value() / 10f;
        float stretchX = clamp(0.75f * v, -STRETCH_LIMIT, STRETCH_LIMIT);
        float stretchY = clamp(0.25f * v, -STRETCH_LIMIT, STRETCH_LIMIT);
        float sx = sScaleX.value() / Math.max(0.3f, 1f - stretchX);
        float sy = sScaleY.value() * Math.max(0.3f, 1f - stretchY);
        dropScaleX = clamp(sx, 0.75f, 2.1f);
        dropScaleY = clamp(sy, 0.75f, 2.1f);
    }

    private static float clamp(float v, float lo, float hi) {
        return v < lo ? lo : Math.min(v, hi);
    }

    // ------------------------------------------------------------------
    // Drawing
    // ------------------------------------------------------------------

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        int w = getWidth();
        int h = getHeight();
        if (w <= 0 || h <= 0) return;

        boolean night = isNight();
        boolean hw = canvas.isHardwareAccelerated() && Build.VERSION.SDK_INT >= 33 && !gpuFailed;
        if (hw) {
            try {
                ensureGpu(night);
                float barH = 64f * density; // Kyant0 Layer 1 outer height = 64dp (glass is drawn before .padding(4.dp))
                float barL = 0f;
                float barT = bodyCenterY() - barH * 0.5f;
                float barW = w;
                if (backdropDirty || !gpu.pageRawValid || gpu.night != night
                        || gpu.viewW != w || gpu.viewH != h || Math.abs(gpu.barW - barW) > 0.5f) {
                    getLocationOnScreen(selfScreenLoc);
                    recordBackdropAndBarGlass(night, barL, barT, barW, barH);
                }
                drawBarGlassLayer(canvas, night, barL, barT, barW, barH);
                return;
            } catch (Throwable t) {
                gpuFailed = true;
                Log.w(TAG, "GPU glass failed, using flat fallback: " + t);
            }
        }
        drawBarFallback(canvas, 0f, bodyCenterY() - 32f * density, w, 64f * density);
    }

    @Override
    protected void dispatchDraw(Canvas canvas) {
        // Layer 1: real child tabs drawn at their fixed positions (never moved/scaled).
        super.dispatchDraw(canvas);

        float dropW = cellWidth();
        float dropH = dropRestH;
        if (dropW <= 0) return;

        boolean night = isNight();
        float p = pressProgress;

        boolean hw = canvas.isHardwareAccelerated() && Build.VERSION.SDK_INT >= 33 && !gpuFailed;
        if (hw) {
            try {
                ensureGpu(night);
                float barH = 64f * density;
                float barL = 0f;
                float barT = bodyCenterY() - barH * 0.5f;
                float barW = getWidth();
                if (backdropDirty || !gpu.pageRawValid || gpu.night != night
                        || gpu.viewW != getWidth() || gpu.viewH != getHeight() || Math.abs(gpu.barW - barW) > 0.5f) {
                    getLocationOnScreen(selfScreenLoc);
                    recordBackdropAndBarGlass(night, barL, barT, barW, barH);
                }
                drawDropletGpu(canvas, night, dropW, dropH, p);
                return;
            } catch (Throwable t) {
                Log.w(TAG, "Droplet GPU draw failed: " + t);
                gpuFailed = true;
            }
        }
        drawDropletFallback(canvas, dropW, dropH, p);
    }

    private void drawBarFallback(Canvas canvas, float barL, float barT, float barW, float barH) {
        float r = barH * 0.5f;
        canvas.drawRoundRect(barL, barT, barL + barW, barT + barH, r, r, fallbackBarPaint);
    }

    private void drawDropletFallback(Canvas canvas, float dropW, float dropH, float p) {
        canvas.save();
        canvas.translate(dropCenterX, bodyCenterY());
        canvas.scale(dropScaleX, dropScaleY);
        float r = dropH * 0.5f;
        float hw = dropW * 0.5f;
        float hh = dropH * 0.5f;
        canvas.drawRoundRect(-hw, -hh, hw, hh, r, r, fallbackDropPaint);
        canvas.drawRoundRect(-hw, -hh, hw, hh, r, r, fallbackDropStroke);
        canvas.restore();
    }

    // ------------------------------------------------------------------
    // GPU pipeline (API 33+, hardware canvas only)
    // ------------------------------------------------------------------

    @RequiresApi(33)
    private void ensureGpu(boolean night) {
        if (gpu == null) {
            gpu = new GpuRenderer(density);
        }
        if (gpu.night != night || gpu.tintColorsDirty) {
            gpu.updateTintColors(
                    ContextCompat.getColor(context, R.color.accent),
                    ContextCompat.getColor(context, R.color.accent_text));
        }
    }

    /**
     * Record page background once into pageRawNode (view-local origin nodeOriginX/Y) and then bake
     * Layer 1's blurred/refracted bar glass into barGlassNode. Only called when background is dirty.
     */
    @RequiresApi(33)
    private void recordBackdropAndBarGlass(boolean night, float barL, float barT, float barW, float barH) {
        gpu.night = night;
        gpu.viewW = getWidth();
        gpu.viewH = getHeight();
        gpu.barL = barL;
        gpu.barT = barT;
        gpu.barW = barW;
        gpu.barH = barH;

        float marginX = 72f * density;
        float marginY = 72f * density;
        gpu.nodeOriginX = (float) Math.floor(barL - marginX);
        gpu.nodeOriginY = (float) Math.floor(barT - marginY);
        int pw = Math.round(barW + marginX * 2f);
        int ph = Math.round(barH + marginY * 2f);
        gpu.pageW = pw;
        gpu.pageH = ph;

        gpu.pageRawNode.setPosition(0, 0, pw, ph);
        RecordingCanvasScope pageScope = new RecordingCanvasScope(gpu.pageRawNode, pw, ph);
        try {
            Canvas rc = pageScope.canvas;
            drawPageBackdrop(rc, selfScreenLoc[0] + gpu.nodeOriginX, selfScreenLoc[1] + gpu.nodeOriginY, pw, ph);
        } finally {
            pageScope.end();
        }
        gpu.pageRawNode.setRenderEffect(null);
        gpu.pageRawValid = true;

        // Precompute soft frosted page backdrop (vibrancy 1.5 + blur 8dp, NO lens baked in so droplet
        // applies the ONLY refraction inside its lens). Recorded once per backdrop change — 0 cost/frame.
        gpu.pageSoftNode.setPosition(0, 0, pw, ph);
        RecordingCanvasScope softScope = new RecordingCanvasScope(gpu.pageSoftNode, pw, ph);
        try {
            Canvas rc = softScope.canvas;
            rc.drawRenderNode(gpu.pageRawNode);
        } finally {
            softScope.end();
        }
        gpu.pageSoftNode.setRenderEffect(gpu.barBlurVibrancyEffect);

        backdropDirty = false;
        tabsCacheValid = false;

        // Layer 1 bar glass: record raw page backdrop into barGlassNode and apply chain
        // [inner blur+vibrancy] -> [outer lens(24dp,24dp)]. Static during press!
        int barPad = Math.round(30f * density);
        gpu.barPad = barPad;
        int bw = Math.round(barW);
        int bh = Math.round(barH);
        int rw = bw + barPad * 2;
        int rh = bh + barPad * 2;
        gpu.barGlassW = rw;
        gpu.barGlassH = rh;
        gpu.barGlassNode.setPosition(0, 0, rw, rh);
        RecordingCanvasScope barScope = new RecordingCanvasScope(gpu.barGlassNode, rw, rh);
        try {
            Canvas rc = barScope.canvas;
            // pageRawNode local (0,0) is view-local (nodeOriginX, nodeOriginY);
            // barGlassNode local (0,0) is view-local (barL - barPad, barT - barPad).
            float dx = gpu.nodeOriginX - (barL - barPad);
            float dy = gpu.nodeOriginY - (barT - barPad);
            rc.translate(dx, dy);
            rc.drawRenderNode(gpu.pageRawNode);
        } finally {
            barScope.end();
        }

        float r = bh * 0.5f;
        float lensPx = BAR_LENS_DP * density;
        gpu.barLensShader.setFloatUniform("size", (float) bw, (float) bh);
        gpu.barLensShader.setFloatUniform("offset", (float) -barPad, (float) -barPad);
        gpu.barLensShader.setFloatUniform("cornerRadii", r, r, r, r);
        gpu.barLensShader.setFloatUniform("refractionHeight", lensPx);
        gpu.barLensShader.setFloatUniform("refractionAmount", -lensPx);
        gpu.barLensShader.setFloatUniform("depthEffect", 0f);
        gpu.barGlassNode.setRenderEffect(RenderEffect.createChainEffect(
                RenderEffect.createRuntimeShaderEffect(gpu.barLensShader, "content"),
                gpu.barBlurVibrancyEffect));
    }

    /**
     * Layer 1 bar glass onDraw: static barGlassNode scaled by layerBlock scale on screen, clipped to
     * Capsule; containerColor + InteractiveHighlight + 0.5dp Highlight drawn AFTER refraction.
     */
    @RequiresApi(33)
    private void drawBarGlassLayer(Canvas canvas, boolean night, float barL, float barT, float barW, float barH) {
        float p = pressProgress;
        float barScale = 1f + (16f * density / Math.max(1f, barW)) * p;
        float barCX = barL + barW * 0.5f;
        float barCY = bodyCenterY();
        float r = barH * 0.5f;

        // Subtle Kyant0 Shadow.Default (radius 24dp -> soft sigma 12dp, offsetY 4dp, black 0.1) while pressed
        // plus a very quiet ambient shadow at rest so capsule floats cleanly off background.
        drawSoftShadow(canvas, barL, barT, barW, barH, 0.06f + 0.04f * p, 3f * density, 10f * density);

        canvas.save();
        canvas.scale(barScale, barScale, barCX, barCY);

        barClipPath.reset();
        barClipPath.addRoundRect(barL, barT, barL + barW, barT + barH, r, r, Path.Direction.CW);
        canvas.save();
        canvas.clipPath(barClipPath);
        canvas.translate(barL - gpu.barPad, barT - gpu.barPad);
        canvas.drawRenderNode(gpu.barGlassNode);
        canvas.restore();

        // containerColor ON TOP of lensed backdrop (never refracted itself)
        canvas.save();
        canvas.clipPath(barClipPath);
        canvas.drawRect(barL, barT, barL + barW, barT + barH, barSurfacePaint);

        // Kyant0 InteractiveHighlight: gentle radial white wash following droplet X on bar glass
        if (p > 0.01f) {
            float lx = clamp((dropCenterX - barL) / Math.max(0.5f, barScale), 0f, barW);
            gpu.bloomShader.setFloatUniform("size", barW, barH);
            gpu.bloomShader.setFloatUniform("position", lx, barH * 0.5f);
            gpu.bloomShader.setFloatUniform("radius", barH * 1.5f);
            gpu.bloomShader.setFloatUniform("color", 1f, 1f, 1f, 0.12f * p);
            gpu.bloomPaint.setShader(gpu.bloomShader);
            canvas.save();
            canvas.translate(barL, barT);
            canvas.drawRect(0f, 0f, barW, barH, gpu.bloomPaint);
            canvas.restore();
            gpu.bloomPaint.setShader(null);
        }
        canvas.restore();

        // Kyant0 Highlight on bar (0.5dp directional glint, subtle SRC_OVER — no neon ring on dark)
        drawSpecularHighlight(canvas, barL, barT, barW, barH, r, 0.55f, gpu.barHlShader);
        canvas.restore(); // outer barScale save
    }

    /**
     * Record accent-tinted icons & labels into tabsLayerNode (view-local coordinate space) at
     * their exact fixed tab positions, scaled around each tab's own center by lerp(1, 1.2, p).
     * Only re-recorded when the quantized press step changes (zero blur cost).
     */
    @RequiresApi(33)
    private void ensureTabsLayer(boolean night, float dropW, float dropH, float p, int pStep) {
        int viewW = getWidth();
        int viewH = getHeight();
        if (viewW <= 0 || viewH <= 0) return;
        if (tabsCacheValid && gpu.tabsLayerValid && lastTabsPStep == pStep
                && lastTabsNight == night && gpu.tabsViewW == viewW && gpu.tabsViewH == viewH) {
            return;
        }

        float zoom = 1f + 0.2f * (pStep / (float) PRESS_QUANT_STEPS); // lerp(1, 1.2, p)

        // Icon and Label tint layers at FIXED positions (scaled around own tab center, never dragged)
        gpu.iconTintNode.setPosition(0, 0, viewW, viewH);
        RecordingCanvasScope iconScope = new RecordingCanvasScope(gpu.iconTintNode, viewW, viewH);
        try {
            recordTabItems(iconScope.canvas, true, zoom);
        } finally {
            iconScope.end();
        }
        gpu.iconTintNode.setRenderEffect(gpu.iconTintEffect);

        gpu.labelTintNode.setPosition(0, 0, viewW, viewH);
        RecordingCanvasScope labelScope = new RecordingCanvasScope(gpu.labelTintNode, viewW, viewH);
        try {
            recordTabItems(labelScope.canvas, false, zoom);
        } finally {
            labelScope.end();
        }
        gpu.labelTintNode.setRenderEffect(gpu.labelTintEffect);

        // tabsLayerNode now holds ONLY crisp accent-tinted labels/icons + untinted badges at fixed
        // screen positions (no second blur pass and no second white capsule — true clear lensing).
        gpu.tabsLayerNode.setPosition(0, 0, viewW, viewH);
        RecordingCanvasScope tabsScope = new RecordingCanvasScope(gpu.tabsLayerNode, viewW, viewH);
        try {
            Canvas rc = tabsScope.canvas;
            rc.drawRenderNode(gpu.iconTintNode);
            rc.drawRenderNode(gpu.labelTintNode);

            // Untinted badges (e.g. download count pill) keep own colors
            int n = tabCount();
            for (int i = 0; i < n; i++) {
                View tab = getChildAt(i);
                if (!(tab instanceof ViewGroup) || tab.getVisibility() != VISIBLE) continue;
                ViewGroup g = (ViewGroup) tab;
                for (int k = 1; k < g.getChildCount(); k++) {
                    View sub = g.getChildAt(k);
                    if (sub == null || sub.getVisibility() != VISIBLE || sub.getWidth() <= 0 || sub.getHeight() <= 0) {
                        continue;
                    }
                    float cx = tab.getLeft() + tab.getWidth() * 0.5f;
                    float cy = bodyCenterY();
                    int sv = rc.save();
                    rc.scale(zoom, zoom, cx, cy);
                    rc.translate(tab.getLeft() + sub.getLeft(), tab.getTop() + sub.getTop());
                    sub.draw(rc);
                    rc.restoreToCount(sv);
                }
            }
        } finally {
            tabsScope.end();
        }

        gpu.tabsLayerValid = true;
        gpu.tabsViewW = viewW;
        gpu.tabsViewH = viewH;
        tabsCacheValid = true;
        lastTabsPStep = pStep;
        lastTabsNight = night;
    }

    @RequiresApi(33)
    private void recordTabItems(Canvas rc, boolean drawIcons, float zoom) {
        int n = tabCount();
        for (int i = 0; i < n; i++) {
            View tab = getChildAt(i);
            if (tab == null || tab.getVisibility() != VISIBLE || tab.getWidth() <= 0) continue;
            float cx = tab.getLeft() + tab.getWidth() * 0.5f;
            float cy = bodyCenterY();

            if (tab instanceof ViewGroup) {
                ViewGroup g = (ViewGroup) tab;
                for (int k = 0; k < g.getChildCount(); k++) {
                    View sub = g.getChildAt(k);
                    if (sub == null || sub.getVisibility() != VISIBLE) continue;
                    if (k == 0 && sub instanceof ViewGroup) {
                        ViewGroup box = (ViewGroup) sub;
                        for (int j = 0; j < box.getChildCount(); j++) {
                            View item = box.getChildAt(j);
                            if (item == null || item.getVisibility() != VISIBLE
                                    || item.getWidth() <= 0 || item.getHeight() <= 0) continue;
                            boolean isIcon = item instanceof ImageView;
                            boolean isLabel = item instanceof TextView;
                            if (drawIcons != isIcon || (!isIcon && !isLabel)) continue;
                            if (!drawIcons && isLabel && item.getTag() != null
                                    && !"navLabel".equals(item.getTag()) && !(item instanceof TextView)) {
                                continue;
                            }
                            int itemLeft = tab.getLeft() + sub.getLeft() + item.getLeft();
                            int itemTop = tab.getTop() + sub.getTop() + item.getTop();
                            int sv = rc.save();
                            rc.scale(zoom, zoom, cx, cy);
                            rc.translate(itemLeft, itemTop);
                            item.draw(rc);
                            rc.restoreToCount(sv);
                        }
                    } else if (k != 0 && !(sub instanceof android.widget.ImageView) && !(sub instanceof TextView)) {
                        // Badge handled separately untinted
                    }
                }
            } else if (!drawIcons) {
                int sv = rc.save();
                rc.scale(zoom, zoom, cx, cy);
                rc.translate(tab.getLeft(), tab.getTop());
                tab.draw(rc);
                rc.restoreToCount(sv);
            }
        }
    }

    @RequiresApi(33)
    private void drawDropletGpu(Canvas canvas, boolean night, float dropW, float dropH, float p) {
        int w = Math.round(dropW);
        int h = Math.round(dropH);
        if (w <= 0 || h <= 0) return;

        int pStep = Math.round(clamp(p, 0f, 1f) * PRESS_QUANT_STEPS);
        ensureTabsLayer(night, dropW, dropH, p, pStep);

        int m = Math.round(22f * density);
        int rw = w + m * 2;
        int rh = h + m * 2;
        float hw = dropW * 0.5f;
        float hh = dropH * 0.5f;
        float barCY = bodyCenterY();
        float dropLeftLocal = dropCenterX - hw;
        float dropTopLocal = barCY - hh;
        float sxSafe = Math.max(0.5f, dropScaleX);
        float sySafe = Math.max(0.5f, dropScaleY);

        // Record [opaque page backdrop + Layer 2 tabsBackdrop] at screen-aligned coordinates
        // using InverseLayerScope scale(1/sx, 1/sy) around capsule center.
        gpu.dropContentNode.setPosition(0, 0, rw, rh);
        RecordingCanvasScope dropScope = new RecordingCanvasScope(gpu.dropContentNode, rw, rh);
        try {
            Canvas rc = dropScope.canvas;
            float icx = m + hw;
            float icy = m + hh;
            rc.save();
            rc.translate(icx, icy);
            rc.scale(1f / sxSafe, 1f / sySafe);
            rc.translate(-dropCenterX, -barCY);

            // backdrop1: pre-frosted page backdrop (soft blur, un-refracted; droplet adds lens below)
            rc.save();
            rc.translate(gpu.nodeOriginX, gpu.nodeOriginY);
            rc.drawRenderNode(gpu.pageSoftNode);
            rc.restore();

            // Clear glass veil over frosted backdrop: keeps pink labels clean while letting soft
            // colors of artwork/playlist shine through (never grey).
            float tintA = night ? (0.06f - 0.03f * progressFromStep(pStep))
                                : (0.26f - 0.10f * progressFromStep(pStep));
            gpu.dropTintPaint.setColor(Color.WHITE);
            gpu.dropTintPaint.setAlpha(Math.round(255f * tintA));
            rc.drawRect(dropCenterX - hw - m, barCY - hh - m,
                        dropCenterX + hw + m, barCY + hh + m, gpu.dropTintPaint);

            // backdrop2: crisp accent-tinted labels & icons at exact screen positions
            rc.drawRenderNode(gpu.tabsLayerNode);
            rc.restore();
        } finally {
            dropScope.end();
        }

        // Droplet lens ONLY (lens(10dp*p, 14dp*p), NO blur on droplet!)
        if (pStep > 0) {
            float progress = pStep / (float) PRESS_QUANT_STEPS;
            gpu.dropLensShader.setFloatUniform("size", (float) w, (float) h);
            gpu.dropLensShader.setFloatUniform("offset", (float) -m, (float) -m);
            gpu.dropLensShader.setFloatUniform("cornerRadii", hh, hh, hh, hh);
            gpu.dropLensShader.setFloatUniform("refractionHeight", DROP_LENS_HEIGHT_DP * density * progress);
            gpu.dropLensShader.setFloatUniform("refractionAmount", -DROP_LENS_AMOUNT_DP * density * progress);
            gpu.dropLensShader.setFloatUniform("depthEffect", 0f);
            gpu.dropContentNode.setRenderEffect(
                    RenderEffect.createRuntimeShaderEffect(gpu.dropLensShader, "content"));
        } else {
            gpu.dropContentNode.setRenderEffect(null);
        }

        // Soft drop shadow OUTSIDE droplet: gentle floating elevation at rest, stronger on press
        if (pStep >= 0) {
            drawDropletShadow(canvas, 0.45f + 0.55f * p);
        }

        // Outer layerBlock transform: scale around droplet center, clipped to scaled Capsule
        canvas.save();
        canvas.translate(dropCenterX, barCY);
        canvas.scale(dropScaleX, dropScaleY);

        dropClipPath.reset();
        dropClipPath.addRoundRect(-hw, -hh, hw, hh, hh, hh, Path.Direction.CW);
        canvas.save();
        canvas.clipPath(dropClipPath);

        // Lensed backdrop
        canvas.save();
        canvas.translate(-hw - m, -hh - m);
        canvas.drawRenderNode(gpu.dropContentNode);
        canvas.restore();

        // Crisp clear lens surface: NO grey wash, NO blur on droplet surface.
        // Specular directional hairline rim is always present (delicate at rest, brighter on press).
        drawSpecularHighlightLocal(canvas, -hw, -hh, dropW, dropH, hh, 0.38f + 0.62f * p, gpu.dropHlShader);

        // InnerShadow(radius = 8dp*p, offsetY = radius) only while pressed
        if (pStep > 1) {
            drawDropletInnerShadow(canvas, hw, hh, p, pStep);
        }

        canvas.restore(); // clip
        canvas.restore(); // translate+scale
    }

    private static float progressFromStep(int step) {
        return step / (float) PRESS_QUANT_STEPS;
    }

    @RequiresApi(33)
    private void drawDropletShadow(Canvas canvas, float p) {
        float dropW = cellWidth();
        float dropH = dropRestH;
        float hw = dropW * 0.5f;
        float hh = dropH * 0.5f;
        int pad = Math.round(48f * density);
        int sw = Math.round(dropW) + pad * 2;
        int sh = Math.round(dropH) + pad * 2;
        gpu.shadowNode.setPosition(0, 0, sw, sh);
        RecordingCanvasScope s = new RecordingCanvasScope(gpu.shadowNode, sw, sh);
        try {
            Canvas rc = s.canvas;
            gpu.shadowFillPaint.setColor(Color.BLACK);
            gpu.shadowFillPaint.setAlpha(Math.round(255f * 0.1f * p));
            rc.drawRoundRect(pad, pad, pad + dropW, pad + dropH, hh, hh, gpu.shadowFillPaint);
        } finally {
            s.end();
        }
        float sigma = 18f * density; // soft halo matching Kyant0 Shadow(radius=24dp)
        if (gpu.lastShadowSigma != sigma) {
            gpu.shadowNode.setRenderEffect(RenderEffect.createBlurEffect(sigma, sigma, Shader.TileMode.DECAL));
            gpu.lastShadowSigma = sigma;
        }
        float offsetY = 4f * density; // Shadow offset.y = radius/6 = 4dp
        canvas.save();
        canvas.translate(dropCenterX - hw - pad, bodyCenterY() - hh - pad + offsetY);
        canvas.drawRenderNode(gpu.shadowNode);
        canvas.restore();
    }

    @RequiresApi(33)
    private void drawDropletInnerShadow(Canvas canvas, float hw, float hh, float p, int pStep) {
        // Only re-record when quantized step changes
        if (gpu.lastInnerPStep != pStep || gpu.innerNodeW != Math.round(hw * 2f)) {
            float dropW = hw * 2f;
            float dropH = hh * 2f;
            int pad = Math.round(24f * density);
            int iw = Math.round(dropW) + pad * 2;
            int ih = Math.round(dropH) + pad * 2;
            gpu.innerShadowPad = pad;
            gpu.innerNodeW = Math.round(dropW);
            gpu.innerNodeH = Math.round(dropH);
            gpu.innerShadowNode.setPosition(0, 0, iw, ih);
            RecordingCanvasScope s = new RecordingCanvasScope(gpu.innerShadowNode, iw, ih);
            try {
                Canvas rc = s.canvas;
                gpu.innerFillPaint.setColor(Color.BLACK);
                // Effective alpha = color(0.15) * shadowLayer.alpha(p)
                gpu.innerFillPaint.setAlpha(Math.round(255f * 0.15f * p));
                float rr = hh;
                float offsetY = 8f * density * p; // InnerShadow offset = (0, radius) with radius = 8dp*p
                rc.drawRoundRect(pad, pad, pad + dropW, pad + dropH, rr, rr, gpu.innerFillPaint);
                gpu.innerClearPaint.setColor(Color.BLACK);
                rc.drawRoundRect(pad, pad + offsetY, pad + dropW, pad + dropH + offsetY, rr, rr, gpu.innerClearPaint);
            } finally {
                s.end();
            }
            float sigma = Math.max(0.5f, 8f * density * p);
            gpu.innerShadowNode.setRenderEffect(RenderEffect.createBlurEffect(sigma, sigma, Shader.TileMode.DECAL));
            gpu.lastInnerPStep = pStep;
        }
        canvas.save();
        canvas.translate(-hw - gpu.innerShadowPad, -hh - gpu.innerShadowPad);
        canvas.drawRenderNode(gpu.innerShadowNode);
        canvas.restore();
    }

    @RequiresApi(33)
    private void drawSpecularHighlight(Canvas canvas, float left, float top, float w, float h, float r,
                                       float alphaScale, RuntimeShader shader) {
        drawSpecularHighlightLocal(canvas, left, top, w, h, r, alphaScale, shader);
    }

    @RequiresApi(33)
    private void drawSpecularHighlightLocal(Canvas canvas, float left, float top, float w, float h, float r,
                                            float alphaScale, RuntimeShader shader) {
        int colorA = Math.max(0, Math.min(255, Math.round(128f * alphaScale)));
        shader.setFloatUniform("size", w, h);
        shader.setFloatUniform("cornerRadii", r, r, r, r);
        shader.setFloatUniform("color", 1f, 1f, 1f, colorA / 255f);
        shader.setFloatUniform("angle", (float) (Math.PI / 4.0));
        shader.setFloatUniform("falloff", 3.5f);

        int sv = canvas.save();
        tmpRect.set(left, top, left + w, top + h);
        canvas.clipRect(tmpRect);
        gpu.hlPaint.setShader(shader);
        canvas.drawRoundRect(left, top, left + w, top + h, r, r, gpu.hlPaint);
        gpu.hlPaint.setShader(null);
        canvas.restoreToCount(sv);
    }

    @RequiresApi(33)
    private void drawSoftShadow(Canvas canvas, float left, float top, float w, float h,
                                float alpha, float offsetY, float sigma) {
        if (alpha <= 0.001f) return;
        int pad = Math.round(sigma * 2.5f) + 8;
        int sw = Math.round(w) + pad * 2;
        int sh = Math.round(h) + pad * 2;
        gpu.softShadowNode.setPosition(0, 0, sw, sh);
        RecordingCanvasScope s = new RecordingCanvasScope(gpu.softShadowNode, sw, sh);
        try {
            Canvas rc = s.canvas;
            gpu.shadowFillPaint.setColor(Color.BLACK);
            gpu.shadowFillPaint.setAlpha(Math.round(255f * clamp(alpha, 0f, 1f)));
            float r = h * 0.5f;
            rc.drawRoundRect(pad, pad, pad + w, pad + h, r, r, gpu.shadowFillPaint);
        } finally {
            s.end();
        }
        if (Math.abs(gpu.lastSoftShadowSigma - sigma) > 0.01f) {
            gpu.softShadowNode.setRenderEffect(RenderEffect.createBlurEffect(sigma, sigma, Shader.TileMode.DECAL));
            gpu.lastSoftShadowSigma = sigma;
        }
        canvas.save();
        canvas.translate(left - pad, top - pad + offsetY);
        canvas.drawRenderNode(gpu.softShadowNode);
        canvas.restore();
    }

    // ------------------------------------------------------------------
    // Background capture helpers (public View.draw into RenderNode — no reflection)
    // ------------------------------------------------------------------

    private void drawPageBackdrop(Canvas rc, float screenLeft, float screenTop, int w, int h) {
        rc.drawColor(ContextCompat.getColor(context, R.color.bg));
        ViewGroup parent = backdropParent();
        if (parent == null) return;
        int selfIndex = parent.indexOfChild(this);
        int limit = selfIndex >= 0 ? selfIndex : parent.getChildCount();
        for (int i = 0; i < limit; i++) {
            View child = parent.getChildAt(i);
            if (child == null || child.getVisibility() != VISIBLE || child.getAlpha() <= 0.01f) continue;
            if (child.getWidth() <= 0 || child.getHeight() <= 0) continue;
            child.getLocationOnScreen(childScreenLoc);
            float dx = childScreenLoc[0] - screenLeft;
            float dy = childScreenLoc[1] - screenTop;
            if (dx >= w || dy >= h || dx + child.getWidth() <= 0 || dy + child.getHeight() <= 0) continue;
            int sv = rc.save();
            rc.translate(dx, dy);
            child.draw(rc);
            rc.restoreToCount(sv);
        }
    }

    @Nullable
    private ViewGroup backdropParent() {
        ViewParent p = getParent();
        if (p instanceof ViewGroup) return (ViewGroup) p;
        View root = getRootView();
        return root instanceof ViewGroup ? (ViewGroup) root : null;
    }

    @RequiresApi(29)
    private static final class RecordingCanvasScope {
        final RenderNode node;
        final android.graphics.RecordingCanvas canvas;
        final int saveCountAtBegin;

        RecordingCanvasScope(RenderNode node, int w, int h) {
            this.node = node;
            this.canvas = node.beginRecording(w, h);
            this.saveCountAtBegin = canvas.getSaveCount();
        }

        void end() {
            while (canvas.getSaveCount() > saveCountAtBegin) {
                canvas.restore();
            }
            node.endRecording();
        }
    }

    // ------------------------------------------------------------------
    // GPU holder — lazy loaded ONLY on API 33+ (safe class verification on API 26..32)
    // ------------------------------------------------------------------

    @RequiresApi(33)
    private static final class GpuRenderer {
        final float density;

        boolean night = false;
        boolean pageRawValid = false;
        boolean tabsLayerValid = false;
        boolean tintColorsDirty = true;

        int viewW = -1, viewH = -1;
        int barLInt = 0;
        float barL = 0f, barT = 0f, barW = 0f, barH = 0f;
        float nodeOriginX = 0f, nodeOriginY = 0f;
        int pageW = 0, pageH = 0;
        int barPad = 0, barGlassW = 0, barGlassH = 0;
        int tabsViewW = -1, tabsViewH = -1;

        final RenderNode pageRawNode = new RenderNode("shiyinPageRaw");
        final RenderNode pageSoftNode = new RenderNode("shiyinPageSoft");
        final RenderNode barGlassNode = new RenderNode("shiyinBarGlass");
        final RenderNode iconTintNode = new RenderNode("shiyinIconTint");
        final RenderNode labelTintNode = new RenderNode("shiyinLabelTint");
        final RenderNode tabsLayerNode = new RenderNode("shiyinTabsLayer");
        final RenderNode dropContentNode = new RenderNode("shiyinDropLens");
        final RenderNode shadowNode = new RenderNode("shiyinDropShadow");
        final RenderNode innerShadowNode = new RenderNode("shiyinInnerShadow");
        final RenderNode softShadowNode = new RenderNode("shiyinSoftShadow");

        final RuntimeShader barLensShader = new RuntimeShader(LENS_SHADER);
        final RuntimeShader dropLensShader = new RuntimeShader(LENS_SHADER);
        final RuntimeShader barHlShader = new RuntimeShader(HIGHLIGHT_SHADER);
        final RuntimeShader dropHlShader = new RuntimeShader(HIGHLIGHT_SHADER);
        final RuntimeShader bloomShader = new RuntimeShader(INTERACTIVE_SHADER);

        final RenderEffect barBlurVibrancyEffect;
        RenderEffect iconTintEffect;
        RenderEffect labelTintEffect;

        final Paint bloomPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        final Paint hlPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        final Paint dropTintPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        final Paint shadowFillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        final Paint innerFillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        final Paint innerClearPaint = new Paint(Paint.ANTI_ALIAS_FLAG);

        float lastShadowSigma = -1f;
        float lastSoftShadowSigma = -1f;
        int lastInnerPStep = -1;
        int innerNodeW = -1, innerNodeH = -1, innerShadowPad = 0;

        GpuRenderer(float density) {
            this.density = density;

            ColorMatrix cm = colorControlsMatrix(0f, 1f, VIBRANCY_SATURATION);
            RenderEffect vibrancyEffect = RenderEffect.createColorFilterEffect(new ColorMatrixColorFilter(cm));
            float blurPx = 8f * density;
            barBlurVibrancyEffect = RenderEffect.createBlurEffect(blurPx, blurPx, vibrancyEffect, Shader.TileMode.CLAMP);

            hlPaint.setStyle(Paint.Style.STROKE);
            hlPaint.setStrokeWidth(Math.max(2f, (float) Math.ceil(0.5f * density) * 2f));
            try {
                hlPaint.setBlendMode(android.graphics.BlendMode.SRC_OVER);
            } catch (Throwable ignored) {
            }

            innerClearPaint.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.CLEAR));
        }

        void updateTintColors(int iconAccent, int labelAccent) {
            iconTintEffect = RenderEffect.createColorFilterEffect(
                    new ColorMatrixColorFilter(srcInTintMatrix(iconAccent)));
            labelTintEffect = RenderEffect.createColorFilterEffect(
                    new ColorMatrixColorFilter(srcInTintMatrix(labelAccent)));
            tintColorsDirty = false;
        }

        private static ColorMatrix srcInTintMatrix(int color) {
            float r = Color.red(color);
            float g = Color.green(color);
            float b = Color.blue(color);
            float a = Color.alpha(color) / 255f;
            // Unpremultiplied ColorMatrix -> premultiplied SRC_IN: RGB forced to color, alpha unchanged
            float[] m = {
                    0, 0, 0, 0, r,
                    0, 0, 0, 0, g,
                    0, 0, 0, 0, b,
                    0, 0, 0, a, 0
            };
            return new ColorMatrix(m);
        }

        private static ColorMatrix colorControlsMatrix(float brightness, float contrast, float saturation) {
            float invSat = 1f - saturation;
            float r = 0.213f * invSat;
            float g = 0.715f * invSat;
            float b = 0.072f * invSat;
            float c = contrast;
            float t = (0.5f - c * 0.5f + brightness) * 255f;
            float s = saturation;
            float cr = c * r, cg = c * g, cb = c * b, cs = c * s;
            return new ColorMatrix(new float[]{
                    cr + cs, cg, cb, 0, t,
                    cr, cg + cs, cb, 0, t,
                    cr, cg, cb + cs, 0, t,
                    0, 0, 0, 1, 0
            });
        }
    }

    // ------------------------------------------------------------------
    // AGSL shaders (Kyant0 Apache-2.0 non-dispersion lens + highlight + soft interactive light)
    // ------------------------------------------------------------------

    private static final String SDF_SNIPPET =
            "float radiusAt(float2 coord, float4 radii) {\n" +
            "    if (coord.x >= 0.0) {\n" +
            "        if (coord.y <= 0.0) return radii.y; else return radii.z;\n" +
            "    } else {\n" +
            "        if (coord.y <= 0.0) return radii.x; else return radii.w;\n" +
            "    }\n" +
            "}\n" +
            "float sdRoundedRect(float2 coord, float2 halfSize, float radius) {\n" +
            "    float2 cornerCoord = abs(coord) - (halfSize - float2(radius));\n" +
            "    float outside = length(max(cornerCoord, 0.0)) - radius;\n" +
            "    float inside = min(max(cornerCoord.x, cornerCoord.y), 0.0);\n" +
            "    return outside + inside;\n" +
            "}\n" +
            "float2 gradSdRoundedRect(float2 coord, float2 halfSize, float radius) {\n" +
            "    float2 cornerCoord = abs(coord) - (halfSize - float2(radius));\n" +
            "    if (cornerCoord.x >= 0.0 || cornerCoord.y >= 0.0) {\n" +
            "        return sign(coord) * normalize(max(cornerCoord, 0.0));\n" +
            "    } else {\n" +
            "        float gradX = step(cornerCoord.y, cornerCoord.x);\n" +
            "        return sign(coord) * float2(gradX, 1.0 - gradX);\n" +
            "    }\n" +
            "}\n";

    // Exact Kyant0 RoundedRectRefractionShaderString (refractionAmount uniform is negative).
    private static final String LENS_SHADER =
            "uniform shader content;\n" +
            "uniform float2 size;\n" +
            "uniform float2 offset;\n" +
            "uniform float4 cornerRadii;\n" +
            "uniform float refractionHeight;\n" +
            "uniform float refractionAmount;\n" +
            "uniform float depthEffect;\n" +
            SDF_SNIPPET +
            "float circleMap(float x) {\n" +
            "    return 1.0 - sqrt(max(0.0, 1.0 - x * x));\n" +
            "}\n" +
            "half4 main(float2 coord) {\n" +
            "    float2 halfSize = size * 0.5;\n" +
            "    float2 centeredCoord = (coord + offset) - halfSize;\n" +
            "    float radius = radiusAt(centeredCoord, cornerRadii);\n" +
            "    float sd = sdRoundedRect(centeredCoord, halfSize, radius);\n" +
            "    if (-sd >= refractionHeight || refractionHeight <= 0.001) {\n" +
            "        return content.eval(coord);\n" +
            "    }\n" +
            "    sd = min(sd, 0.0);\n" +
            "    float d = circleMap(clamp(1.0 - -sd / refractionHeight, 0.0, 1.0)) * refractionAmount;\n" +
            "    float gradRadius = min(radius * 1.5, min(halfSize.x, halfSize.y));\n" +
            "    float2 rawGrad = gradSdRoundedRect(centeredCoord, halfSize, gradRadius);\n" +
            "    float2 grad = length(rawGrad) > 0.0001 ? normalize(rawGrad) : float2(0.0, 1.0);\n" +
            "    float2 refractedCoord = coord + d * grad;\n" +
            "    return content.eval(refractedCoord);\n" +
            "}\n";

    // Kyant0 DefaultHighlightShaderString
    private static final String HIGHLIGHT_SHADER =
            "uniform float2 size;\n" +
            "uniform float4 cornerRadii;\n" +
            "uniform float4 color;\n" +
            "uniform float angle;\n" +
            "uniform float falloff;\n" +
            SDF_SNIPPET +
            "half4 main(float2 coord) {\n" +
            "    float2 halfSize = size * 0.5;\n" +
            "    float2 centeredCoord = coord - halfSize;\n" +
            "    float radius = radiusAt(centeredCoord, cornerRadii);\n" +
            "    float gradRadius = min(radius * 1.5, min(halfSize.x, halfSize.y));\n" +
            "    float2 grad = gradSdRoundedRect(centeredCoord, halfSize, gradRadius);\n" +
            "    float2 normal = float2(cos(angle), sin(angle));\n" +
            "    float d = dot(grad, normal);\n" +
            "    float intensity = pow(abs(d), falloff);\n" +
            "    half4 premul = half4(color.rgb * color.a, color.a);\n" +
            "    return premul * intensity;\n" +
            "}\n";

    private static final String INTERACTIVE_SHADER =
            "uniform float2 size;\n" +
            "uniform float radius;\n" +
            "uniform float2 position;\n" +
            "uniform float4 color;\n" +
            "half4 main(float2 coord) {\n" +
            "    float dist = distance(coord, position);\n" +
            "    float intensity = 1.0 - smoothstep(radius * 0.5, max(radius, radius * 0.5 + 0.001), dist);\n" +
            "    half4 premul = half4(color.rgb * color.a, color.a);\n" +
            "    return premul * intensity;\n" +
            "}\n";

    // ------------------------------------------------------------------
    // Exact closed-form damped harmonic oscillator spring (stable for any real dt)
    // ------------------------------------------------------------------

    private static final class Spring {
        private final float dampingRatio;
        private final float stiffness;
        private final float valueThreshold;
        private final float velocityThreshold;
        private float value;
        private float target;
        private float velocity;
        private boolean running;

        Spring(float dampingRatio, float stiffness, float valueThreshold, float velocityThreshold, float initial) {
            this.dampingRatio = dampingRatio;
            this.stiffness = stiffness;
            this.valueThreshold = valueThreshold;
            this.velocityThreshold = velocityThreshold;
            this.value = initial;
            this.target = initial;
        }

        float value() {
            return value;
        }

        float target() {
            return target;
        }

        boolean isRunning() {
            return running;
        }

        void animateTo(float targetValue) {
            if (this.target != targetValue) {
                this.target = targetValue;
                this.running = true;
            }
        }

        void snapTo(float v) {
            this.value = v;
            this.target = v;
            this.velocity = 0f;
            this.running = false;
        }

        boolean update(float dt) {
            if (!running) return false;
            if (dt <= 0f) return true;
            float k = stiffness;
            float w0 = (float) Math.sqrt(k);
            float a = dampingRatio * w0;
            float x0 = value - target;
            float v0 = velocity;

            if (dampingRatio < 0.9999f) {
                float wd = w0 * (float) Math.sqrt(1.0 - dampingRatio * dampingRatio);
                double e = Math.exp(-a * dt);
                double c = Math.cos(wd * dt);
                double s = Math.sin(wd * dt);
                double bCoef = (v0 + a * x0) / wd;
                value = (float) (target + e * (x0 * c + bCoef * s));
                velocity = (float) (e * (v0 * c - ((a * v0 + k * x0) / wd) * s));
            } else if (dampingRatio <= 1.0001f) {
                double e = Math.exp(-a * dt);
                double tmp = v0 + a * x0;
                value = (float) (target + e * (x0 + tmp * dt));
                velocity = (float) (e * (v0 - a * tmp * dt));
            } else {
                float s = w0 * (float) Math.sqrt(dampingRatio * dampingRatio - 1.0);
                double r1 = -a - s;
                double r2 = -a + s;
                double e1 = Math.exp(r1 * dt);
                double e2 = Math.exp(r2 * dt);
                double c1 = (v0 - r2 * x0) / (r1 - r2);
                double c2 = x0 - c1;
                value = (float) (target + c1 * e1 + c2 * e2);
                velocity = (float) (c1 * r1 * e1 + c2 * r2 * e2);
            }

            if (Math.abs(value - target) < valueThreshold && Math.abs(velocity) < velocityThreshold) {
                value = target;
                velocity = 0f;
                running = false;
            }
            return running;
        }
    }
}
