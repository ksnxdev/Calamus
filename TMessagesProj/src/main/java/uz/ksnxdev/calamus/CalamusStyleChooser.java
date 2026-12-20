package uz.ksnxdev.calamus;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.core.graphics.ColorUtils;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.R;
import org.telegram.ui.ActionBar.Theme;

import java.util.function.Consumer;

public final class CalamusStyleChooser extends LinearLayout {
    private final Theme.ResourcesProvider resources;
    private final Consumer<Boolean> onSelected;
    private final StyleCard material;
    private final StyleCard glass;

    public CalamusStyleChooser(Context context, Theme.ResourcesProvider resources, Consumer<Boolean> onSelected) {
        super(context);
        this.resources = resources;
        this.onSelected = onSelected;
        setOrientation(HORIZONTAL);
        setPadding(dp(16), dp(8), dp(16), dp(12));
        material = new StyleCard(context, true);
        glass = new StyleCard(context, false);
        LayoutParams first = new LayoutParams(0, LayoutParams.WRAP_CONTENT, 1);
        first.setMarginEnd(dp(6));
        addView(material, first);
        LayoutParams second = new LayoutParams(0, LayoutParams.WRAP_CONTENT, 1);
        second.setMarginStart(dp(6));
        addView(glass, second);
        updateSelection();
    }

    private static int dp(float value) {
        return AndroidUtilities.dp(value);
    }

    private int color(int key) {
        return Theme.getColor(key, resources);
    }

    public void updateSelection() {
        material.update(CalamusConfig.INSTANCE.getMaterial3());
        glass.update(CalamusConfig.INSTANCE.getLiquidGlass());
    }

    private final class StyleCard extends LinearLayout {
        private final boolean isMaterial;
        private final StylePreview preview;
        private final TextView label;

        StyleCard(Context context, boolean material) {
            super(context);
            isMaterial = material;
            setOrientation(VERTICAL);
            setGravity(Gravity.CENTER_HORIZONTAL);
            setPadding(dp(7), dp(7), dp(7), dp(8));
            preview = new StylePreview(context, material);
            addView(preview, new LayoutParams(LayoutParams.MATCH_PARENT, dp(137)));
            label = new TextView(context);
            label.setText(LocaleController.getString(material ? R.string.CalamusStyleMaterial : R.string.CalamusStyleLiquid));
            label.setGravity(Gravity.CENTER);
            label.setTextSize(15);
            label.setTypeface(AndroidUtilities.bold());
            label.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
            addView(label, new LayoutParams(LayoutParams.MATCH_PARENT, dp(32)));
            setFocusable(true);
            setClickable(true);
            setOnClickListener(v -> {
                if (CalamusConfig.INSTANCE.getMaterial3() != isMaterial) {
                    onSelected.accept(isMaterial);
                    updateSelection();
                }
            });
        }

        void update(boolean selected) {
            setSelected(selected);
            int accent = color(Theme.key_windowBackgroundWhiteBlueText);
            int background = color(Theme.key_windowBackgroundWhite);
            GradientDrawable shape = new GradientDrawable();
            shape.setColor(background);
            shape.setCornerRadius(dp(18));
            shape.setStroke(dp(selected ? 2 : 1), selected ? accent : ColorUtils.setAlphaComponent(color(Theme.key_windowBackgroundWhiteGrayText2), 75));
            setBackground(new RippleDrawable(ColorStateList.valueOf(ColorUtils.setAlphaComponent(accent, 38)), shape, null));
            label.setTextColor(selected ? accent : color(Theme.key_windowBackgroundWhiteBlackText));
            preview.invalidate();
        }

        @Override
        public void onInitializeAccessibilityNodeInfo(AccessibilityNodeInfo info) {
            super.onInitializeAccessibilityNodeInfo(info);
            info.setClassName("android.widget.RadioButton");
            info.setText(label.getText());
            info.setCheckable(true);
            info.setChecked(isSelected());
        }
    }

    private final class StylePreview extends View {
        private final boolean material;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        private final RectF rect = new RectF();
        private final RectF bitmapBounds = new RectF();
        private final CalamusGlass.BitmapLens lens = new CalamusGlass.BitmapLens();
        private Bitmap content;

        StylePreview(Context context, boolean material) {
            super(context);
            this.material = material;
            setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        }

        @Override
        protected void onSizeChanged(int width, int height, int oldWidth, int oldHeight) {
            super.onSizeChanged(width, height, oldWidth, oldHeight);
            content = null;
        }

        private void round(Canvas canvas, float left, float top, float right, float bottom, float r, int color) {
            paint.setColor(color);
            paint.setStyle(Paint.Style.FILL);
            canvas.drawRoundRect(left, top, right, bottom, r, r, paint);
        }

        @Override
        protected void onDraw(Canvas canvas) {
            int w = getWidth(), h = getHeight();
            if (w < 20 || h < 20) return;
            int accent = CalamusMaterial.seedColor();
            boolean dark = Theme.isCurrentThemeDark();
            int base = CalamusMaterial.tonal(accent, 6, dark ? 9 : 96);
            int surface = CalamusMaterial.tonal(accent, 10, dark ? 17 : 90);
            int ink = CalamusMaterial.tonal(accent, 6, dark ? 90 : 20);
            int active = CalamusMaterial.tonal(accent, 22, dark ? 45 : 76);
            if (content == null || content.getWidth() != w || content.getHeight() != h) {
                content = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
            }
            Canvas backdrop = new Canvas(content);
            backdrop.drawColor(base);
            float margin = w * 0.065f;
            float row = h * 0.20f;
            for (int i = 0; i < 4; i++) {
                float y = h * 0.14f + row * i;
                int rowColor = material ? surface : ColorUtils.setAlphaComponent(ink, 13);
                round(backdrop, margin, y, w - margin, y + row - dp(2), material ? dp(6) : dp(2), rowColor);
                paint.setColor(i % 2 == 0 ? active : ColorUtils.blendARGB(active, ink, 0.34f));
                backdrop.drawCircle(margin + dp(11), y + row * 0.46f, dp(7), paint);
                round(backdrop, margin + dp(24), y + row * 0.26f, w * (0.73f - (i % 2) * 0.11f), y + row * 0.35f, dp(2), ColorUtils.setAlphaComponent(ink, 160));
                round(backdrop, margin + dp(24), y + row * 0.51f, w * 0.86f, y + row * 0.59f, dp(2), ColorUtils.setAlphaComponent(ink, 77));
            }
            bitmapBounds.set(0, 0, w, h);
            paint.setColor(Color.WHITE);
            canvas.drawBitmap(content, null, bitmapBounds, paint);
            rect.set(margin, h * 0.73f, w - margin, h - dp(5));
            float radius = Math.min(rect.height() / 2f, dp(17));
            int glassTint = ColorUtils.setAlphaComponent(surface, 115);
            if (material || !lens.draw(canvas, content, bitmapBounds, rect, radius, dp(9), 1f, dp(1), glassTint)) {
                round(canvas, rect.left, rect.top, rect.right, rect.bottom, radius, material ? surface : glassTint);
            }
            if (!material) {
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(dp(1));
                paint.setColor(ColorUtils.setAlphaComponent(Color.WHITE, dark ? 100 : 168));
                canvas.drawRoundRect(rect, radius, radius, paint);
                paint.setStyle(Paint.Style.FILL);
            }
            float segment = rect.width() / 3;
            float center = rect.left + 1.5f * segment;
            float indicatorTop = material ? rect.top + dp(3) : rect.top + dp(1);
            float indicatorHeight = material ? rect.height() * 0.55f : rect.height() - dp(2);
            float halfWidth = segment * (material ? 0.40f : 0.48f);
            round(canvas, center - halfWidth, indicatorTop, center + halfWidth, indicatorTop + indicatorHeight, indicatorHeight / 2, ColorUtils.setAlphaComponent(active, material ? 235 : 115));
            paint.setColor(ink);
            for (int i = 0; i < 3; i++) {
                float x = rect.left + (i + 0.5f) * segment;
                canvas.drawCircle(x, rect.centerY() - dp(3), dp(3), paint);
                round(canvas, x - dp(5), rect.centerY() + dp(5), x + dp(5), rect.centerY() + dp(7), dp(1), ink);
            }
        }
    }
}
