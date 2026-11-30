package net.oxog.phonebox.legacy;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.drawable.Drawable;
import android.text.style.ImageSpan;

/** Keeps an inline icon centered on the text line, including icon-only buttons. */
final class CenteredIconSpan extends ImageSpan {
    CenteredIconSpan(Drawable icon) { super(icon); }
    @Override public int getSize(Paint paint, CharSequence text, int start, int end, Paint.FontMetricsInt metrics) {
        Drawable icon = getDrawable();
        if (metrics != null) {
            Paint.FontMetricsInt original = paint.getFontMetricsInt();
            int center = (original.ascent + original.descent) / 2, half = icon.getBounds().height() / 2;
            metrics.ascent = Math.min(original.ascent, center - half); metrics.descent = Math.max(original.descent, center + half);
            metrics.top = metrics.ascent; metrics.bottom = metrics.descent;
        }
        return icon.getBounds().width();
    }
    @Override public void draw(Canvas canvas, CharSequence text, int start, int end, float x, int top, int baseline, int bottom, Paint paint) {
        Drawable icon = getDrawable(); Paint.FontMetricsInt metrics = paint.getFontMetricsInt();
        canvas.save(); canvas.translate(x, baseline + (metrics.ascent + metrics.descent - icon.getBounds().height()) / 2); icon.draw(canvas); canvas.restore();
    }
}
