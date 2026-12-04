package net.oxog.phonebox.legacy;

import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Shader;
import android.view.View;
import org.json.JSONArray;

/** The spectrum widget's LED bars (spectrum.js): the bridge sends the PC's 48 bands, this merges them into its own bars and animates the fall and the peak caps between frames. */
final class SpectrumBars extends View {
    private static final float[][] POS = { { 0, .55f, .72f, .88f, 1 }, { 0, .4f, .7f, 1 }, { 0, .45f, .75f, 1 }, { 0, .6f, 1 } };
    private static final int[][] COL = { { 0xff16a34a, 0xff84cc16, 0xfffacc15, 0xfff97316, 0xffef4444 }, { 0xff7f1d1d, 0xffdc2626, 0xfff97316, 0xfffde047 },
        { 0xff1e3a8a, 0xff2563eb, 0xff22d3ee, 0xfff0f9ff }, { 0xff145f56, 0xff2dd4bf, 0xffabeee5 } }; // classic, fire, ice, album (the original's default teal)
    private final int bars, color; private final boolean segmented, peaks, single; private final float fall, density;
    private final float[] stopAt; private final int[] stopColor;
    private final float[] level, peak, target, peakV; private final long[] peakAt;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private int[] ledColors = new int[0]; private LinearGradient gradient; private long last, lastFrame;

    SpectrumBars(android.content.Context c, int bars, String style, int color, boolean segmented, boolean peaks, String falloff, float density) {
        super(c); this.bars = Math.max(4, Math.min(48, bars)); this.color = color; this.segmented = segmented; this.peaks = peaks; this.density = density;
        single = "single".equals(style); int set = "fire".equals(style) ? 1 : "ice".equals(style) ? 2 : "album".equals(style) ? 3 : 0;
        stopAt = single ? new float[] { 0, 1 } : POS[set]; stopColor = single ? new int[] { color, color } : COL[set];
        fall = "slow".equals(falloff) ? 55 : "fast".equals(falloff) ? 200 : 110; // % of the height per second
        level = new float[this.bars]; peak = new float[this.bars]; target = new float[this.bars]; peakV = new float[this.bars]; peakAt = new long[this.bars];
    }

    /** One frame: the loudest band in each bar's range, like the original. */
    void feed(JSONArray src) {
        int n = src == null ? 0 : src.length();
        for (int i = 0; i < bars; i++) {
            float m = 0;
            if (n > 0) { int a = i * n / bars, b = Math.max(a + 1, (i + 1) * n / bars); for (int k = a; k < b && k < n; k++) m = Math.max(m, (float)src.optDouble(k, 0)); }
            target[i] = Math.max(0, Math.min(100, m));
        }
        lastFrame = android.os.SystemClock.elapsedRealtime(); invalidate();
    }

    private int mix(float f) {
        int i = 1; while (i < stopAt.length - 1 && stopAt[i] < f) i++;
        float t = Math.max(0, Math.min(1, (f - stopAt[i - 1]) / (stopAt[i] - stopAt[i - 1] == 0 ? 1 : stopAt[i] - stopAt[i - 1]))); int c0 = stopColor[i - 1], c1 = stopColor[i], out = 0xff000000;
        for (int s = 0; s <= 16; s += 8) { int a = c0 >> s & 255, b = c1 >> s & 255; out |= Math.round(a + (b - a) * t) << s; }
        return out;
    }

    @Override protected void onSizeChanged(int w, int h, int ow, int oh) {
        gradient = new LinearGradient(0, h, 0, 0, stopColor, stopAt, Shader.TileMode.CLAMP); ledColors = new int[0];
    }

    @Override protected void onDraw(Canvas canvas) {
        int w = getWidth(), h = getHeight(); if (w < 1 || h < 1) return;
        long now = android.os.SystemClock.elapsedRealtime(); float dt = last == 0 ? 0 : Math.min(.1f, (now - last) / 1000f); last = now;
        if (now - lastFrame > 3000) for (int i = 0; i < bars; i++) target[i] = 0; // no frames for a while: let everything fall
        boolean moving = false;
        for (int i = 0; i < bars; i++) {
            level[i] = target[i] >= level[i] ? target[i] : Math.max(target[i], level[i] - fall * dt);
            if (level[i] >= peak[i]) { peak[i] = level[i]; peakAt[i] = now; peakV[i] = 0; }
            else if (now - peakAt[i] > 450) { peakV[i] += 260 * dt; peak[i] = Math.max(level[i], peak[i] - peakV[i] * dt); }
            if (level[i] > .1f || peak[i] > .5f || target[i] > 0) moving = true;
        }
        int gap = Math.max(1, Math.round(w / (float)bars * .18f)); float bw = (w - gap * (bars - 1)) / (float)bars;
        int segH = Math.max(Math.round(2 * density), Math.round(h / 34f)), segGap = Math.max(1, Math.round(segH * .35f)), segs = segmented ? Math.max(4, (h + segGap) / (segH + segGap)) : 0;
        if (segmented && ledColors.length != segs) { ledColors = new int[segs]; for (int s = 0; s < segs; s++) ledColors[s] = mix((s + .5f) / segs); }
        paint.setStyle(Paint.Style.FILL); paint.setShader(null);
        for (int i = 0; i < bars; i++) {
            int x = Math.round(i * (bw + gap)), bwi = Math.max(1, Math.round(bw)); float v = level[i] / 100;
            if (segmented) {
                int lit = Math.round(v * segs);
                for (int s = 0; s < segs; s++) { paint.setColor(s < lit ? ledColors[s] : ledColors[s] & 0x00ffffff | 0x12000000); int y = h - (s + 1) * segH - s * segGap; canvas.drawRect(x, y, x + bwi, y + segH, paint); }
            } else if (v > 0) { paint.setShader(gradient); canvas.drawRect(x, h - v * h, x + bwi, h, paint); paint.setShader(null); }
            if (peaks && peak[i] > .5f) {
                paint.setColor(single ? color : 0xe6e2e8f0);
                if (segmented) { int s = Math.min(segs - 1, Math.round(peak[i] / 100 * segs)); int y = h - (s + 1) * segH - s * segGap; canvas.drawRect(x, y, x + bwi, y + segH, paint); }
                else { int cap = Math.max(Math.round(2 * density), Math.round(h / 60f)); float y = Math.max(0, h - peak[i] / 100 * h - cap); canvas.drawRect(x, y, x + bwi, y + cap, paint); }
            }
        }
        if (moving) postInvalidateDelayed(33); else last = 0;
    }
}
