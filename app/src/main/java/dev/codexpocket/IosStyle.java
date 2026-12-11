package dev.codexpocket;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.view.Gravity;
import android.widget.TextView;

final class IosStyle {
    static final int BACKGROUND = 0xff000000;
    static final int SURFACE = 0xff1c1c1e;
    static final int ELEVATED = 0xff2c2c2e;
    static final int SEPARATOR = 0xff38383a;
    static final int TEXT = 0xfff5f5f7;
    static final int SECONDARY = 0xffaeb0b8;
    static final int BLUE = 0xff409cff;
    static final int BUBBLE = 0xff0054bc;

    private IosStyle() {}

    static int dp(Context context, int value) {
        return Math.round(value * context.getResources().getDisplayMetrics().density);
    }

    static GradientDrawable panel(Context context, int color, int radius) {
        GradientDrawable shape = new GradientDrawable();
        shape.setColor(color);
        shape.setCornerRadius(dp(context, radius));
        return shape;
    }

    static RippleDrawable tap(Context context, int color, int radius) {
        return new RippleDrawable(ColorStateList.valueOf(0x32ffffff),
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
