package org.telegram.ui.Components;

import android.animation.ValueAnimator;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.os.Build;
import android.os.SystemClock;
import android.text.Editable;
import android.text.Layout;
import android.text.NoCopySpan;
import android.text.Spanned;
import android.text.TextPaint;
import android.text.style.CharacterStyle;
import android.text.style.ReplacementSpan;
import android.text.style.UpdateAppearance;
import android.widget.EditText;

import java.util.ArrayList;

import uz.unnarsx.cherrygram.core.configs.CherrygramChatsConfig;

import static org.telegram.messenger.AndroidUtilities.dpf2;

final class ComposerTypingAnimation {
    private static final long DURATION = 200;
    private static final long DELETION_DURATION = 90;
    private static final long MIN_REPEAT_DELETION_DURATION = 32;
    private static final int CAPACITY = 32;
    private static final int MAX_DELETED_PIXELS = 256 * 1024;
    private final ArrayList<LetterSpan> active = new ArrayList<>();
    private final ArrayList<DeletedText> deleted = new ArrayList<>();
    private final Paint deletedPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private Editable animatedText;
    private Editable pendingText;
    private DeletedText pendingDeletion;
    private int pendingStart, pendingCount;

    private boolean enabled(EditText field) {
        return field.isFocused() && CherrygramChatsConfig.INSTANCE.getComposerSparks()
                && (Build.VERSION.SDK_INT < Build.VERSION_CODES.O || ValueAnimator.areAnimatorsEnabled());
    }

    void insert(EditText field, int start, int end) {
        if (!enabled(field)) {
            clear();
            return;
        }
        Editable text = field.getText();
        if (text == null || start < 0 || end <= start || end > text.length()) return;
        int codePoint = Character.codePointAt(text, start);
        if (Character.charCount(codePoint) != end - start || !isAnimatedCharacter(codePoint)
                || text.getSpans(start, end, ReplacementSpan.class).length != 0) return;
        if (animatedText != text) {
            clear();
            animatedText = text;
        }
        while (active.size() >= CAPACITY) {
            text.removeSpan(active.remove(0));
        }
        LetterSpan span = new LetterSpan(SystemClock.uptimeMillis());
        active.add(span);
        text.setSpan(span, start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        field.postInvalidateOnAnimation();
    }

    private static boolean isAnimatedCharacter(int codePoint) {
        int type = Character.getType(codePoint);
        return !Character.isWhitespace(codePoint) && !Character.isISOControl(codePoint)
                && type != Character.NON_SPACING_MARK && type != Character.COMBINING_SPACING_MARK
                && type != Character.ENCLOSING_MARK && type != Character.FORMAT && type != Character.OTHER_SYMBOL;
    }

    void prepareDeletion(EditTextCaption field, CharSequence text, int start, int count, int after, boolean userEdit) {
        pendingDeletion = null;
        pendingText = null;
        long duration = DELETION_DURATION;
        if (!deleted.isEmpty()) {
            // A new edit moves the cursor or reflows the text. Do not retain earlier glyphs.
            long interval = SystemClock.uptimeMillis() - deleted.get(0).started;
            duration = Math.max(MIN_REPEAT_DELETION_DURATION, Math.min(DELETION_DURATION, interval));
            deleted.clear();
            field.postInvalidateOnAnimation();
        }
        if (!userEdit || !enabled(field) || after != 0 || count <= 0 || count > 256 || text != field.getText()
                || start < 0 || start + count > text.length() || !(text instanceof Editable)) return;
        Layout layout = field.getLayout();
        if (layout == null || layout.getText().length() != text.length() || field.getWidth() == 0 || field.getHeight() == 0) return;
        Editable editable = (Editable) text;
        if (editable.getSpans(start, start + count, ReplacementSpan.class).length != 0) return;
        boolean visible = false;
        for (int offset = start; offset < start + count;) {
            int codePoint = Character.codePointAt(text, offset);
            visible |= isAnimatedCharacter(codePoint);
            offset += Character.charCount(codePoint);
        }
        if (!visible) return;

        try {
            Path selection = new Path();
            layout.getSelectionPath(start, start + count, selection);
            RectF bounds = new RectF();
            selection.computeBounds(bounds, true);
            float originX = field.getCompoundPaddingLeft() - field.getScrollX();
            float originY = field.getTotalPaddingTop() + field.getOffsetY() - field.getScrollY();
            if (!bounds.intersect(-originX, -originY, field.getWidth() - originX, field.getHeight() - originY)) return;
            int left = (int) Math.floor(bounds.left), top = (int) Math.floor(bounds.top);
            int width = (int) Math.ceil(bounds.right) - left, height = (int) Math.ceil(bounds.bottom) - top;
            if (width <= 0 || height <= 0 || (long) width * height > MAX_DELETED_PIXELS) return;
            Bitmap bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
            Canvas capture = new Canvas(bitmap);
            capture.translate(-left, -top);
            capture.clipPath(selection);
            layout.draw(capture);
            pendingDeletion = new DeletedText(bitmap, left + originX, top + originY, duration);
            pendingText = editable;
            pendingStart = start;
            pendingCount = count;
        } catch (RuntimeException ignored) {
            pendingDeletion = null;
            pendingText = null;
        }
    }

    void commitDeletion(EditText field, CharSequence text, int start, int before, int count) {
        DeletedText effect = pendingDeletion;
        Editable source = pendingText;
        pendingDeletion = null;
        pendingText = null;
        if (effect == null || !enabled(field) || count != 0 || start != pendingStart || before != pendingCount
                || text != source || field.getText() != source) return;
        if (animatedText != source) {
            clear();
            animatedText = source;
        }
        deleted.clear();
        effect.started = SystemClock.uptimeMillis();
        deleted.add(effect);
        field.postInvalidateOnAnimation();
    }

    void beforeDraw(EditText field) {
        if (!enabled(field) || animatedText != field.getText()) {
            clear();
            return;
        }
        long now = SystemClock.uptimeMillis();
        for (int i = active.size() - 1; i >= 0; i--) {
            LetterSpan span = active.get(i);
            if (now - span.started >= DURATION || animatedText.getSpanStart(span) < 0) {
                active.remove(i);
                animatedText.removeSpan(span);
            }
        }
        for (int i = deleted.size() - 1; i >= 0; i--) {
            DeletedText effect = deleted.get(i);
            if (now - effect.started >= effect.duration) deleted.remove(i);
        }
        if (!active.isEmpty() || !deleted.isEmpty()) field.postInvalidateOnAnimation();
        else animatedText = null;
    }

    void drawDeleted(Canvas canvas, EditText field) {
        if (deleted.isEmpty()) return;
        long now = SystemClock.uptimeMillis();
        int saved = canvas.save();
        float scrollX = field.getScrollX(), scrollY = field.getScrollY();
        canvas.clipRect(scrollX, scrollY, scrollX + field.getWidth(), scrollY + field.getHeight());
        for (DeletedText effect : deleted) {
            float age = Math.max(0, Math.min(1, (now - effect.started) / (float) effect.duration));
            if (age >= 1) continue;
            float opacity = (1 - age) * (1 - age);
            float progress = 1 - opacity;
            float x = effect.x + scrollX, y = effect.y + scrollY + dpf2(3.5f) * progress;
            deletedPaint.setAlpha(Math.round(255 * opacity * progress * .45f));
            canvas.drawBitmap(effect.bitmap, x, y - dpf2(1.7f) * progress, deletedPaint);
            deletedPaint.setAlpha(Math.round(255 * opacity));
            canvas.drawBitmap(effect.bitmap, x, y, deletedPaint);
        }
        canvas.restoreToCount(saved);
    }

    void clear() {
        if (animatedText != null) {
            for (LetterSpan span : active) animatedText.removeSpan(span);
        }
        active.clear();
        deleted.clear();
        pendingDeletion = null;
        pendingText = null;
        animatedText = null;
    }

    private static final class DeletedText {
        final Bitmap bitmap;
        final float x, y;
        final long duration;
        long started;

        DeletedText(Bitmap bitmap, float x, float y, long duration) {
            this.bitmap = bitmap;
            this.x = x;
            this.y = y;
            this.duration = duration;
        }
    }

    private static final class LetterSpan extends CharacterStyle implements NoCopySpan, UpdateAppearance {
        private final long started;

        LetterSpan(long started) {
            this.started = started;
        }

        @Override
        public void updateDrawState(TextPaint paint) {
            float age = Math.max(0, Math.min(1, (SystemClock.uptimeMillis() - started) / (float) DURATION));
            if (age >= 1) return;
            float remaining = (1 - age) * (1 - age);
            int color = paint.getColor();
            int alpha = paint.getAlpha();
            paint.setAlpha(Math.round(alpha * (1 - .88f * remaining)));
            paint.baselineShift += Math.round(dpf2(2.5f) * remaining);
            paint.setShadowLayer(dpf2(.25f + 1.25f * remaining), 0, dpf2(1.7f * remaining),
                    (color & 0x00ffffff) | (Math.round(alpha * .30f * remaining) << 24));
        }
    }
}
