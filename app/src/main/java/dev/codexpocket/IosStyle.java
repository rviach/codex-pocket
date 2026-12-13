package dev.codexpocket;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.view.Gravity;
import android.widget.TextView;

final class IosStyle {
    static int BACKGROUND = 0xff000000;
    static int SURFACE = 0xff1c1c1e;
    static int ELEVATED = 0xff2c2c2e;
    static int SEPARATOR = 0xff38383a;
    static int TEXT = 0xfff5f5f7;
    static int SECONDARY = 0xffaeb0b8;
    static int BLUE = 0xff409cff;
    static int BUBBLE = 0xff0054bc;
    static int RIPPLE = 0x32ffffff;
    static int HANDLE = 0xff64646a;
    static boolean DARK = true;

    static int[] snapshot() {
        return new int[]{BACKGROUND, SURFACE, ELEVATED, SEPARATOR, TEXT, SECONDARY,
            BLUE, BUBBLE, RIPPLE, HANDLE};
    }

    static void useDarkPalette(boolean dark) {
        DARK = dark;
        if (dark) {
            BACKGROUND = 0xff000000;
            SURFACE = 0xff1c1c1e;
            ELEVATED = 0xff2c2c2e;
            SEPARATOR = 0xff38383a;
            TEXT = 0xfff5f5f7;
            SECONDARY = 0xffaeb0b8;
            BLUE = 0xff409cff;
            BUBBLE = 0xff0054bc;
            RIPPLE = 0x32ffffff;
            HANDLE = 0xff64646a;
        } else {
            BACKGROUND = 0xfff5f6f8;
            SURFACE = 0xffffffff;
            ELEVATED = 0xffe9ebef;
            SEPARATOR = 0xffd7d9df;
            TEXT = 0xff17181b;
            SECONDARY = 0xff656972;
            BLUE = 0xff1769d2;
            BUBBLE = 0xff1769d2;
            RIPPLE = 0x18000000;
            HANDLE = 0xffb8bbc2;
        }
    }

    private IosStyle() {}

    static int dp(Context context, int value) {
        return Math.round(value * context.getResources().getDisplayMetrics().density);
    }

    static GradientDrawable panel(Context context, int color, int radius) {
        GradientDrawable shape = new PaletteShape(color);
        shape.setCornerRadius(dp(context, radius));
        return shape;
    }

    static final class PaletteShape extends GradientDrawable {
        private int fillColor;
        private int strokeColor;
        private int strokeWidth;

        PaletteShape(int color) {
            fillColor = color;
            setColor(color);
        }

        void setPaletteStroke(int width, int color) {
            strokeWidth = width;
            strokeColor = color;
            super.setStroke(width, color);
        }

        void recolor(int[] oldPalette, int[] newPalette) {
            fillColor = remap(fillColor, oldPalette, newPalette);
            setColor(fillColor);
            if (strokeWidth > 0) {
                strokeColor = remap(strokeColor, oldPalette, newPalette);
                super.setStroke(strokeWidth, strokeColor);
            }
        }

        private int remap(int color, int[] oldPalette, int[] newPalette) {
            for (int index = 0; index < oldPalette.length; index++) {
                if (color == oldPalette[index]) return newPalette[index];
            }
            return color;
        }
    }

    static RippleDrawable tap(Context context, int color, int radius) {
        return new RippleDrawable(ColorStateList.valueOf(RIPPLE),
            panel(context, color, radius), panel(context, 0xffffffff, radius));
    }

    static TextView text(Context context, CharSequence value, int size, int color, boolean semibold) {
        TextView view = new TextView(context);
        view.setText(value);
        view.setTextSize(size);
        view.setTextColor(color);
        view.setTypeface(Typeface.create(semibold ? "sans-serif-medium" : "sans-serif", Typeface.NORMAL));
        view.setIncludeFontPadding(false);
        return view;
    }

    static TextView action(Context context, String label, String description, int color, Runnable click) {
        TextView text = text(context, label, 15, color, true);
        text.setGravity(Gravity.CENTER);
        text.setPadding(dp(context, 10), 0, dp(context, 10), 0);
        text.setBackground(tap(context, 0x00000000, 12));
        text.setContentDescription(description);
        text.setOnClickListener(v -> click.run());
        text.setFocusable(true);
        return text;
    }
}
