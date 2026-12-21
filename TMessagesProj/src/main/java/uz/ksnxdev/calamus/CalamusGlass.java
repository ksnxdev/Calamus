package uz.ksnxdev.calamus;

import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.RenderEffect;
import android.graphics.RenderNode;
import android.graphics.RuntimeShader;
import android.graphics.Shader;
import android.os.Build;

import androidx.annotation.RequiresApi;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.LiteMode;
import org.telegram.messenger.R;

import java.util.function.Consumer;

public final class CalamusGlass {
    private CalamusGlass() {}

    public static boolean isSelected() {
        return ApplicationLoader.applicationContext != null && CalamusConfig.INSTANCE.getLiquidGlass();
    }

    public static boolean isFrostedAvailable() {
        return Build.VERSION.SDK_INT >= 26 && !LiteMode.isPowerSaverApplied();
    }

    public static boolean isRefractionAvailable() {
        return Build.VERSION.SDK_INT >= 33 && !LiteMode.isPowerSaverApplied();
    }

    public static final class BitmapLens {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        private final Matrix transform = new Matrix();
        private Bitmap bitmap;
        private BitmapShader input;
        private Object runtime;
        private boolean unavailable;

        public boolean draw(Canvas canvas, Bitmap source, RectF imageBounds, RectF shape, float radius,
                            float bezel, float intensity, float rainbow, int tint) {
            if (unavailable || Build.VERSION.SDK_INT < 33 || !canvas.isHardwareAccelerated() || source == null || source.isRecycled()
                    || shape.isEmpty() || imageBounds.isEmpty()) return false;
            if (bitmap != source) {
                bitmap = source;
                input = new BitmapShader(source, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
                input.setFilterMode(BitmapShader.FILTER_MODE_LINEAR);
            }
            transform.setScale(imageBounds.width() / source.getWidth(), imageBounds.height() / source.getHeight());
            transform.postTranslate(imageBounds.left, imageBounds.top);
            input.setLocalMatrix(transform);
            if (runtime == null) runtime = Api33.create();
            if (runtime == null) {
                unavailable = true;
                return false;
            }
            try {
                return Api33.draw(runtime, input, canvas, paint, shape, radius, bezel, intensity, rainbow, tint);
            } catch (RuntimeException error) {
                unavailable = true;
                paint.setShader(null);
                org.telegram.messenger.FileLog.e(error);
                return false;
            }
        }
    }

    public static final class ControlLens {
        private final BitmapLens lens = new BitmapLens();
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        private final RectF bounds = new RectF();
        private Bitmap bitmap;

        public void draw(Canvas canvas, float x, float y, float radius, float track, int base,
                         int filled, int empty, int tint) {
            if (radius <= 0) return;
            bounds.set(x - radius, y - radius, x + radius, y + radius);
            int size = Math.max(2, (int) Math.ceil(radius * 2));
            if (isRefractionAvailable() && canvas.isHardwareAccelerated()) {
                if (bitmap == null || bitmap.getWidth() != size) bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
                Canvas capture = new Canvas(bitmap);
                capture.drawColor(base);
                paint.setColor(filled);
                capture.drawRect(0, (size - track) / 2f, size / 2f, (size + track) / 2f, paint);
                paint.setColor(empty);
                capture.drawRect(size / 2f, (size - track) / 2f, size, (size + track) / 2f, paint);
                if (!lens.draw(canvas, bitmap, bounds, bounds, radius, radius * 0.6f, 1.15f,
                        AndroidUtilities.dpf2(0.7f), androidx.core.graphics.ColorUtils.setAlphaComponent(tint, 155))) {
                    paint.setColor(tint);
                    canvas.drawCircle(x, y, radius, paint);
                }
            } else {
                paint.setColor(tint);
                canvas.drawCircle(x, y, radius, paint);
            }
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(AndroidUtilities.dpf2(0.75f));
            paint.setColor(0x99ffffff);
            canvas.drawCircle(x, y, Math.max(0, radius - paint.getStrokeWidth() / 2), paint);
            paint.setStyle(Paint.Style.FILL);
        }
    }

    public static final class NavigationLens {
        private Object renderer;
        private boolean unavailable;

        public boolean draw(Canvas canvas, int width, int height, RectF shape, float lift, int tint,
                            Consumer<Canvas> backdrop, Consumer<Canvas> children) {
            if (unavailable || !isRefractionAvailable() || !canvas.isHardwareAccelerated()
                    || width <= 0 || height <= 0 || shape.isEmpty()) return false;
            try {
                if (renderer == null) renderer = new NavigationRenderer();
                ((NavigationRenderer) renderer).draw(canvas, width, height, shape, lift, tint, backdrop, children);
                return true;
            } catch (RuntimeException error) {
                unavailable = true;
                renderer = null;
                org.telegram.messenger.FileLog.e(error);
                return false;
            }
        }
    }

    @RequiresApi(33)
    private static final class NavigationRenderer {
        private final RenderNode icons = new RenderNode("Calamus navigation icons");
        private final RenderNode glass = new RenderNode("Calamus moving glass");
        private final RuntimeShader shader = new RuntimeShader(AndroidUtilities.readRes(R.raw.calamus_liquid_glass));
        private final Path clip = new Path();
        private final Paint rim = new Paint(Paint.ANTI_ALIAS_FLAG);

        void draw(Canvas canvas, int width, int height, RectF shape, float lift, int tint,
                  Consumer<Canvas> backdrop, Consumer<Canvas> children) {
            icons.setPosition(0, 0, width, height);
            Canvas iconCanvas = icons.beginRecording();
            try {
                children.accept(iconCanvas);
            } finally {
                icons.endRecording();
            }
            int top = Math.min(0, (int) Math.floor(shape.top));
            glass.setPosition(0, top, width, height);
            Canvas glassCanvas = glass.beginRecording();
            try {
                glassCanvas.translate(0, -top);
                backdrop.accept(glassCanvas);
                glassCanvas.drawRenderNode(icons);
            } finally {
                glass.endRecording();
            }
            float radius = Math.min(shape.width(), shape.height()) / 2f;
            shader.setFloatUniform("center", shape.centerX(), shape.centerY() - top);
            shader.setFloatUniform("size", shape.width() / 2f, shape.height() / 2f);
            shader.setFloatUniform("radius", radius, radius, radius, radius);
            shader.setFloatUniform("thickness", Math.min(radius * 0.50f, AndroidUtilities.dpf2(11f + 3f * lift)));
            shader.setFloatUniform("refract_index", 1.5f);
            shader.setFloatUniform("refract_intensity", 0.85f + 0.35f * lift);
            shader.setFloatUniform("rainbow", AndroidUtilities.dpf2(0.55f * lift));
            shader.setFloatUniform("magnification", 0.20f * lift);
            float alpha = Color.alpha(tint) / 255f;
            shader.setFloatUniform("foreground_color_premultiplied", Color.red(tint) / 255f * alpha,
                    Color.green(tint) / 255f * alpha, Color.blue(tint) / 255f * alpha, alpha);
            glass.setRenderEffect(RenderEffect.createRuntimeShaderEffect(shader, "img"));
            canvas.drawRenderNode(icons);
            clip.rewind();
            clip.addRoundRect(shape, radius, radius, Path.Direction.CW);
            int saved = canvas.save();
            canvas.clipPath(clip);
            canvas.drawRenderNode(glass);
            canvas.restoreToCount(saved);
            rim.setStyle(Paint.Style.STROKE);
            rim.setStrokeWidth(AndroidUtilities.dpf2(1.2f));
            rim.setShader(new android.graphics.LinearGradient(shape.left, shape.top, shape.right, shape.bottom,
                    new int[]{0xdbffffff, 0x55ffffff, 0x99000000, 0x99ffffff},
                    new float[]{0f, .32f, .76f, 1f}, Shader.TileMode.CLAMP));
            canvas.drawRoundRect(shape, radius, radius, rim);
            rim.setShader(null);
        }
    }

    @RequiresApi(33)
    private static final class Api33 {
        static RuntimeShader create() {
            try {
                return new RuntimeShader(AndroidUtilities.readRes(R.raw.calamus_liquid_glass));
            } catch (RuntimeException error) {
                org.telegram.messenger.FileLog.e(error);
                return null;
            }
        }

        static boolean draw(Object effect, BitmapShader input, Canvas canvas, Paint paint, RectF shape,
                            float radius, float bezel, float intensity, float rainbow, int tint) {
            RuntimeShader shader = (RuntimeShader) effect;
            shader.setInputShader("img", input);
            shader.setFloatUniform("center", shape.centerX(), shape.centerY());
            shader.setFloatUniform("size", shape.width() / 2, shape.height() / 2);
            shader.setFloatUniform("radius", radius, radius, radius, radius);
            shader.setFloatUniform("thickness", Math.max(0.5f, bezel));
            shader.setFloatUniform("refract_index", 1.5f);
            shader.setFloatUniform("refract_intensity", intensity);
            shader.setFloatUniform("rainbow", rainbow);
            shader.setFloatUniform("magnification", 0f);
            float alpha = Color.alpha(tint) / 255f;
            shader.setFloatUniform("foreground_color_premultiplied", Color.red(tint) / 255f * alpha,
                    Color.green(tint) / 255f * alpha, Color.blue(tint) / 255f * alpha, alpha);
            paint.setShader(shader);
            canvas.drawRoundRect(shape, radius, radius, paint);
            paint.setShader(null);
            return true;
        }
    }
}
