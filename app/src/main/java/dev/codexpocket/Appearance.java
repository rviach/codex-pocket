package dev.codexpocket;

import android.app.Activity;
import android.content.res.ColorStateList;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.RippleDrawable;
import android.graphics.drawable.ColorDrawable;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.style.BackgroundColorSpan;
import android.text.style.ForegroundColorSpan;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.ProgressBar;
import android.widget.TextView;

final class Appearance {
    private Appearance() {}

    static boolean isDark(Activity activity, String mode) {
        if ("dark".equals(mode)) return true;
        if ("light".equals(mode)) return false;
        return (activity.getResources().getConfiguration().uiMode
            & android.content.res.Configuration.UI_MODE_NIGHT_MASK)
            == android.content.res.Configuration.UI_MODE_NIGHT_YES;
    }

    static void applyWindow(Activity activity, int background, boolean dark) {
        activity.getWindow().setStatusBarColor(background);
        activity.getWindow().setNavigationBarColor(background);
        View decor = activity.getWindow().getDecorView();
        int flags = decor.getSystemUiVisibility();
        flags &= ~(View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR | View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR);
        if (!dark) flags |= View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR | View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;
        decor.setSystemUiVisibility(flags);
    }

    static void recolor(View view, int[] oldPalette, int[] newPalette) {
        if (view instanceof TextView) {
            TextView label = (TextView) view;
            label.setTextColor(remap(label.getTextColors().getDefaultColor(), oldPalette, newPalette));
            ColorStateList hint = label.getHintTextColors();
            if (hint != null) label.setHintTextColor(remap(hint.getDefaultColor(), oldPalette, newPalette));
            if (!(label instanceof EditText) && label.getText() instanceof Spanned) {
                SpannableStringBuilder styled = new SpannableStringBuilder(label.getText());
                if (recolorSpans(styled, oldPalette, newPalette)) label.setText(styled);
            }
        }
        if (view instanceof ImageView) {
            ImageView image = (ImageView) view;
            ColorStateList tint = image.getImageTintList();
            if (tint != null) {
                int color = remap(tint.getDefaultColor(), oldPalette, newPalette);
                if (color != tint.getDefaultColor()) image.setImageTintList(ColorStateList.valueOf(color));
            }
        }
        Drawable background = view.getBackground();
        if (background != null) recolorDrawable(background, oldPalette, newPalette);
        if (view instanceof ProgressBar) {
            ProgressBar progress = (ProgressBar) view;
            ColorStateList tint = progress.getProgressTintList();
            if (tint != null) progress.setProgressTintList(ColorStateList.valueOf(
                remap(tint.getDefaultColor(), oldPalette, newPalette)));
            ColorStateList track = progress.getProgressBackgroundTintList();
            if (track != null) progress.setProgressBackgroundTintList(ColorStateList.valueOf(
                remap(track.getDefaultColor(), oldPalette, newPalette)));
            ColorStateList indeterminate = progress.getIndeterminateTintList();
            if (indeterminate != null) progress.setIndeterminateTintList(ColorStateList.valueOf(
                remap(indeterminate.getDefaultColor(), oldPalette, newPalette)));
        }
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int child = 0; child < group.getChildCount(); child++) {
                recolor(group.getChildAt(child), oldPalette, newPalette);
            }
        }
    }

    private static boolean recolorSpans(SpannableStringBuilder text, int[] oldPalette, int[] newPalette) {
        boolean changed = false;
        ForegroundColorSpan[] foreground = text.getSpans(0, text.length(), ForegroundColorSpan.class);
        for (ForegroundColorSpan span : foreground) {
            int color = remap(span.getForegroundColor(), oldPalette, newPalette);
            if (color == span.getForegroundColor()) continue;
            int start = text.getSpanStart(span);
            int end = text.getSpanEnd(span);
            int flags = text.getSpanFlags(span);
            text.removeSpan(span);
            text.setSpan(new ForegroundColorSpan(color), start, end, flags);
            changed = true;
        }
        BackgroundColorSpan[] backgrounds = text.getSpans(0, text.length(), BackgroundColorSpan.class);
        for (BackgroundColorSpan span : backgrounds) {
            int color = remap(span.getBackgroundColor(), oldPalette, newPalette);
            if (color == span.getBackgroundColor()) continue;
            int start = text.getSpanStart(span);
            int end = text.getSpanEnd(span);
            int flags = text.getSpanFlags(span);
            text.removeSpan(span);
            text.setSpan(new BackgroundColorSpan(color), start, end, flags);
            changed = true;
        }
        return changed;
    }

    private static void recolorDrawable(Drawable drawable, int[] oldPalette, int[] newPalette) {
        if (drawable instanceof ColorDrawable) {
            ColorDrawable color = (ColorDrawable) drawable;
            color.setColor(remap(color.getColor(), oldPalette, newPalette));
        } else if (drawable instanceof IosStyle.PaletteShape) {
            ((IosStyle.PaletteShape) drawable).recolor(oldPalette, newPalette);
        } else if (drawable instanceof RippleDrawable) {
            RippleDrawable ripple = (RippleDrawable) drawable;
            ripple.setColor(ColorStateList.valueOf(newPalette[8]));
            for (int layer = 0; layer < ripple.getNumberOfLayers(); layer++) {
                Drawable child = ripple.getDrawable(layer);
                if (child != null) recolorDrawable(child, oldPalette, newPalette);
            }
        }
    }

    private static int remap(int color, int[] oldPalette, int[] newPalette) {
        for (int index = 0; index < oldPalette.length; index++) {
            if (color == oldPalette[index]) return newPalette[index];
        }
        return color;
    }
}
