package com.stylesense.app;

import android.graphics.drawable.GradientDrawable;
import android.view.View;

/** Мягкая тень-разделитель без библиотек: рисуем тень вручную средствами View. */
final class BlurShadow {

    private BlurShadow() {}

    static void apply(View v) {
        v.setElevation(12f);
        GradientDrawable top = new GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{0x22000000, 0x00000000});
        // фон оставляем как есть, добавляем тонкую верхнюю линию
        v.setBackground(new GradientDrawable() {{
            setColor(0xFF0C0C11);
            setStroke(1, 0xFF1A1A22);
        }});
    }
}
