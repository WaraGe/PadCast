package dev.warage.padcast;

final class VideoLayout {
  final int width, height;

  VideoLayout(int w, int h, int videoWidth, int videoHeight, boolean crop) {
    double x = (double) w / videoWidth, y = (double) h / videoHeight;
    double scale = crop ? Math.max(x, y) : Math.min(x, y);
    width = Math.max(1, (int) Math.round(videoWidth * scale));
    height = Math.max(1, (int) Math.round(videoHeight * scale));
  }
}
