package uz.ksnxdev.calamus;

import android.app.Activity;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.view.PixelCopy;
import android.view.View;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.Utilities;

import me.vkryl.core.reference.ReferenceList;

public final class FrostedMenuBackdrop {
    private final Paint paint = new Paint(Paint.FILTER_BITMAP_FLAG);
    private final RectF area = new RectF();
    private final int[] location = new int[2];
    private final ReferenceList<View> targets = new ReferenceList<>();
    private Bitmap bitmap;
    private final CalamusGlass.BitmapLens lens = new CalamusGlass.BitmapLens();
    private final RectF localImage = new RectF();

    public FrostedMenuBackdrop(View anchor, View menu) {
        addTarget(menu);
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O || !CalamusMaterial.panelBlurEnabled()) {
            return;
        }
        final Activity activity = AndroidUtilities.findActivity(anchor.getContext());
        if (activity == null || !anchor.isAttachedToWindow()) {
            return;
        }
        final View decor = activity.getWindow().getDecorView();
        final int width = decor.getWidth();
        final int height = decor.getHeight();
        if (anchor.getRootView() != decor || width <= 0 || height <= 0) {
            return;
        }
        decor.getLocationOnScreen(location);
        area.set(location[0], location[1], location[0] + width, location[1] + height);
        final boolean glass = CalamusGlass.isSelected() && CalamusGlass.isRefractionAvailable();
        final int scale = glass ? Math.max(1, Math.max(width, height) / 900)
                : Math.max(AndroidUtilities.dp(6), Math.max(width, height) / 320);
        final Bitmap capture = Bitmap.createBitmap(Math.max(1, width / scale), Math.max(1, height / scale), Bitmap.Config.ARGB_8888);
        try {
            PixelCopy.request(activity.getWindow(), capture, result -> {
                if (result != PixelCopy.SUCCESS) {
                    capture.recycle();
                    return;
                }
                Utilities.themeQueue.postRunnable(() -> {
                    Utilities.stackBlurBitmap(capture, Math.max(1, AndroidUtilities.dp(glass ? 3 : 18) / scale));
                    AndroidUtilities.runOnUIThread(() -> {
                        if (CalamusMaterial.panelBlurEnabled()) {
                            bitmap = capture;
                            for (View target : targets) {
                                target.invalidate();
                            }
                        } else {
                            capture.recycle();
                        }
                    });
                });
            }, new Handler(Looper.getMainLooper()));
        } catch (IllegalArgumentException e) {
            capture.recycle();
        }
    }

    public void addTarget(View target) {
        targets.add(target);
    }

    public void draw(Canvas canvas, View menu) {
        draw(canvas, menu, 0, 0, menu.getWidth(), menu.getHeight(), AndroidUtilities.dp(12));
    }

    public boolean draw(Canvas canvas, View menu, float left, float top, float right, float bottom, float radius) {
        if (bitmap == null) {
            return false;
        }
        menu.getLocationOnScreen(location);
        if (CalamusGlass.isSelected() && CalamusGlass.isRefractionAvailable()) {
            localImage.set(area);
            localImage.offset(-location[0], -location[1]);
            if (lens.draw(canvas, bitmap, localImage, new RectF(left, top, right, bottom), radius,
                    AndroidUtilities.dp(15), 1f, AndroidUtilities.dpf2(1f), 0)) return true;
        }
        final int saved = canvas.save();
        canvas.translate(-location[0], -location[1]);
        canvas.drawBitmap(bitmap, null, area, paint);
        canvas.restoreToCount(saved);
        return true;
    }
}
