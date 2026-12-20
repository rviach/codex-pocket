package dev.codexpocket;

import static dev.codexpocket.IosStyle.*;

import android.app.Dialog;
import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.Window;
import android.view.WindowManager;
import android.view.animation.DecelerateInterpolator;
import android.widget.LinearLayout;
import android.widget.ImageView;
import android.widget.ScrollView;
import android.widget.TextView;

final class IosSheet {
    private final Context context;
    private final Dialog dialog;
    private final LinearLayout card;
    private final LinearLayout items;

    IosSheet(Context context, String title) {
        this.context = context;
        dialog = new Dialog(context);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        card = new LinearLayout(context);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(context, 16), dp(context, 8), dp(context, 16), dp(context, 16));
        card.setBackground(panel(context, SURFACE, 26));

        View handle = new View(context);
        handle.setBackground(panel(context, HANDLE, 4));
        LinearLayout.LayoutParams grip = new LinearLayout.LayoutParams(dp(context, 36), dp(context, 5));
        grip.gravity = Gravity.CENTER_HORIZONTAL;
        card.addView(handle, grip);

        LinearLayout top = new LinearLayout(context);
        top.setGravity(Gravity.CENTER_VERTICAL);
        ImageView back = new ImageView(context);
        back.setImageResource(R.drawable.ic_back);
        back.setImageTintList(ColorStateList.valueOf(SECONDARY));
        back.setScaleType(ImageView.ScaleType.CENTER);
        back.setContentDescription("Back");
        back.setBackground(tap(context, 0x00000000, 24));
        back.setOnClickListener(view -> dialog.dismiss());
        back.setFocusable(true);
        top.addView(back, new LinearLayout.LayoutParams(dp(context, 44), dp(context, 50)));
        TextView heading = text(context, title, 22, TEXT, true);
        heading.setGravity(Gravity.CENTER);
        heading.setPadding(dp(context, 40), 0, dp(context, 40), 0);
        top.addView(heading, new LinearLayout.LayoutParams(0, -2, 1));
        top.addView(new View(context), new LinearLayout.LayoutParams(dp(context, 44), dp(context, 50)));
        card.addView(top);

        ScrollView scroll = new ScrollView(context) {
            @Override protected void onMeasure(int widthSpec, int heightSpec) {
                int limit = Math.round(getResources().getDisplayMetrics().heightPixels * .63f);
                int available = MeasureSpec.getMode(heightSpec) == MeasureSpec.UNSPECIFIED
                    ? limit : Math.min(limit, MeasureSpec.getSize(heightSpec));
                super.onMeasure(widthSpec, MeasureSpec.makeMeasureSpec(available, MeasureSpec.AT_MOST));
            }
        };
        scroll.setVerticalScrollBarEnabled(false);
        items = new LinearLayout(context);
        items.setOrientation(LinearLayout.VERTICAL);
        items.setBackground(panel(context, ELEVATED, 15));
        items.setClipToOutline(true);
        scroll.addView(items);
        card.addView(scroll, new LinearLayout.LayoutParams(-1, -2));
        dialog.setContentView(card);
    }

    void note(CharSequence message) {
        TextView note = text(context, message, 15, SECONDARY, false);
        note.setPadding(dp(context, 13), dp(context, 13), dp(context, 13), dp(context, 13));
        note.setLineSpacing(dp(context, 4), 1f);
        note.setTextIsSelectable(true);
        add(note);
    }

    void row(String title, String detail, boolean selected, Runnable onClick) {
        LinearLayout row = new LinearLayout(context);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setMinimumHeight(dp(context, 52));
        row.setPadding(dp(context, 14), dp(context, 10), dp(context, 10), dp(context, 10));
        row.setBackground(tap(context, 0x00000000, 0));
        LinearLayout labels = new LinearLayout(context);
        labels.setOrientation(LinearLayout.VERTICAL);
        labels.addView(text(context, title, 17, TEXT, false));
        if (detail != null && !detail.isEmpty()) {
            TextView hint = text(context, detail, 13, SECONDARY, false);
            hint.setPadding(0, dp(context, 4), 0, 0);
            labels.addView(hint);
        }
        row.addView(labels, new LinearLayout.LayoutParams(0, -2, 1));
        if (selected) row.addView(text(context, "✓", 17, BLUE, true));
        row.setOnClickListener(view -> {
            dialog.dismiss();
            onClick.run();
        });
        row.setFocusable(true);
        row.setSelected(selected);
        add(row);
    }

    void iconRow(int icon, String title, String detail, Runnable onClick) {
        iconRow(icon, title, detail, BLUE, false, onClick);
    }

    void providerRow(int icon, String title, String detail, Runnable onClick) {
        providerRow(icon, title, detail, false, onClick);
    }

    void providerRow(int icon, String title, String detail, boolean selected, Runnable onClick) {
        iconRow(icon, title, detail, 0, selected, onClick);
    }

    private void iconRow(int icon, String title, String detail, int tint, boolean selected, Runnable onClick) {
        LinearLayout row = new LinearLayout(context);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setMinimumHeight(dp(context, 54));
        row.setPadding(dp(context, 14), dp(context, 7), dp(context, 12), dp(context, 7));
        row.setBackground(tap(context, 0x00000000, 0));
        ImageView mark = new ImageView(context);
        mark.setImageResource(icon);
        if (tint != 0) {
            mark.setImageTintList(ColorStateList.valueOf(tint));
            mark.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
        } else {
            mark.setImageTintList(null);
            mark.setScaleType(ImageView.ScaleType.FIT_CENTER);
        }
        row.addView(mark, new LinearLayout.LayoutParams(dp(context, 23), dp(context, 23)));
        LinearLayout labels = new LinearLayout(context);
        labels.setOrientation(LinearLayout.VERTICAL);
        labels.setPadding(dp(context, 14), 0, 0, 0);
        labels.addView(text(context, title, 16, TEXT, false));
        if (detail != null && !detail.isEmpty()) {
            TextView hint = text(context, detail, 12, SECONDARY, false);
            hint.setPadding(0, dp(context, 2), 0, 0);
            labels.addView(hint);
        }
        row.addView(labels, new LinearLayout.LayoutParams(0, -2, 1));
        if (selected) row.addView(text(context, "✓", 17, BLUE, true));
        row.setOnClickListener(view -> {
            dialog.dismiss();
            onClick.run();
        });
        row.setFocusable(true);
        row.setSelected(selected);
        add(row);
    }

    void add(View content) {
        if (items.getChildCount() != 0) {
            View divider = new View(context);
            divider.setBackgroundColor(SEPARATOR);
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, 1);
            params.leftMargin = dp(context, 14);
            items.addView(divider, params);
        }
        items.addView(content, new LinearLayout.LayoutParams(-1, -2));
    }

    void show() {
        dialog.show();
        Window window = dialog.getWindow();
        if (window == null) return;
        window.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        window.setLayout(WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.WRAP_CONTENT);
        window.setGravity(Gravity.BOTTOM);
        window.setDimAmount(.52f);
        window.setNavigationBarColor(SURFACE);
        window.setStatusBarColor(BACKGROUND);
        window.getDecorView().setSystemUiVisibility(DARK ? 0
            : View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR | View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR);
        window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE
            | WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN);
        card.setTranslationY(dp(context, 26));
        card.setAlpha(.60f);
        card.animate().translationY(0).alpha(1f).setDuration(210)
            .setInterpolator(new DecelerateInterpolator()).start();
    }

    void dismiss() {
        dialog.dismiss();
    }
}
