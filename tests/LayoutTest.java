package dev.warage.padcast;

public final class LayoutTest {
  private static void check(
      int w, int h, int vw, int vh, boolean crop, int expectedW, int expectedH) {
    VideoLayout v = new VideoLayout(w, h, vw, vh, crop);
    if (v.width != expectedW || v.height != expectedH)
      throw new AssertionError(v.width + "x" + v.height);
  }

  public static void main(String[] args) {
    check(1280, 720, 1080, 1920, false, 405, 720);
    check(1280, 720, 1080, 1920, true, 1280, 2276);
    check(720, 1280, 1920, 1080, false, 720, 405);
    check(720, 1280, 1920, 1080, true, 2276, 1280);
    check(800, 600, 640, 480, true, 800, 600);
    check(1, 1, 1080, 2400, false, 1, 1);
    System.out.println("Video layout PASS");
  }
}
