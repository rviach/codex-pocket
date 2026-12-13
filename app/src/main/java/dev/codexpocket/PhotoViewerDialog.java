package dev.codexpocket;

import android.app.Activity;
import android.app.Dialog;
import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.graphics.Matrix;
import android.graphics.RectF;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.media.ExifInterface;
import android.os.Handler;
import android.os.Looper;
import android.view.GestureDetector;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.ScaleGestureDetector;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.Window;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

final class PhotoViewerDialog {
    private static final ExecutorService DECODER = Executors.newSingleThreadExecutor(task -> {
        Thread thread = new Thread(task, "photo-viewer");
        thread.setDaemon(true);
        return thread;
    });

    private final Activity activity;
    private final List<File> photos;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final Dialog dialog;
    private final ZoomImageView image;
    private final View topControls;
    private final View bottomControls;
    private final TextView title;
    private final TextView count;
    private int index;
    private int generation;
    private Bitmap currentBitmap;
    private boolean controlsVisible = true;

    static void show(Activity activity, List<File> images, int initialIndex) {
        if (activity == null || images == null || images.isEmpty()) return;
        List<File> valid = new ArrayList<>();
        for (File file : images) if (file != null && file.isFile()) valid.add(file);
        if (valid.isEmpty()) {
            Toast.makeText(activity, "Could not open this photo.", Toast.LENGTH_SHORT).show();
            return;
        }
        int start = Math.max(0, Math.min(initialIndex, valid.size() - 1));
        new PhotoViewerDialog(activity, valid, start).show();
    }

    private PhotoViewerDialog(Activity activity, List<File> photos, int start) {
        this.activity = activity;
        this.photos = photos;
        this.index = start;
        dialog = new Dialog(activity);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);

        FrameLayout root = new FrameLayout(activity);
        root.setBackgroundColor(Color.BLACK);
        image = new ZoomImageView(activity);
        image.setBackgroundColor(Color.BLACK);
        image.setOnTap(this::toggleControls);
        image.setOnSwipe(new ZoomImageView.OnSwipe() {
            @Override public void previous() { showPage(index - 1); }
            @Override public void next() { showPage(index + 1); }
            @Override public void close() { dialog.dismiss(); }
        });
        root.addView(image, new FrameLayout.LayoutParams(-1, -1));

        topControls = gradientBand(activity, true);
        FrameLayout top = (FrameLayout) topControls;
        ImageView close = new ImageView(activity);
        close.setImageResource(R.drawable.ic_back);
        close.setImageTintList(ColorStateList.valueOf(Color.WHITE));
        close.setScaleType(ImageView.ScaleType.CENTER);
        close.setPadding(dp(activity, 11), dp(activity, 11), dp(activity, 11), dp(activity, 11));
        close.setContentDescription("Close photo viewer");
        close.setFocusable(true);
        close.setBackground(IosStyle.tap(activity, 0x77000000, 24));
        close.setOnClickListener(view -> dialog.dismiss());
        FrameLayout.LayoutParams closeParams = new FrameLayout.LayoutParams(dp(activity, 48), dp(activity, 48),
            Gravity.START | Gravity.TOP);
        closeParams.setMargins(dp(activity, 14), dp(activity, 12), 0, 0);
        top.addView(close, closeParams);

        title = IosStyle.text(activity, "", 14, Color.WHITE, true);
        title.setSingleLine(true);
        title.setEllipsize(android.text.TextUtils.TruncateAt.MIDDLE);
        title.setGravity(Gravity.CENTER);
        FrameLayout.LayoutParams titleParams = new FrameLayout.LayoutParams(-1, dp(activity, 48),
            Gravity.TOP | Gravity.CENTER_HORIZONTAL);
        titleParams.leftMargin = dp(activity, 74);
        titleParams.rightMargin = dp(activity, 74);
        titleParams.topMargin = dp(activity, 12);
        top.addView(title, titleParams);
        root.addView(top, new FrameLayout.LayoutParams(-1, dp(activity, 92), Gravity.TOP));

        bottomControls = gradientBand(activity, false);
        count = IosStyle.text(activity, "", 13, Color.WHITE, true);
        count.setGravity(Gravity.CENTER);
        count.setPadding(dp(activity, 12), dp(activity, 7), dp(activity, 12), dp(activity, 7));
        count.setBackground(IosStyle.panel(activity, 0x66000000, 16));
        FrameLayout.LayoutParams countParams = new FrameLayout.LayoutParams(-2, -2,
            Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        countParams.bottomMargin = dp(activity, 18);
        ((FrameLayout) bottomControls).addView(count, countParams);
        root.addView(bottomControls, new FrameLayout.LayoutParams(-1, dp(activity, 92), Gravity.BOTTOM));

        dialog.setContentView(root);
        dialog.setOnDismissListener(ignored -> {
            generation++;
            if (currentBitmap != null && !currentBitmap.isRecycled()) currentBitmap.recycle();
            currentBitmap = null;
        });
    }

    private static View gradientBand(Context context, boolean top) {
        FrameLayout band = new FrameLayout(context);
        int[] colors = top
            ? new int[]{0xdd000000, 0x88000000, 0x00000000}
            : new int[]{0x00000000, 0x77000000, 0xdd000000};
        GradientDrawable gradient = new GradientDrawable(top
            ? GradientDrawable.Orientation.TOP_BOTTOM : GradientDrawable.Orientation.BOTTOM_TOP, colors);
        band.setBackground(gradient);
        return band;
    }

    private void show() {
        dialog.show();
        Window window = dialog.getWindow();
        if (window != null) {
            window.setBackgroundDrawable(new ColorDrawable(Color.BLACK));
            window.setLayout(WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT);
            window.setDimAmount(0f);
            window.addFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN
                | WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS);
            window.setNavigationBarColor(Color.BLACK);
            window.getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY);
        }
        showPage(index);
    }

    private void showPage(int target) {
        if (target < 0 || target >= photos.size()) return;
        index = target;
        int request = ++generation;
        File file = photos.get(target);
        title.setText(file.getName());
        count.setText((target + 1) + " / " + photos.size());
        image.resetZoom();
        DECODER.execute(() -> {
            Bitmap decoded = decode(file, 2800);
            main.post(() -> {
                if (request != generation || !dialog.isShowing()) {
                    if (decoded != null && !decoded.isRecycled()) decoded.recycle();
                    return;
                }
                if (decoded == null) {
                    Toast.makeText(activity, "Could not open this photo.", Toast.LENGTH_SHORT).show();
                    if (photos.size() > 1 && target + 1 < photos.size()) showPage(target + 1);
                    else dialog.dismiss();
                    return;
                }
                Bitmap previous = currentBitmap;
                currentBitmap = decoded;
                image.setImageBitmap(decoded);
                if (previous != null && previous != decoded && !previous.isRecycled()) previous.recycle();
            });
        });
    }

    private void toggleControls() {
        controlsVisible = !controlsVisible;
        topControls.setVisibility(controlsVisible ? View.VISIBLE : View.GONE);
        bottomControls.setVisibility(controlsVisible ? View.VISIBLE : View.GONE);
    }

    static Bitmap decode(File file, int maxSide) {
        BitmapFactory.Options bounds = new BitmapFactory.Options();
        bounds.inJustDecodeBounds = true;
        BitmapFactory.decodeFile(file.getAbsolutePath(), bounds);
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null;
        int sample = 1;
        int limit = Math.max(1, maxSide);
        while (Math.max(bounds.outWidth / sample, bounds.outHeight / sample) > limit) sample *= 2;
        BitmapFactory.Options options = new BitmapFactory.Options();
        options.inSampleSize = sample;
        Bitmap bitmap = BitmapFactory.decodeFile(file.getAbsolutePath(), options);
        if (bitmap == null) return null;
        try {
            int orientation = new ExifInterface(file.getAbsolutePath()).getAttributeInt(
                ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL);
            Matrix transform = new Matrix();
            switch (orientation) {
                case ExifInterface.ORIENTATION_ROTATE_90: transform.postRotate(90); break;
                case ExifInterface.ORIENTATION_ROTATE_180: transform.postRotate(180); break;
                case ExifInterface.ORIENTATION_ROTATE_270: transform.postRotate(270); break;
                case ExifInterface.ORIENTATION_FLIP_HORIZONTAL: transform.postScale(-1, 1); break;
                case ExifInterface.ORIENTATION_FLIP_VERTICAL: transform.postScale(1, -1); break;
                case ExifInterface.ORIENTATION_TRANSPOSE:
                    transform.postRotate(90);
                    transform.postScale(-1, 1);
                    break;
                case ExifInterface.ORIENTATION_TRANSVERSE:
                    transform.postRotate(270);
                    transform.postScale(-1, 1);
                    break;
                default: return bitmap;
            }
            Bitmap oriented = Bitmap.createBitmap(bitmap, 0, 0, bitmap.getWidth(), bitmap.getHeight(), transform, true);
            if (oriented != bitmap) bitmap.recycle();
            return oriented;
        } catch (IOException | RuntimeException ignored) {
            return bitmap;
        }
    }

    private static int dp(Context context, int value) {
        return Math.round(value * context.getResources().getDisplayMetrics().density);
    }

    private static final class ZoomImageView extends ImageView {
        interface OnSwipe {
            void previous();
            void next();
            void close();
        }

        private final Matrix matrix = new Matrix();
        private final RectF imageRect = new RectF();
        private final ScaleGestureDetector scaleDetector;
        private final GestureDetector gestureDetector;
        private final int touchSlop;
        private OnSwipe onSwipe;
        private Runnable onTap;
        private float zoom = 1f;
        private float downX;
        private float downY;
        private float lastX;
        private float lastY;
        private boolean moved;

        ZoomImageView(Context context) {
            super(context);
            setScaleType(ScaleType.MATRIX);
            setFocusable(true);
            touchSlop = ViewConfiguration.get(context).getScaledTouchSlop();
            scaleDetector = new ScaleGestureDetector(context, new ScaleGestureDetector.SimpleOnScaleGestureListener() {
                @Override public boolean onScale(ScaleGestureDetector detector) {
                    float oldZoom = zoom;
                    zoom = Math.max(1f, Math.min(6f, zoom * detector.getScaleFactor()));
                    float factor = zoom / oldZoom;
                    matrix.postScale(factor, factor, detector.getFocusX(), detector.getFocusY());
                    fixBounds();
                    return true;
                }
            });
            gestureDetector = new GestureDetector(context, new GestureDetector.SimpleOnGestureListener() {
                @Override public boolean onDown(MotionEvent event) { return true; }
                @Override public boolean onSingleTapConfirmed(MotionEvent event) {
                    if (onTap != null) onTap.run();
                    return true;
                }
                @Override public boolean onDoubleTap(MotionEvent event) {
                    if (zoom > 1.05f) resetZoom();
                    else {
                        zoom = 2.5f;
                        matrix.postScale(zoom, zoom, event.getX(), event.getY());
                        fixBounds();
                    }
                    return true;
                }
            });
        }

        void setOnSwipe(OnSwipe listener) { onSwipe = listener; }
        void setOnTap(Runnable listener) { onTap = listener; }

        @Override public void setImageBitmap(Bitmap bitmap) {
            super.setImageBitmap(bitmap);
            post(this::fitImage);
        }

        @Override protected void onSizeChanged(int width, int height, int oldWidth, int oldHeight) {
            super.onSizeChanged(width, height, oldWidth, oldHeight);
            fitImage();
        }

        void resetZoom() {
            zoom = 1f;
            fitImage();
        }

        private void fitImage() {
            if (getDrawable() == null || getWidth() <= 0 || getHeight() <= 0) return;
            float width = getDrawable().getIntrinsicWidth();
            float height = getDrawable().getIntrinsicHeight();
            if (width <= 0 || height <= 0) return;
            float fit = Math.min(getWidth() / width, getHeight() / height);
            float left = (getWidth() - width * fit) * .5f;
            float top = (getHeight() - height * fit) * .5f;
            matrix.reset();
            matrix.setScale(fit, fit);
            matrix.postTranslate(left, top);
            zoom = 1f;
            setImageMatrix(matrix);
        }

        private void fixBounds() {
            if (getDrawable() == null) return;
            imageRect.set(0, 0, getDrawable().getIntrinsicWidth(), getDrawable().getIntrinsicHeight());
            matrix.mapRect(imageRect);
            float dx = imageRect.width() <= getWidth()
                ? (getWidth() - imageRect.width()) * .5f - imageRect.left
                : imageRect.left > 0 ? -imageRect.left : imageRect.right < getWidth() ? getWidth() - imageRect.right : 0;
            float dy = imageRect.height() <= getHeight()
                ? (getHeight() - imageRect.height()) * .5f - imageRect.top
                : imageRect.top > 0 ? -imageRect.top : imageRect.bottom < getHeight() ? getHeight() - imageRect.bottom : 0;
            matrix.postTranslate(dx, dy);
            setImageMatrix(matrix);
        }

        @Override public boolean onTouchEvent(MotionEvent event) {
            scaleDetector.onTouchEvent(event);
            gestureDetector.onTouchEvent(event);
            float x = event.getX();
            float y = event.getY();
            switch (event.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    downX = lastX = x;
                    downY = lastY = y;
                    moved = false;
                    return true;
                case MotionEvent.ACTION_MOVE:
                    if (Math.abs(x - downX) > touchSlop || Math.abs(y - downY) > touchSlop) moved = true;
                    if (zoom > 1.001f && !scaleDetector.isInProgress()) {
                        matrix.postTranslate(x - lastX, y - lastY);
                        fixBounds();
                    }
                    lastX = x;
                    lastY = y;
                    return true;
                case MotionEvent.ACTION_UP:
                    if (moved && zoom <= 1.001f && onSwipe != null) {
                        float dx = x - downX;
                        float dy = y - downY;
                        if (Math.abs(dx) > dp(getContext(), 64) && Math.abs(dx) > Math.abs(dy) * 1.2f) {
                            if (dx < 0) onSwipe.next(); else onSwipe.previous();
                        } else if (dy > dp(getContext(), 130) && Math.abs(dy) > Math.abs(dx) * 1.2f) {
                            onSwipe.close();
                        }
                    }
                    return true;
                default:
                    return true;
            }
        }
    }
}
