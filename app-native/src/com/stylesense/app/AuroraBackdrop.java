package com.stylesense.app;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import android.view.View;

/** Layered grayscale light fields behind the translucent glass surfaces. */
final class AuroraBackdrop extends View {
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final int baseColor;
    private final int[] colors;
    private final float[] x = {0.17f, 0.79f, 0.58f, 0.10f, 0.91f};
    private final float[] y = {0.18f, 0.17f, 0.75f, 0.84f, 0.56f};
    private final float[] phase = {0.1f, 1.8f, 3.3f, 4.6f, 5.4f};
    private final float[] stops = {0f, 0.22f, 0.54f, 0.82f, 1f};
    private final long startedAt = System.currentTimeMillis();
    private final boolean light;

    AuroraBackdrop(Context context, boolean light) {
        super(context);
        this.light = light;
        setLayerType(View.LAYER_TYPE_HARDWARE, null);
        if (light) {
            baseColor = 0xFFF3F3F3;
            colors = new int[]{
                    Color.rgb(144, 144, 144), Color.rgb(180, 180, 180),
                    Color.rgb(120, 120, 120), Color.rgb(205, 205, 205),
                    Color.rgb(158, 158, 158)
            };
        } else {
            baseColor = 0xFF070707;
            // Slightly brighter neutral grays so the fields read clearly on the black canvas.
            colors = new int[]{
                    Color.rgb(94, 94, 94), Color.rgb(132, 132, 132),
                    Color.rgb(74, 74, 74), Color.rgb(164, 164, 164),
                    Color.rgb(116, 116, 116)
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
        float span = Math.max(width, height) * 0.48f;
        int coreAlpha = light ? 38 : 76;
        int midAlpha = light ? 20 : 42;
        int edgeAlpha = light ? 8 : 18;
        int detailAlpha = light ? 18 : 36;

        for (int i = 0; i < colors.length; i++) {
            float wobbleX = 0.095f * (float) Math.sin(time * (0.19f + i * 0.013f) + phase[i]);
            float wobbleY = 0.105f * (float) Math.cos(time * (0.16f + i * 0.017f) + phase[i] * 1.27f);
            float cx = (x[i] + wobbleX) * width;
            float cy = (y[i] + wobbleY) * height;
            float radius = span * (0.88f + (i % 3) * 0.08f);
            int color = colors[i];

            // Multi-stop fields keep soft edges; offset inner highlights add tonal detail
            // without turning the grayscale spots into hard-edged shapes.
            drawLayer(canvas, cx, cy, radius, color,
                    coreAlpha, midAlpha, edgeAlpha);

            float detailX = cx + (float) Math.cos(phase[i] * 1.3f) * radius * 0.14f;
            float detailY = cy + (float) Math.sin(phase[i] * 1.1f) * radius * 0.11f;
            drawLayer(canvas, detailX, detailY, radius * 0.38f, liftGray(color, light ? 16 : 24),
                    detailAlpha, detailAlpha / 2, 0);
        }

        paint.setShader(null);
        if (isShown()) postInvalidateDelayed(55L);
    }

    private void drawLayer(Canvas canvas, float cx, float cy, float radius, int color,
                           int coreAlpha, int midAlpha, int edgeAlpha) {
        int red = Color.red(color);
        int green = Color.green(color);
        int blue = Color.blue(color);
        int[] gradient = new int[]{
                Color.argb(coreAlpha, red, green, blue),
                Color.argb(Math.max(midAlpha, coreAlpha * 2 / 3), red, green, blue),
                Color.argb(midAlpha, red, green, blue),
                Color.argb(edgeAlpha, red, green, blue),
                Color.argb(0, red, green, blue)
        };
        paint.setShader(new RadialGradient(cx, cy, radius, gradient, stops, Shader.TileMode.CLAMP));
        canvas.drawCircle(cx, cy, radius, paint);
        paint.setShader(null);
    }

    private int liftGray(int color, int amount) {
        int value = Math.min(255, Color.red(color) + amount);
        return Color.rgb(value, value, value);
    }
}
