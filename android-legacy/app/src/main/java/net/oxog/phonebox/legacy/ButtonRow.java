package net.oxog.phonebox.legacy;

import android.content.Context;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;

/** Adds consistent spacing around adjacent controls while preserving explicit margins. */
final class ButtonRow extends LinearLayout {
    private final int spacing;
    ButtonRow(Context context) { super(context); spacing = (int)(6 * getResources().getDisplayMetrics().density + .5f); }
    @Override protected void onMeasure(int widthSpec, int heightSpec) {
        if (getOrientation() == HORIZONTAL) {
            for (int i = 0; i < getChildCount() - 1; i++) {
                View child = getChildAt(i), next = getChildAt(i + 1);
                if (child.getVisibility() == GONE || next.getVisibility() == GONE || !(child instanceof Button || next instanceof Button)) continue;
                LayoutParams params = (LayoutParams) child.getLayoutParams();
                if (params.rightMargin < spacing) params.rightMargin = spacing;
            }
        }
        super.onMeasure(widthSpec, heightSpec);
    }
}
