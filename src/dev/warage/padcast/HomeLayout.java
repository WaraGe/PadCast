package dev.warage.padcast;

/** Only change the home view hierarchy when a window crosses a layout boundary. */
abstract class HomeLayout {
  private boolean initialized, wide, shortWindow;

  final void resize(int widthDp, int heightDp) {
    boolean twoColumns = widthDp >= 720;
    boolean scrollHeader = heightDp <= 360;
    if (initialized && wide == twoColumns && shortWindow == scrollHeader) return;
    initialized = true;
    wide = twoColumns;
    shortWindow = scrollHeader;
    apply(wide, shortWindow);
  }

  // Keep one line if it needs only a small reduction. Otherwise let the two four-digit
  // groups wrap at the space instead of shrinking an enlarged accessibility font to fit.
  static float keyTextSize(int width, float preferred, float lineWidth, float groupWidth) {
    if (width <= 0 || width >= lineWidth) return preferred;
    float scale = width / lineWidth;
    if (scale < 0.75f) scale = Math.min(1f, width / groupWidth);
    return Math.max(1f, preferred * scale);
  }

  abstract void apply(boolean twoColumns, boolean scrollHeader);
}
