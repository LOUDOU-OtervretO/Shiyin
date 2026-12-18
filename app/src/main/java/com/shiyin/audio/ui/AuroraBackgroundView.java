package com.shiyin.audio.ui;

import android.content.Context;
import android.content.res.Configuration;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import android.util.AttributeSet;
import android.view.View;

import androidx.annotation.Nullable;
import androidx.core.graphics.ColorUtils;

import com.shiyin.audio.R;

/**
 * Full-bleed canvas with three soft aurora glows. It stays theme aware so the liquid-glass
 * surfaces layered on top always have something to refract: cold colour fields in dark mode,
 * a barely-there pastel wash in light mode.
 */
public class AuroraBackgroundView extends View {
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private int w = 1;
    private int h = 1;

    public AuroraBackgroundView(Context context) {
        this(context, null);
    }

    public AuroraBackgroundView(Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
        paint.setAntiAlias(true);
    }

    @Override
    protected void onSizeChanged(int width, int height, int oldw, int oldh) {
        super.onSizeChanged(width, height, oldw, oldh);
        w = Math.max(1, width);
        h = Math.max(1, height);
    }

    private boolean isNight() {
        return (getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK)
                == Configuration.UI_MODE_NIGHT_YES;
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        Context context = getContext();
        boolean night = isNight();

        canvas.drawColor(context.getColor(R.color.bg));

        int pink = context.getColor(R.color.aurora_pink);
        int violet = context.getColor(R.color.aurora_violet);
        int blue = context.getColor(R.color.aurora_blue);

        int topAlpha = night ? 132 : 92;
        int midAlpha = night ? 48 : 34;
        int violetTop = night ? 124 : 78;
        int blueTop = night ? 46 : 30;

        // Coral glow, top-left
        drawGlow(canvas, w * 0.02f, h * 0.02f, w * 0.86f, pink, topAlpha, midAlpha);

        // Violet glow, top-right
        drawGlow(canvas, w * 1.02f, h * 0.10f, w * 0.80f, violet, violetTop, midAlpha);

        // Blue sheen, lower-middle
        drawGlow(canvas, w * 0.56f, h * 1.02f, w * 0.84f, blue, blueTop, Math.max(8, midAlpha / 2));

        // Faint top light so the glass edges have contrast even on a flat background
        drawGlow(canvas, w * 0.5f, -h * 0.12f, w * 0.9f, night ? pink : 0xFFFFFF,
                night ? 26 : 90, 0);

        paint.setShader(null);
    }

    private void drawGlow(Canvas canvas, float cx, float cy, float radius, int color, int alpha, int midAlpha) {
        int[] colors = new int[]{
                ColorUtils.setAlphaComponent(color, Math.min(255, alpha)),
                ColorUtils.setAlphaComponent(color, Math.min(255, midAlpha)),
                ColorUtils.setAlphaComponent(color, 0)
        };
        paint.setShader(new RadialGradient(cx, cy, Math.max(1f, radius), colors,
                new float[]{0f, 0.48f, 1f}, Shader.TileMode.CLAMP));
        canvas.drawCircle(cx, cy, Math.max(1f, radius), paint);
    }
}
