package dev.warage.padcast;

import android.content.Context;
import android.widget.LinearLayout;

/** Fill the space left after insets, parent padding and margins, up to a tablet width cap. */
class CappedLinearLayout extends LinearLayout {
  private final int maxWidthDp;

  CappedLinearLayout(Context context, int maxWidthDp) {
    super(context);
    this.maxWidthDp = maxWidthDp;
  }

  @Override
  protected void onMeasure(int widthSpec, int heightSpec) {
    int cap = Math.round(maxWidthDp * getResources().getDisplayMetrics().density);
    int width =
        MeasureSpec.getMode(widthSpec) == MeasureSpec.UNSPECIFIED
            ? cap
            : Math.min(cap, MeasureSpec.getSize(widthSpec));
    super.onMeasure(MeasureSpec.makeMeasureSpec(width, MeasureSpec.EXACTLY), heightSpec);
  }
}
