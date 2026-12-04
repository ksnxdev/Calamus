package org.telegram.ui.Components;

import android.animation.ValueAnimator;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.os.Build;
import android.os.SystemClock;
import android.text.Layout;
import android.widget.EditText;

import uz.unnarsx.cherrygram.core.configs.CherrygramChatsConfig;

import static org.telegram.messenger.AndroidUtilities.dpf2;

final class ComposerSparks {
    private static final long DURATION = 360;
    private static final int CAPACITY = 5;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path star = new Path();
    private final float[] x = new float[CAPACITY];
    private final float[] y = new float[CAPACITY];
    private final long[] started = new long[CAPACITY];
    private int next;
    private int pendingOffset = -1;

    void insert(EditText field, int offset) {
        pendingOffset = offset;
        field.postInvalidateOnAnimation();
    }

    void draw(Canvas canvas, EditText field, int color) {
        if (!field.isFocused() || field.length() == 0 || !CherrygramChatsConfig.INSTANCE.getComposerSparks()
                || Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && !ValueAnimator.areAnimatorsEnabled()) {
            pendingOffset = -1;
            java.util.Arrays.fill(started, 0);
            return;
        }

        final long now = SystemClock.uptimeMillis();
        Layout layout = field.getLayout();
        if (pendingOffset >= 0 && layout != null && pendingOffset <= layout.getText().length()) {
            int line = layout.getLineForOffset(pendingOffset);
            x[next] = field.getCompoundPaddingLeft() + layout.getPrimaryHorizontal(pendingOffset);
            y[next] = field.getTotalPaddingTop() + (layout.getLineTop(line) + layout.getLineBottom(line)) / 2f;
            started[next] = now;
            next = (next + 1) % CAPACITY;
            pendingOffset = -1;
        }

        boolean active = false;
        int save = canvas.save();
        int scrollX = field.getScrollX();
        int scrollY = field.getScrollY();
        canvas.clipRect(scrollX, scrollY, scrollX + field.getWidth(), scrollY + field.getHeight());
        paint.setColor(color);
        for (int i = 0; i < CAPACITY; i++) {
            if (started[i] == 0 || now - started[i] >= DURATION) continue;
            active = true;
            float age = (now - started[i]) / (float) DURATION;
            float spread = 1 - (1 - age) * (1 - age);
            paint.setAlpha(Math.round(190 * (1 - age)));
            for (int dot = 0; dot < 5; dot++) {
                double angle = (dot - 1.7) * 1.03 + (i % 3) * .16;
                float px = x[i] + (float) Math.cos(angle) * dpf2(3 + 15 * spread);
                float py = y[i] + (float) Math.sin(angle) * dpf2(3 + 13 * spread) - dpf2(4 * age);
                if (dot == 0 || dot == 3) {
                    drawStar(canvas, px, py, dpf2((dot == 0 ? 2.8f : 1.9f) * (1 - .5f * age)));
                } else {
                    canvas.drawCircle(px, py, dpf2(1.05f - .35f * age), paint);
                }
            }
        }
        canvas.restoreToCount(save);
        if (active) field.postInvalidateOnAnimation();
    }

    private void drawStar(Canvas canvas, float x, float y, float radius) {
        float inner = radius * .25f;
        star.rewind();
        star.moveTo(x, y - radius);
        star.lineTo(x + inner, y - inner);
        star.lineTo(x + radius, y);
        star.lineTo(x + inner, y + inner);
        star.lineTo(x, y + radius);
        star.lineTo(x - inner, y + inner);
        star.lineTo(x - radius, y);
        star.lineTo(x - inner, y - inner);
        star.close();
        canvas.drawPath(star, paint);
    }
}
