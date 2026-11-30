package net.oxog.phonebox.legacy;

import android.content.Context;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.LinearLayout;

/**
 * Container for buttons, horizontal (row) or vertical (list). Adds a consistent gap between adjacent
 * buttons and between stacked rows, while preserving larger explicit margins.
 */
final class ButtonRow extends LinearLayout {
    private final int spacing;
    ButtonRow(Context context) { super(context); spacing = (int)(6 * getResources().getDisplayMetrics().density + .5f); }
    @Override protected void onMeasure(int widthSpec, int heightSpec) {
        boolean horizontal = getOrientation() == HORIZONTAL;
        for (int i = 0; i < getChildCount() - 1; i++) {
            View child = getChildAt(i), next = getChildAt(i + 1);
            if (child.getVisibility() == GONE || next.getVisibility() == GONE || !(child instanceof Button || next instanceof Button)) continue;
            LayoutParams params = (LayoutParams) child.getLayoutParams();
            if (horizontal && params.rightMargin < spacing) params.rightMargin = spacing;
            if (!horizontal && params.bottomMargin < spacing) params.bottomMargin = spacing;
        }
        spaceFromPreviousRow();
        super.onMeasure(widthSpec, heightSpec);
    }
    /** A row stacked under another button row (or button) in a vertical parent gets the same gap. */
    private void spaceFromPreviousRow() {
        if (!(getParent() instanceof LinearLayout) || ((LinearLayout) getParent()).getOrientation() != VERTICAL) return;
        if (!(getLayoutParams() instanceof LinearLayout.LayoutParams)) return;
        ViewGroup parent = (ViewGroup) getParent(); View previous = null;
        for (int i = parent.indexOfChild(this) - 1; i >= 0 && previous == null; i--) if (parent.getChildAt(i).getVisibility() != GONE) previous = parent.getChildAt(i);
        if (!(previous instanceof ButtonRow || previous instanceof Button)) return;
        LinearLayout.LayoutParams params = (LinearLayout.LayoutParams) getLayoutParams();
        if (params.topMargin < spacing) params.topMargin = spacing;
    }
}
