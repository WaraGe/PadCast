package dev.warage.padcast;

/** Resolve taps against the pressed tab and drags against the release position. */
final class TabGesture {
  private final int slop;
  private float downX, downY;
  private int pressed;
  private boolean dragging;

  TabGesture(int slop) {
    this.slop = slop;
  }

  void begin(float x, float y, int tab) {
    downX = x;
    downY = y;
    pressed = tab;
    dragging = false;
  }

  boolean dragging() {
    return dragging;
  }

  // A vertical scroll must not turn into a horizontal drag when the finger returns.
  boolean move(float x, float y) {
    if (!dragging) {
      float dx = Math.abs(x - downX), dy = Math.abs(y - downY);
      if (dy > slop && dy >= dx) return false;
      dragging = dx > slop;
    }
    return true;
  }

  int release(float x, float y, int width, int height, int tab) {
    if (x < -slop || x > width + slop || y < -slop || y > height + slop) return -1;
    // A fast swipe can end without an intermediate MOVE.
    if (!move(x, y)) return -1;
    return dragging ? tab : pressed;
  }
}
