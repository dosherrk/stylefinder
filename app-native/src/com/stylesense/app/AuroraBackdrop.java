package com.stylesense.app;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import android.view.View;

/** Soft animated color fields behind the translucent glass surfaces. */
final class AuroraBackdrop extends View {
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final int baseColor;
    private final int[] colors;
    private final float[] x = {0.17f, 0.79f, 0.58f, 0.10f, 0.91f};
    private final float[] y = {0.18f, 0.17f, 0.75f, 0.84f, 0.56f};
    private final float[] phase = {0.1f, 1.8f, 3.3f, 4.6f, 5.4f};
    private final long startedAt = System.currentTimeMillis();
    private final boolean light;

    AuroraBackdrop(Context context, boolean light) {
        super(context);
        this.light = light;
        setLayerType(View.LAYER_TYPE_HARDWARE, null);
        if (light) {
            baseColor = 0xFFF0F2F9;
            colors = new int[]{
                    Color.rgb(238, 96, 174), Color.rgb(130, 104, 232),
                    Color.rgb(32, 177, 213), Color.rgb(151, 194, 105),
                    Color.rgb(247, 159, 104)
            };
        } else {
            baseColor = 0xFF090816;
            colors = new int[]{
                    Color.rgb(250, 68, 164), Color.rgb(124, 93, 255),
                    Color.rgb(0, 196, 226), Color.rgb(91, 205, 150),
                    Color.rgb(255, 158, 102)
            };
        }
        setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
    }

    @Override protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        int width = getWidth();
        int height = getHeight();
        canvas.drawColor(baseColor);
        if (width <= 0 || height <= 0) return;

        float time = (System.currentTimeMillis() - startedAt) / 1000f;
        float span = Math.max(width, height) * 0.57f;
        int coreAlpha = light ? 86 : 112;
        int midAlpha = light ? 42 : 64;
        float[] positions = {0f, 0.42f, 1f};
        for (int i = 0; i < colors.length; i++) {
            float wobbleX = 0.095f * (float) Math.sin(time * (0.19f + i * 0.013f) + phase[i]);
            float wobbleY = 0.105f * (float) Math.cos(time * (0.16f + i * 0.017f) + phase[i] * 1.27f);
            float cx = (x[i] + wobbleX) * width;
            float cy = (y[i] + wobbleY) * height;
            int color = colors[i];
            int[] gradient = new int[]{
                    Color.argb(coreAlpha, Color.red(color), Color.green(color), Color.blue(color)),
                    Color.argb(midAlpha, Color.red(color), Color.green(color), Color.blue(color)),
                    Color.argb(0, Color.red(color), Color.green(color), Color.blue(color))
            };
            paint.setShader(new RadialGradient(cx, cy, span, gradient, positions, Shader.TileMode.CLAMP));
            canvas.drawCircle(cx, cy, span, paint);
        }
        paint.setShader(null);
        if (isShown()) postInvalidateDelayed(42L);
    }
}
