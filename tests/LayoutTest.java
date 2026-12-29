package dev.warage.padcast;

public final class LayoutTest {
  private static void check(
      int w, int h, int vw, int vh, boolean crop, int expectedW, int expectedH) {
    VideoLayout v = new VideoLayout(w, h, vw, vh, crop);
    if (v.width != expectedW || v.height != expectedH)
      throw new AssertionError(v.width + "x" + v.height);
  }

  private static void checkPip(int vw, int vh, int expected) {
    int actual = VideoLayout.pipAspect(vw, vh);
    if (actual != expected) throw new AssertionError(vw + "x" + vh + " -> " + actual);
  }

  private static void checkResize() {
    StringBuilder changes = new StringBuilder();
    HomeLayout home =
        new HomeLayout() {
          @Override
          void apply(boolean wide, boolean shortWindow) {
            changes.append(wide ? '2' : '1').append(shortWindow ? 'S' : 'F');
          }
        };
    home.resize(320, 640);
    for (int w = 320; w <= 719; w++) home.resize(w, 361);
    home.resize(720, 361);
    home.resize(1080, 720);
    home.resize(720, 360);
    home.resize(720, 240);
    home.resize(719, 360);
    home.resize(320, 361);
    home.resize(840, 320);
    if (!"1F2F2S1S1F2S".contentEquals(changes)) throw new AssertionError(changes);
  }

  private static void checkStreamKey() {
    // Nine monospace cells including the gap. Keep both groups intact in a narrow pane.
    if (HomeLayout.keyTextSize(243, 48, 324, 144) != 36
        || HomeLayout.keyTextSize(242, 48, 324, 144) != 48
        || HomeLayout.keyTextSize(120, 48, 324, 144) != 40
        || HomeLayout.keyTextSize(400, 48, 324, 144) != 48)
      throw new AssertionError("Stream key wrapping or size restoration");
    for (float preferred : new float[] {32, 48, 64, 96, 128}) {
      float group = preferred * 2.41f, line = preferred * 5.42f;
      for (int width = 60; width <= 1200; width++) {
        float size = HomeLayout.keyTextSize(width, preferred, line, group);
        if (size > preferred || size <= 0 || group * size / preferred > width + .001f)
          throw new AssertionError("Clipped key group at width " + width);
        if (width >= line * .75f && line * size / preferred > width + .001f)
          throw new AssertionError("Unnecessary wrap at width " + width);
      }
    }
  }

  public static void main(String[] args) {
    checkStreamKey();
    checkResize();
    checkPip(1920, 1080, 1778);
    checkPip(1080, 1920, 563);
    checkPip(720, 1280, 563);
    checkPip(1280, 720, 1778);
    checkPip(1080, 1080, 1000);
    checkPip(720, 1920, 420);
    checkPip(1920, 720, 2380);
    // A portrait stream must remain fully visible until the landscape window resizes.
    check(320, 180, 1080, 1920, false, 101, 180);
    check(180, 320, 1080, 1920, false, 180, 320);
    check(1280, 720, 1080, 1920, false, 405, 720);
    check(1280, 720, 1080, 1920, true, 1280, 2276);
    check(720, 1280, 1920, 1080, false, 720, 405);
    check(720, 1280, 1920, 1080, true, 2276, 1280);
    check(800, 600, 640, 480, true, 800, 600);
    check(1, 1, 1080, 2400, false, 1, 1);
    System.out.println("Video layout PASS");
  }
}
