package com.shiyin.audio.ui;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.util.AttributeSet;
import android.view.View;

import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;

import com.shiyin.audio.R;

/**
 * 1.0.4: the black vinyl record shown in "唱片" style on the player page.
 * The circular cover art is layered on top of it by the player layout; the whole container is
 * rotated by an ObjectAnimator in PlayerActivity.
 */
public class VinylDiscView extends View {
    private final Paint discPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint groovePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint sheenPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint rimPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint labelHaloPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF oval = new RectF();

    public VinylDiscView(Context context) {
        this(context, null);
    }

    public VinylDiscView(Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
        groovePaint.setStyle(Paint.Style.STROKE);
        groovePaint.setColor(0x14FFFFFF);
        sheenPaint.setStyle(Paint.Style.STROKE);
        sheenPaint.setStrokeCap(Paint.Cap.ROUND);
        rimPaint.setStyle(Paint.Style.STROKE);
        labelHaloPaint.setStyle(Paint.Style.STROKE);
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        float w = getWidth();
        float h = getHeight();
        float d = getResources().getDisplayMetrics().density;
        if (w <= 0 || h <= 0) return;
        float cx = w / 2f;
        float cy = h / 2f;
        float r = Math.min(w, h) / 2f - 2f * d;
        if (r <= 0) return;

        // Soft drop halo under the record (no shadow layer: on a rotating hardware layer it
        // leaves a visible rectangular edge around the disc).
        discPaint.setShader(null);
        discPaint.setColor(0x14000000);
        canvas.drawCircle(cx, cy + 2f * d, r + 2f * d, discPaint);

        // Black vinyl body with a subtle off-centre light falloff.
        discPaint.setShader(new RadialGradient(cx - r * 0.28f, cy - r * 0.32f, r * 1.55f,
                new int[]{0xFF3A3B44, 0xFF1B1C22, 0xFF0B0B10},
                new float[]{0f, 0.55f, 1f}, Shader.TileMode.CLAMP));
        discPaint.setAlpha(255); // shader 会乘以 paint 的 alpha，必须复位，否则胶体只有 20% 不透明
        canvas.drawCircle(cx, cy, r, discPaint);
        discPaint.setShader(null);

        // Concentric grooves.
        groovePaint.setStrokeWidth(0.8f * d);
        for (int i = 0; i < 12; i++) {
            float gr = r * (0.56f + i * 0.034f);
            if (gr >= r * 0.98f) break;
            groovePaint.setColor(i % 2 == 0 ? 0x16FFFFFF : 0x0DFFFFFF);
            canvas.drawCircle(cx, cy, gr, groovePaint);
        }

        // Wide, soft specular arcs: top-left key light and a faint counter-light on the right.
        oval.set(cx - r * 0.93f, cy - r * 0.93f, cx + r * 0.93f, cy + r * 0.93f);
        sheenPaint.setStrokeWidth(r * 0.16f);
        sheenPaint.setColor(0x16FFFFFF);
        canvas.drawArc(oval, 196f, 46f, false, sheenPaint);
        sheenPaint.setColor(0x0AFFFFFF);
        canvas.drawArc(oval, 28f, 34f, false, sheenPaint);

        // Thin highlight ring around the centre label area (cover sits on top of it).
        labelHaloPaint.setStrokeWidth(1.4f * d);
        labelHaloPaint.setColor(0x33FFFFFF);
        canvas.drawCircle(cx, cy, r * 0.545f, labelHaloPaint);
        labelHaloPaint.setColor(0x14FFFFFF);
        labelHaloPaint.setStrokeWidth(5f * d);
        canvas.drawCircle(cx, cy, r * 0.50f, labelHaloPaint);

        // Outer edge: hairline + accent-tinted refraction band.
        rimPaint.setStrokeWidth(1.2f * d);
        rimPaint.setColor(0x44FFFFFF);
        canvas.drawCircle(cx, cy, r - 0.8f * d, rimPaint);
        rimPaint.setStrokeWidth(3f * d);
        rimPaint.setColor(0x40FF7A45);
        oval.set(cx - r + 1.5f * d, cy - r + 1.5f * d, cx + r - 1.5f * d, cy + r - 1.5f * d);
        canvas.drawArc(oval, 140f, 80f, false, rimPaint);
        rimPaint.setColor(0x26FFB37A);
        canvas.drawArc(oval, 310f, 50f, false, rimPaint);

        // Tiny spindle highlight just outside the cover edge.
        Paint spindle = new Paint(Paint.ANTI_ALIAS_FLAG);
        spindle.setColor(Color.WHITE);
        spindle.setAlpha(40);
        canvas.drawCircle(cx, cy, 2.2f * d, spindle);
    }
}