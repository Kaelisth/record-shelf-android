package studio.shelf.player;

import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.RadialGradient;
import android.graphics.Rect;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;

/** Blends the three elliptical fields behind the cover and synchronised lyrics. */
public final class LyricAtmosphere extends Drawable {
    private final Paint paint = new Paint(Paint.DITHER_FLAG);
    private final Paint composite = new Paint();
    private Shader[] layers = new Shader[0];
    private int base;
    private int alpha = 255;
    private ColorFilter filter;

    @Override protected void onBoundsChange(Rect b) {
        super.onBoundsChange(b);
        if (b.isEmpty()) {
            layers = new Shader[0];
            return;
        }
        if (b.height() >= b.width()) {
            base = 0xff292750;
            layers = new Shader[] {
                ellipse(b, .11f, -.11f, 1.19f, 1.01f,
                        new int[] {0xffc2aabd, 0xffa890ac, 0xa37b6593, 0x007b6593},
                        new float[] {.02f, .46f, .72f, 1}),
                ellipse(b, .87f, 1.06f, 1f, .62f,
                        new int[] {0xff245478, 0xb3263b69, 0x00263b69},
                        new float[] {.02f, .55f, 1}),
                ellipse(b, -.08f, .75f, 1.05f, .62f,
                        new int[] {0xd9724266, 0x00724266}, new float[] {0, 1})
            };
        } else {
            base = 0xff242450;
            layers = new Shader[] {
                ellipse(b, .21f, -.18f, .76f, 1.50f,
                        new int[] {0xffc1a9be, 0xffb29cb6, 0xd68f789d, 0x008f789d},
                        new float[] {.02f, .34f, .54f, .86f}),
                ellipse(b, .70f, 1.21f, .69f, .76f,
                        new int[] {0xff165478, 0xd6264e7c, 0x00264e7c},
                        new float[] {0, .50f, 1}),
                ellipse(b, .03f, 1.12f, .65f, .80f,
                        new int[] {0xff664060, 0xd96f4269, 0x006f4269},
                        new float[] {.08f, .54f, 1})
            };
        }
    }

    private static Shader ellipse(Rect b, float cx, float cy, float rx, float ry,
            int[] colors, float[] stops) {
        RadialGradient gradient = new RadialGradient(0, 0, 1, colors, stops, Shader.TileMode.CLAMP);
        Matrix transform = new Matrix();
        transform.setScale(rx * b.width(), ry * b.height());
        transform.postTranslate(b.left + cx * b.width(), b.top + cy * b.height());
        gradient.setLocalMatrix(transform);
        return gradient;
    }

    @Override public void draw(Canvas canvas) {
        Rect b = getBounds();
        if (b.isEmpty() || alpha == 0) return;
        int layer = -1;
        if (alpha < 255 || filter != null) {
            composite.setAlpha(alpha);
            composite.setColorFilter(filter);
            layer = canvas.saveLayer(b.left, b.top, b.right, b.bottom, composite);
        }
        paint.setColor(base);
        paint.setShader(null);
        canvas.drawRect(b, paint);
        paint.setColor(0xffffffff);
        for (Shader gradient : layers) {
            paint.setShader(gradient);
            canvas.drawRect(b, paint);
        }
        if (layer != -1) canvas.restoreToCount(layer);
    }

    @Override public void setAlpha(int value) {
        alpha = Math.max(0, Math.min(255, value));
        invalidateSelf();
    }

    @Override public int getAlpha() { return alpha; }

    @Override public void setColorFilter(ColorFilter value) {
        filter = value;
        invalidateSelf();
    }

    @Override public ColorFilter getColorFilter() { return filter; }

    @Override public int getOpacity() {
        return alpha == 255 && filter == null ? PixelFormat.OPAQUE : PixelFormat.TRANSLUCENT;
    }
}
