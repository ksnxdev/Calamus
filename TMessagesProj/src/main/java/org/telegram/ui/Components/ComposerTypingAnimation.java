package org.telegram.ui.Components;

import android.animation.ValueAnimator;
import android.os.Build;
import android.os.SystemClock;
import android.text.Editable;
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
    private static final int CAPACITY = 32;
    private final ArrayList<LetterSpan> active = new ArrayList<>();
    private Editable animatedText;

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
        int type = Character.getType(codePoint);
        if (Character.charCount(codePoint) != end - start || Character.isWhitespace(codePoint)
                || Character.isISOControl(codePoint) || type == Character.NON_SPACING_MARK
                || type == Character.COMBINING_SPACING_MARK || type == Character.ENCLOSING_MARK
                || type == Character.FORMAT || type == Character.OTHER_SYMBOL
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
        if (!active.isEmpty()) field.postInvalidateOnAnimation();
        else animatedText = null;
    }

    void clear() {
        if (animatedText != null) {
            for (LetterSpan span : active) animatedText.removeSpan(span);
        }
        active.clear();
        animatedText = null;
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
