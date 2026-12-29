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

  abstract void apply(boolean twoColumns, boolean scrollHeader);
}
