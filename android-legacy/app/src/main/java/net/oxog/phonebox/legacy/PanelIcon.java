package net.oxog.phonebox.legacy;

import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.drawable.Drawable;

/** Small line icons drawn locally on Android 2.3. */
final class PanelIcon extends Drawable {
    private final String kind;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);

    PanelIcon(String kind, int color, int size) {
        this.kind = kind; paint.setColor(color); paint.setStrokeWidth(1.6f);
        paint.setStrokeCap(Paint.Cap.ROUND); paint.setStrokeJoin(Paint.Join.ROUND);
        setBounds(0, 0, size, size);
    }
    @Override public void draw(Canvas canvas) {
        canvas.save(); canvas.translate(getBounds().left, getBounds().top);
        canvas.scale(getBounds().width() / 24f, getBounds().height() / 24f);
        paint.setStyle(Paint.Style.STROKE);
        if (kind.equals("back") || kind.equals("forward")) { boolean back = kind.equals("back"); float a = back ? 15 : 9, b = back ? 9 : 15; canvas.drawLine(a, 5, b, 12, paint); canvas.drawLine(b, 12, a, 19, paint); }
        else if (kind.equals("warning")) { Path path = new Path(); path.moveTo(12, 3); path.lineTo(22, 21); path.lineTo(2, 21); path.close(); canvas.drawPath(path, paint); canvas.drawLine(12, 9, 12, 14, paint); canvas.drawPoint(12, 17, paint); }
        else if (kind.equals("weather-sun")) { canvas.drawCircle(12, 12, 5, paint); for (int i = 0; i < 8; i++) { double a = i * Math.PI / 4; canvas.drawLine(12 + (float)Math.cos(a) * 7, 12 + (float)Math.sin(a) * 7, 12 + (float)Math.cos(a) * 10, 12 + (float)Math.sin(a) * 10, paint); } }
        else if (kind.equals("weather-cloud") || kind.equals("weather-rain") || kind.equals("weather-snow") || kind.equals("weather-thunder") || kind.equals("weather-partly")) {
            if (kind.equals("weather-partly")) { canvas.drawCircle(8, 8, 3.5f, paint); for (int i = 0; i < 8; i++) { double a = i * Math.PI / 4; if (a > 0.2 && a < 1.4) continue; canvas.drawLine(8 + (float)Math.cos(a) * 5.5f, 8 + (float)Math.sin(a) * 5.5f, 8 + (float)Math.cos(a) * 7.5f, 8 + (float)Math.sin(a) * 7.5f, paint); } canvas.save(); canvas.translate(2, 3); canvas.scale(.9f, .9f); }
            Path cloud = new Path(); cloud.moveTo(5, 17); cloud.cubicTo(1, 17, 1, 11, 6, 11); cloud.cubicTo(7, 5, 16, 5, 18, 11); cloud.cubicTo(23, 10, 24, 17, 19, 17); cloud.close(); canvas.drawPath(cloud, paint);
            if (kind.equals("weather-partly")) canvas.restore();
            if (kind.equals("weather-rain") || kind.equals("weather-snow")) { canvas.drawLine(8, 19, 7, 22, paint); canvas.drawLine(13, 19, 12, 22, paint); canvas.drawLine(18, 19, 17, 22, paint); }
            if (kind.equals("weather-thunder")) { Path bolt = new Path(); bolt.moveTo(13, 15); bolt.lineTo(10, 19.5f); bolt.lineTo(13.5f, 19.5f); bolt.lineTo(11, 23.5f); canvas.drawPath(bolt, paint); }
        }
        else if (kind.equals("weather-fog")) { canvas.drawLine(4, 8, 20, 8, paint); canvas.drawLine(2, 12, 22, 12, paint); canvas.drawLine(5, 16, 19, 16, paint); canvas.drawLine(8, 20, 16, 20, paint); }
        else if (kind.equals("weather-moon")) {
            // Crescent outline: the outer ring with a bite taken out, then the bite's edge drawn inside the ring.
            int layer = canvas.saveLayer(0, 0, 24, 24, null, Canvas.ALL_SAVE_FLAG); canvas.drawCircle(12, 12, 8, paint);
            Paint clear = new Paint(Paint.ANTI_ALIAS_FLAG); clear.setXfermode(new android.graphics.PorterDuffXfermode(android.graphics.PorterDuff.Mode.CLEAR)); canvas.drawCircle(16.5f, 8.5f, 7, clear);
            Path ring = new Path(); ring.addCircle(12, 12, 8, Path.Direction.CW); canvas.clipPath(ring); canvas.drawCircle(16.5f, 8.5f, 7, paint); canvas.restoreToCount(layer);
        }
        else if (kind.equals("clock")) { canvas.drawCircle(12, 12, 9, paint); canvas.drawLine(12, 6, 12, 12, paint); canvas.drawLine(12, 12, 16, 14, paint); }
        else if (kind.equals("media")) { canvas.drawLine(10, 6, 10, 18, paint); canvas.drawLine(10, 6, 19, 4, paint); canvas.drawLine(19, 4, 19, 16, paint); canvas.drawCircle(7, 18, 2.5f, paint); canvas.drawCircle(16, 16, 2.5f, paint); }
        else if (kind.equals("cpu") || kind.equals("gpu") || kind.equals("ram")) {
            canvas.drawRect(5, 6, 19, 18, paint);
            if (kind.equals("ram")) { for (int x = 8; x <= 16; x += 4) canvas.drawLine(x, 9, x, 14, paint); }
            else { canvas.drawRect(9, 9, 15, 15, paint); for (int p = 8; p <= 16; p += 4) { canvas.drawLine(p, 3, p, 6, paint); canvas.drawLine(p, 18, p, 21, paint); canvas.drawLine(2, p, 5, p, paint); canvas.drawLine(19, p, 22, p, paint); } }
        } else if (kind.equals("net")) { canvas.drawArc(new android.graphics.RectF(2, 3, 22, 23), 225, 90, false, paint); canvas.drawArc(new android.graphics.RectF(6, 7, 18, 19), 225, 90, false, paint); paint.setStyle(Paint.Style.FILL); canvas.drawCircle(12, 17, 1.5f, paint); }
        else if (kind.equals("pause")) { paint.setStyle(Paint.Style.FILL); canvas.drawRect(7, 5, 10, 19, paint); canvas.drawRect(14, 5, 17, 19, paint); }
        else { Path path = new Path(); boolean backwards = kind.equals("previous"); float a = backwards ? 16 : 8, b = backwards ? 7 : 17; path.moveTo(a, 5); path.lineTo(b, 12); path.lineTo(a, 19); path.close(); paint.setStyle(Paint.Style.FILL); canvas.drawPath(path, paint); if (kind.equals("previous") || kind.equals("next")) canvas.drawRect(backwards ? 5 : 18, 5, backwards ? 7 : 20, 19, paint); }
        canvas.restore();
    }
    @Override public void setAlpha(int alpha) { paint.setAlpha(alpha); }
    @Override public void setColorFilter(ColorFilter filter) { paint.setColorFilter(filter); }
    @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
}
