package app.morphe.extension.swiftkey;

import android.content.Context;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;

/**
 * The toolbar as a horizontally scrolling row. SwiftKey lays its item views out in one ConstraintLayout
 * chain; this takes them over: an optional item pinned to the left edge, the scrolling items, and More
 * options pinned to the right edge. Each item gets the same width, as in SwiftKey's chain.
 */
final class ToolbarStrip extends ViewGroup {
    private static int savedScroll;
    private final int padding;
    private final int iconSize;
    private final int visible;
    private final FrameLayout start;
    private final FrameLayout end;
    private final HorizontalScrollView scroller;
    private final LinearLayout row;

    ToolbarStrip(Context context, int padding, int iconSize, int visible) {
        super(context);
        this.padding = padding;
        this.iconSize = iconSize;
        this.visible = visible;
        start = new FrameLayout(context);
        end = new FrameLayout(context);
        scroller = new HorizontalScrollView(context);
        scroller.setHorizontalScrollBarEnabled(false);
        scroller.setHorizontalFadingEdgeEnabled(true);
        scroller.setFillViewport(true);
        row = new LinearLayout(context);
        row.setOrientation(LinearLayout.HORIZONTAL);
        scroller.addView(row, new FrameLayout.LayoutParams(-2, -1));
        scroller.setOnScrollChangeListener((view, x, y, oldX, oldY) -> savedScroll = x);
        addView(start);
        addView(scroller);
        addView(end);
    }

    private FrameLayout cell(View item) {
        FrameLayout cell = new FrameLayout(getContext());
        cell.addView(item, new FrameLayout.LayoutParams(iconSize, iconSize, Gravity.CENTER));
        return cell;
    }

    void pinStart(View item) { start.addView(item, new FrameLayout.LayoutParams(iconSize, iconSize, Gravity.CENTER)); }
    void pinEnd(View item) { end.addView(item, new FrameLayout.LayoutParams(iconSize, iconSize, Gravity.CENTER)); }
    void add(View item) { row.addView(cell(item), new LinearLayout.LayoutParams(0, -1)); }

    /** Items that fit without scrolling: the chosen number, or as many as SwiftKey's 48 dp rule allows. */
    private int slots(int inner) {
        if (visible > 0) return visible;
        return Math.max(2, (int) (inner / (48f * getResources().getDisplayMetrics().density)));
    }

    @Override protected void onMeasure(int widthSpec, int heightSpec) {
        int width = MeasureSpec.getSize(widthSpec);
        int height = MeasureSpec.getSize(heightSpec);
        int inner = Math.max(0, width - 2 * padding);
        int fixed = (start.getChildCount() > 0 ? 1 : 0) + (end.getChildCount() > 0 ? 1 : 0);
        int total = fixed + row.getChildCount();
        int cell = inner / Math.max(1, Math.min(total, slots(inner)));
        int scrollWidth = Math.max(0, inner - fixed * cell);
        int inRow = row.getChildCount() > 0 && row.getChildCount() * cell < scrollWidth
            ? scrollWidth / row.getChildCount() : cell;
        int icon = Math.max(0, Math.min(iconSize, Math.min(height, Math.min(cell, inRow))));
        for (int i = 0; i < row.getChildCount(); i++) {
            View child = row.getChildAt(i);
            child.getLayoutParams().width = inRow;
            View item = ((ViewGroup) child).getChildAt(0);
            if (item != null) item.getLayoutParams().width = item.getLayoutParams().height = icon;
        }
        for (FrameLayout pinned : new FrameLayout[]{start, end}) {
            if (pinned.getChildCount() > 0)
                pinned.getChildAt(0).getLayoutParams().width = pinned.getChildAt(0).getLayoutParams().height = icon;
        }
        int exactHeight = MeasureSpec.makeMeasureSpec(height, MeasureSpec.EXACTLY);
        int cellSpec = MeasureSpec.makeMeasureSpec(cell, MeasureSpec.EXACTLY);
        start.measure(start.getChildCount() > 0 ? cellSpec : MeasureSpec.makeMeasureSpec(0, MeasureSpec.EXACTLY), exactHeight);
        end.measure(end.getChildCount() > 0 ? cellSpec : MeasureSpec.makeMeasureSpec(0, MeasureSpec.EXACTLY), exactHeight);
        scroller.measure(MeasureSpec.makeMeasureSpec(scrollWidth, MeasureSpec.EXACTLY), exactHeight);
        setMeasuredDimension(width, height);
    }

    @Override protected void onLayout(boolean changed, int left, int top, int right, int bottom) {
        int height = bottom - top;
        int x = padding;
        start.layout(x, 0, x + start.getMeasuredWidth(), height);
        x += start.getMeasuredWidth();
        scroller.layout(x, 0, x + scroller.getMeasuredWidth(), height);
        int endLeft = right - left - padding - end.getMeasuredWidth();
        end.layout(endLeft, 0, endLeft + end.getMeasuredWidth(), height);
        if (changed && savedScroll > 0) scroller.post(() -> scroller.scrollTo(savedScroll, 0));
    }
}
