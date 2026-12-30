package dev.warage.padcast;

final class VideoLayout {
  final int width, height;

  // Use the source dimensions, not the letterboxed surface in the previous PiP window.
  static int pipAspect(int videoWidth, int videoHeight) {
    double ratio = Math.max(0.42, Math.min(2.38, (double) videoWidth / videoHeight));
    return (int) Math.round(ratio * 1000);
  }

  VideoLayout(int w, int h, int videoWidth, int videoHeight, boolean crop) {
    double x = (double) w / videoWidth, y = (double) h / videoHeight;
    double scale = crop ? Math.max(x, y) : Math.min(x, y);
    width = Math.max(1, (int) Math.round(videoWidth * scale));
    height = Math.max(1, (int) Math.round(videoHeight * scale));
  }
}
