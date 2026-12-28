package dev.warage.padcast;

import android.content.Context;
import android.graphics.*;
import android.view.View;

/** Scalable device illustration for the idle receiver. */
final class MirrorArt extends View {
  private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
  private final Path wave = new Path();
  private final Shader display =
      new LinearGradient(
          86,
          14,
          221,
          104,
          new int[] {0xff799bef, 0xff6173d3, 0xff8a85eb},
          null,
          Shader.TileMode.CLAMP);
  private final Shader light =
      new LinearGradient(90, 46, 194, 104, 0x8871f6ea, 0x44e0d5ff, Shader.TileMode.CLAMP);

  MirrorArt(Context context) {
    super(context);
    setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
  }

  @Override
  protected void onDraw(Canvas c) {
    float scale = Math.min(getWidth() / 300f, getHeight() / 120f);
    c.save();
    c.translate((getWidth() - 300 * scale) / 2, (getHeight() - 120 * scale) / 2);
    c.scale(scale, scale);
    p.setStyle(Paint.Style.STROKE);
    p.setStrokeWidth(1);
    p.setColor(0x246faaff);
    for (int r = 72; r < 155; r += 24) c.drawCircle(158, 60, r, p);
    p.setStyle(Paint.Style.FILL);
    p.setColor(0x3403194e);
    c.drawRoundRect(90, 18, 237, 112, 14, 14, p);
    p.setColor(0xffd7e5ff);
    c.drawRoundRect(88, 10, 236, 106, 13, 13, p);
    p.setColor(0xff14275a);
    c.drawRoundRect(90, 12, 234, 104, 11, 11, p);
    screen(c, 94, 16, 136, 84);
    p.setColor(0xffeef6ff);
    c.drawRoundRect(61, 38, 108, 116, 9, 9, p);
    p.setColor(0xff172958);
    c.drawRoundRect(63, 40, 106, 114, 8, 8, p);
    screen(c, 66, 43, 37, 68);
    p.setColor(0xff182e5a);
    c.drawRoundRect(78, 45, 91, 48, 2, 2, p);
    p.setColor(0xffffffff);
    c.drawRoundRect(78, 106, 91, 108, 1, 1, p);
    p.setStrokeWidth(2.6f);
    p.setStrokeCap(Paint.Cap.ROUND);
    p.setStyle(Paint.Style.STROKE);
    for (int r = 7; r < 25; r += 7) c.drawArc(109 - r, 33 - r, 109 + r, 33 + r, 275, 73, false, p);
    c.restore();
  }

  private void screen(Canvas c, float x, float y, float w, float h) {
    p.setShader(display);
    c.drawRoundRect(x, y, x + w, y + h, 6, 6, p);
    wave.rewind();
    wave.moveTo(x, y + h * .7f);
    wave.cubicTo(x + w * .3f, y + h * .1f, x + w * .54f, y + h * .96f, x + w, y + h * .18f);
    wave.lineTo(x + w, y + h - 6);
    wave.quadTo(x + w, y + h, x + w - 6, y + h);
    wave.lineTo(x + 6, y + h);
    wave.quadTo(x, y + h, x, y + h - 6);
    wave.close();
    p.setShader(light);
    c.drawPath(wave, p);
    p.setShader(null);
  }
}
