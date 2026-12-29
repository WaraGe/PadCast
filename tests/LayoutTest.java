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

  public static void main(String[] args) {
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
