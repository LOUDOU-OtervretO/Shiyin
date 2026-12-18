package com.shiyin.audio.ui;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.util.AttributeSet;
import android.view.View;
import android.view.animation.LinearInterpolator;

import androidx.annotation.Nullable;

/** Three animated mini equalizer bars shown beside the currently playing track. */
public class EqualizerView extends View {
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rect = new RectF();
    private boolean playing = false;
    private float phase = 0f;
    private ValueAnimator animator;

    public EqualizerView(Context context) {
        this(context, null);
    }

    public EqualizerView(Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
        paint.setColor(getContext().getColor(com.shiyin.audio.R.color.accent));
    }

    public void setBarColor(int color) {
        paint.setColor(color);
        invalidate();
    }

    public void setPlaying(boolean value) {
        if (playing == value) return;
        playing = value;
        if (playing) {
            startAnim();
        } else {
            stopAnim();
            phase = 0f;
            invalidate();
        }
    }

    private void startAnim() {
        if (animator == null) {
            animator = ValueAnimator.ofFloat(0f, (float) (Math.PI * 2));
            animator.setDuration(820);
            animator.setRepeatCount(ValueAnimator.INFINITE);
            animator.setInterpolator(new LinearInterpolator());
            animator.addUpdateListener(a -> {
                phase = (float) a.getAnimatedValue();
                invalidate();
            });
        }
        if (!animator.isStarted()) animator.start();
    }

    private void stopAnim() {
        if (animator != null) animator.cancel();
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        if (playing) startAnim();
    }

    @Override
    protected void onDetachedFromWindow() {
        stopAnim();
        super.onDetachedFromWindow();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        float w = getWidth();
        float h = getHeight();
        if (w <= 0 || h <= 0) return;
        float gap = w * 0.14f;
        float barW = (w - gap * 2f) / 3f;
        for (int i = 0; i < 3; i++) {
            float factor;
            if (playing) {
                factor = 0.28f + 0.72f * Math.abs((float) Math.sin(phase + i * 1.15f));
            } else {
                factor = 0.38f + 0.12f * i;
            }
            float barH = Math.max(barW * 0.6f, h * factor);
            float left = i * (barW + gap);
            rect.set(left, h - barH, left + barW, h);
            canvas.drawRoundRect(rect, barW, barW, paint);
        }
    }
}
