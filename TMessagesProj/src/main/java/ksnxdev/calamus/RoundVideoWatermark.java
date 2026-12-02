package ksnxdev.calamus;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;

import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.R;

public final class RoundVideoWatermark {
    private RoundVideoWatermark() {}

    public static int logoSize(int videoSize) {
        return Math.round(videoSize * 0.2f) - 2 * Math.round(videoSize * 28f / 1536f);
    }

    public static int textSize(int videoSize) {
        return Math.round(videoSize * 372f / 1536f);
    }

    public static Bitmap createLogo(int size) {
        Bitmap bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ALPHA_8);
        Canvas canvas = new Canvas(bitmap);
        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        paint.setColor(0x66ffffff);
        canvas.drawCircle(size * 0.5f, size * 0.5f, size * 0.42f, paint);
        Drawable logo = ApplicationLoader.applicationContext.getDrawable(R.drawable.calamus_icon_monochrome).mutate();
        int inset = Math.round(size * 0.02f);
        logo.setBounds(inset, inset, size - inset, size - inset);
        logo.draw(canvas);
        return bitmap;
    }

    public static Bitmap createText(int size) {
        Bitmap bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ALPHA_8);
        Canvas canvas = new Canvas(bitmap);
        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        paint.setColor(Color.WHITE);
        paint.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        paint.setTextSize(size * 0.17f);
        paint.setTextAlign(Paint.Align.CENTER);
        float center = size * 0.5f;
        canvas.rotate(-45, center, center);
        canvas.drawText("Calamus", center, center - (paint.ascent() + paint.descent()) * 0.5f, paint);
        return bitmap;
    }
}
