package dev.warage.padcast;

import android.content.Context;
import android.graphics.*;
import android.graphics.drawable.*;
import android.view.View;

/** Layered translucent surfaces. No screenshots of the video or per-frame blur passes. */
final class Glass {
  private Glass() {}

  static GradientDrawable surface(Context context, int radius, boolean accent) {
    float d = context.getResources().getDisplayMetrics().density;
    GradientDrawable g =
        new GradientDrawable(
            GradientDrawable.Orientation.TL_BR,
            accent
                ? new int[] {0xffb7fff3, 0xff69e1d5, 0xff7bc7ee}
                : new int[] {0x383f6787, 0x202e446f, 0x33554487});
    g.setCornerRadius(radius * d);
    g.setStroke(Math.max(1, Math.round(d)), accent ? 0xbfffffff : 0x38c2e6ff);
    return g;
  }

  static GradientDrawable panel(Context context, int radius) {
    GradientDrawable g = surface(context, radius, false);
    g.setColors(new int[] {0xef293c55, 0xf019243b, 0xef24233f});
    return g;
  }

  static void toggle(View view) {
    view.setBackground(surface(view.getContext(), 20, false));
    int x = Math.round(16 * view.getResources().getDisplayMetrics().density);
    view.setPadding(x, x / 2, x, x / 2);
  }

  static final class Sky extends Drawable {
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private Shader top, bottom;

    @Override
    protected void onBoundsChange(Rect b) {
      float w = b.width(), h = b.height();
      if (w <= 0 || h <= 0) return;
      float radius = Math.max(w, h) * .73f;
      top =
          new RadialGradient(
              w * .03f, h * .05f, radius, 0x663090a4, 0x00205d85, Shader.TileMode.CLAMP);
      bottom =
          new RadialGradient(
              w * .93f, h * .94f, radius, 0x665948b4, 0x00232455, Shader.TileMode.CLAMP);
    }

    @Override
    public void draw(Canvas c) {
      c.drawColor(0xff080f20);
      paint.setShader(top);
      c.drawRect(getBounds(), paint);
      paint.setShader(bottom);
      c.drawRect(getBounds(), paint);
    }

    @Override
    public void setAlpha(int alpha) {
      paint.setAlpha(alpha);
      invalidateSelf();
    }

    @Override
    public void setColorFilter(ColorFilter f) {
      paint.setColorFilter(f);
      invalidateSelf();
    }

    @Override
    public int getOpacity() {
      return PixelFormat.OPAQUE;
    }
  }
}
