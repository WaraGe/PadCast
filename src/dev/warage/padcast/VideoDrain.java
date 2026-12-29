package dev.warage.padcast;

/** Tracks outstanding frames for one decoder, independently of the RTMP session. */
final class VideoDrain {
  private int pending;
  private long lastInput;
  private boolean rendered;

  void reset() {
    pending = 0;
    rendered = false;
  }

  void queued(long now) {
    pending++;
    lastInput = now;
  }

  void rendered() {
    if (pending > 0) pending--;
    rendered = true;
  }

  boolean shouldPoll(long now) {
    // A replacement decoder also needs startup time, even if playback already began.
    // After first output, avoid polling indefinitely for retained reference frames.
    long budget = rendered ? 500_000_000L : 15_000_000_000L;
    return pending > 0 && now - lastInput < budget;
  }
}
