package net.oxog.phonebox.legacy;

import android.view.View;
import android.view.ViewGroup;

/** Wraps children onto lines like CSS flex-wrap; children that do not fit in maxLines are hidden. */
final class FlowRow extends ViewGroup {
    private final int gap, maxLines;
    FlowRow(android.content.Context c, int gap, int maxLines) { super(c); this.gap = gap; this.maxLines = maxLines; }
    @Override protected void onMeasure(int ws, int hs) {
        int width = MeasureSpec.getSize(ws), x = 0, lines = 1, lineH = 0, total = 0;
        for (int i = 0; i < getChildCount(); i++) { View v = getChildAt(i); v.measure(MeasureSpec.makeMeasureSpec(width, MeasureSpec.AT_MOST), MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED));
            if (x > 0 && x + v.getMeasuredWidth() > width) { lines++; x = 0; total += lineH + gap; lineH = 0; }
            boolean fits = lines <= maxLines; v.setTag(fits ? null : "hidden"); if (fits) { x += v.getMeasuredWidth() + gap; lineH = Math.max(lineH, v.getMeasuredHeight()); } }
        setMeasuredDimension(width, total + lineH);
    }
    @Override protected void onLayout(boolean changed, int l, int t, int r, int b) {
        int width = r - l, x = 0, y = 0, lineH = 0;
        for (int i = 0; i < getChildCount(); i++) { View v = getChildAt(i); if ("hidden".equals(v.getTag())) { v.layout(0, 0, 0, 0); continue; }
            if (x > 0 && x + v.getMeasuredWidth() > width) { x = 0; y += lineH + gap; lineH = 0; }
            v.layout(x, y, x + v.getMeasuredWidth(), y + v.getMeasuredHeight()); x += v.getMeasuredWidth() + gap; lineH = Math.max(lineH, v.getMeasuredHeight()); }
    }
}
