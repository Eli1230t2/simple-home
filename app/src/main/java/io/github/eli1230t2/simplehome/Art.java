package io.github.eli1230t2.simplehome;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ImageDecoder;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.Drawable;
import android.net.Uri;

/** Round pictures for people: their contact photo, or their first letter on a color. */
final class Art {
    private static final int[] COLORS =
            {0xFF3E6FE0, 0xFF2E9E6B, 0xFFC2622D, 0xFF8A56C9, 0xFFC0426B, 0xFF2A8C9E};

    private Art() {}

    static Drawable person(Context c, String name, String photo, int size) {
        Bitmap out = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(out);
        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        float r = size / 2f;
        Bitmap picture = load(c, photo, size);
        if (picture != null) {
            BitmapShader shader = new BitmapShader(picture, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
            Matrix m = new Matrix();
            m.setTranslate((size - picture.getWidth()) / 2f, (size - picture.getHeight()) / 2f);
            shader.setLocalMatrix(m);
            paint.setShader(shader);
            canvas.drawCircle(r, r, r, paint);
        } else {
            paint.setColor(COLORS[Math.floorMod(name.hashCode(), COLORS.length)]);
            canvas.drawCircle(r, r, r, paint);
            paint.setColor(Color.WHITE);
            paint.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
            paint.setTextSize(size * 0.46f);
            paint.setTextAlign(Paint.Align.CENTER);
            String letter = name.isEmpty() ? "?" : name.substring(0, name.offsetByCodePoints(0, 1)).toUpperCase();
            canvas.drawText(letter, r, r - (paint.ascent() + paint.descent()) / 2, paint);
        }
        return new BitmapDrawable(c.getResources(), out);
    }

    private static Bitmap load(Context c, String photo, int size) {
        if (photo == null || photo.isEmpty()) return null;
        try {
            return ImageDecoder.decodeBitmap(
                    ImageDecoder.createSource(c.getContentResolver(), Uri.parse(photo)), (d, info, source) -> {
                        int w = info.getSize().getWidth(), h = info.getSize().getHeight();
                        float k = size / (float) Math.min(w, h);
                        d.setAllocator(ImageDecoder.ALLOCATOR_SOFTWARE);
                        d.setTargetSize(Math.max(size, Math.round(w * k)), Math.max(size, Math.round(h * k)));
                    });
        } catch (Exception e) {
            return null; // No photo any more, or no access to contacts: use the letter.
        }
    }
}
