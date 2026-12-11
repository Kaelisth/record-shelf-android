package studio.shelf.player;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.view.View;

/** Centered, tintable player symbol sized independently of its touch area. */
final class LyricButton extends View {
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path outline = new Path();
    private final Path filled = new Path();
    private String symbol;
    private float iconSize;
    private int tint = Color.WHITE;
    private int tileColor;
    private float tileRadius;
    private float tileSize;

    public LyricButton(Context context, String icon) {
        super(context);
        iconSize = 22 * getResources().getDisplayMetrics().density;
        paint.setStrokeCap(Paint.Cap.ROUND);
        paint.setStrokeJoin(Paint.Join.ROUND);
        paint.setStrokeWidth(1.7f);
        setClickable(true);
        setFocusable(true);
        setSymbol(icon);
    }

    public void setSymbol(String name) {
        if (name == null) name = "";
        if (name.equals(symbol)) return;
        symbol = name;
        outline.reset();
        filled.reset();
        makeSymbol();
        invalidate();
    }

    public void setIconSize(float pixels) {
        iconSize = Math.max(0, pixels);
        invalidate();
    }

    public void setTint(int color) {
        tint = color;
        invalidate();
    }

    public void setTile(int color, float cornerRadiusPx, float sidePx) {
        tileColor = color;
        tileRadius = Math.max(0, cornerRadiusPx);
        tileSize = Math.max(0, sidePx);
        invalidate();
    }

    @Override
    public CharSequence getAccessibilityClassName() {
        return android.widget.Button.class.getName();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        float available = Math.min(getWidth(), getHeight());
        float centerX = getWidth() * .5f;
        float centerY = getHeight() * .5f;
        if (tileColor != 0 && tileSize > 0) {
            float half = .5f * Math.min(tileSize, available);
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(tileColor);
            canvas.drawRoundRect(centerX - half, centerY - half,
                    centerX + half, centerY + half, tileRadius, tileRadius, paint);
        }
        // The handle is a wide, low capsule and may use the full view width.
        float size = "handle".equals(symbol)
                ? Math.min(iconSize, getWidth()) : Math.min(iconSize, available);
        if (size <= 0) return;
        canvas.save();
        canvas.translate(centerX - size / 2f, centerY - size / 2f);
        canvas.scale(size / 24f, size / 24f);
        paint.setColor(tint);
        paint.setStyle(Paint.Style.FILL);
        canvas.drawPath(filled, paint);
        paint.setStyle(Paint.Style.STROKE);
        canvas.drawPath(outline, paint);
        canvas.restore();
    }

    private static void points(Path p, float... coordinates) {
        p.moveTo(coordinates[0], coordinates[1]);
        for (int i = 2; i < coordinates.length; i += 2) {
            p.lineTo(coordinates[i], coordinates[i + 1]);
        }
    }

    private void skipButton(boolean reverse) {
        filled.moveTo(2, 5.6f);
        filled.quadTo(2, 4.6f, 3, 5.15f);
        filled.lineTo(12, 10.55f);
        filled.lineTo(12, 5.6f);
        filled.quadTo(12, 4.6f, 13, 5.15f);
        filled.lineTo(22.6f, 11.1f);
        filled.quadTo(23.85f, 12, 22.6f, 12.9f);
        filled.lineTo(13, 18.85f);
        filled.quadTo(12, 19.4f, 12, 18.4f);
        filled.lineTo(12, 13.45f);
        filled.lineTo(3, 18.85f);
        filled.quadTo(2, 19.4f, 2, 18.4f);
        filled.close();
        if (reverse) {
            android.graphics.Matrix reflection = new android.graphics.Matrix();
            reflection.setScale(-1, 1, 12, 12);
            filled.transform(reflection);
        }
    }

    private void makeSymbol() {
        switch (symbol) {
            case "play":
                filled.moveTo(7, 4.8f);
                filled.quadTo(7, 3.3f, 8.5f, 3.94f);
                filled.lineTo(20.5f, 11.14f);
                filled.quadTo(21.75f, 12, 20.5f, 12.86f);
                filled.lineTo(8.5f, 20.06f);
                filled.quadTo(7, 20.7f, 7, 19.2f);
                filled.close();
                break;
            case "pause":
                filled.addRect(5, 3, 10, 21, Path.Direction.CW);
                filled.addRect(14, 3, 19, 21, Path.Direction.CW);
                break;
            case "prev": skipButton(true); break;
            case "next": skipButton(false); break;
            case "shuffle":
                points(outline, 3,7, 5,7);
                outline.cubicTo(10,7, 13,17, 18,17);
                outline.lineTo(21,17);
                points(outline,18,14, 21,17, 18,20);
                points(outline,3,17, 5,17);
                outline.cubicTo(7.3f,17, 9,14.5f, 10.7f,12);
                outline.moveTo(14,8.5f);
                outline.cubicTo(15.5f,7, 17,7, 18,7);
                outline.lineTo(21,7);
                points(outline,18,4, 21,7, 18,10);
                break;
            case "repeat":
            case "repeatOne":
                points(outline,16,2.8f, 19.2f,6.1f, 16,9.4f);
                outline.moveTo(3.7f,11);
                outline.quadTo(3.7f,6.1f,8.5f,6.1f);
                outline.lineTo(19,6.1f);
                points(outline,8,21.2f, 4.8f,17.9f, 8,14.6f);
                outline.moveTo(20.3f,13);
                outline.quadTo(20.3f,17.9f,15.5f,17.9f);
                outline.lineTo(5,17.9f);
                if ("repeatOne".equals(symbol)) points(outline,10.5f,11.3f, 12.4f,10, 12.4f,14.6f);
                break;
            case "star":
                points(filled,12,1.6f,15.1f,8.15f,22.3f,9.11f,17.02f,14.13f,
                    18.37f,21.33f,12,17.82f,5.63f,21.33f,6.98f,14.13f,1.7f,9.11f,8.9f,8.15f);
                filled.close();
                break;
            case "more":
                for (int x=4; x<=20; x+=8) filled.addCircle(x,12,2.1f,Path.Direction.CW);
                break;
            case "volume":
            case "mute":
                points(outline,3,9, 7,9, 12,5, 12,19, 7,15, 3,15);
                outline.close();
                if ("volume".equals(symbol)) {
                    outline.moveTo(15,8);
                    outline.cubicTo(17.2f,10, 17.2f,14, 15,16);
                    outline.moveTo(18,5);
                    outline.cubicTo(22,8.5f, 22,15.5f, 18,19);
                } else {
                    points(outline,16,9, 21,15);
                    points(outline,21,9, 16,15);
                }
                break;
            case "queue":
                points(outline,4,6, 20,6);
                points(outline,4,11, 20,11);
                points(outline,4,16, 12,16);
                points(outline,16,15, 21,18, 16,21);
                outline.close();
                break;
            case "lyrics":
                outline.moveTo(6,4); outline.lineTo(18,4);
                outline.quadTo(21,4,21,7); outline.lineTo(21,16);
                outline.quadTo(21,19,18,19);
                outline.lineTo(13,19); outline.lineTo(8.5f,22); outline.lineTo(8.5f,19);
                outline.lineTo(6,19); outline.quadTo(3,19,3,16);
                outline.lineTo(3,7); outline.quadTo(3,4,6,4); outline.close();
                points(outline,8,9, 8,12, 10,10); points(outline,13,9, 13,12, 15,10);
                break;
            case "sliders":
                points(outline,3,7,6,7); points(outline,11,7,21,7);
                points(outline,3,17,13,17); points(outline,18,17,21,17);
                outline.addCircle(8.5f,7,2.5f,Path.Direction.CW);
                outline.addCircle(15.5f,17,2.5f,Path.Direction.CW);
                break;
            case "minus":
            case "plus":
                points(outline,5,12,19,12);
                if ("plus".equals(symbol)) points(outline,12,5,12,19);
                break;
            case "copy":
                outline.addRoundRect(8,8,21,21,2,2,Path.Direction.CW);
                outline.moveTo(16,5);
                outline.quadTo(16,3,14,3); outline.lineTo(5,3);
                outline.quadTo(3,3,3,5); outline.lineTo(3,14); outline.quadTo(3,16,5,16);
                break;
            case "handle":
                filled.addRoundRect(0,11.2f,24,12.8f,.8f,.8f,Path.Direction.CW);
                break;
            default: break;
        }
    }
}
