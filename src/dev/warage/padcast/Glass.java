package dev.warage.padcast;

import android.content.Context;
import android.graphics.*;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.StateListDrawable;
import android.view.View;

/** Shared geometry for nested surfaces and the two floating controls. */
final class Glass {
  static final int OUTER = 28, PAD = 16, INNER = OUTER - PAD;

  private Glass() {}

  private static GradientDrawable gradient(Context context, int radius, int stroke, int... colors) {
    float d = context.getResources().getDisplayMetrics().density;
    GradientDrawable g = new GradientDrawable(GradientDrawable.Orientation.TL_BR, colors);
    g.setCornerRadius(radius * d);
    if (stroke != 0) g.setStroke(Math.max(1, Math.round(d)), stroke);
    return g;
  }

  private static GradientDrawable surface(Context context, boolean accent) {
    return accent
        ? gradient(context, INNER, 0, 0xff96f4db, 0xff78e9d2)
        : gradient(context, INNER, 0x24506a98, 0xfff7f9fc, 0xffedf2f9);
  }

  static StateListDrawable control(Context context, boolean accent) {
    StateListDrawable states = new StateListDrawable();
    GradientDrawable focused = surface(context, accent);
    focused.setStroke(Math.round(3 * context.getResources().getDisplayMetrics().density), 0xff214b91);
    states.addState(new int[] {android.R.attr.state_focused}, focused);
    states.addState(new int[0], surface(context, accent));
    return states;
  }

  static GradientDrawable panel(Context context, int radius) {
    return gradient(context, radius, 0xe6ffffff, 0xfaffffff, 0xf2e9f0fc);
  }

  static void card(View view, boolean feature) {
    Context c = view.getContext();
    view.setBackground(
        feature
            ? gradient(c, OUTER, 0, 0xff344d89, 0xff253e73, 0xff203665)
            : gradient(c, OUTER, 0, 0xffffffff, 0xfffcfdff));
    view.setElevation(6 * c.getResources().getDisplayMetrics().density);
    view.setOutlineAmbientShadowColor(0xff96a6c3);
    view.setOutlineSpotShadowColor(0xff93a5c4);
  }

  static void toggle(View view) {
    view.setBackground(control(view.getContext(), false));
    int x = Math.round(PAD * view.getResources().getDisplayMetrics().density);
    view.setPadding(x, x / 2, x, x / 2);
  }
}
