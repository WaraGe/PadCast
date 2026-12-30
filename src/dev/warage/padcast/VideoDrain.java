package dev.warage.padcast;

import java.util.function.IntSupplier;

/** Manages input pressure and outstanding frames for one video decoder. */
final class VideoDrain {
  private int pending;
  private long lastInput;
  private boolean rendered;

  static int inputSlot(boolean keyFrame, IntSupplier dequeue, Runnable drain) {
    // After a rotation the sender may pause on a single key frame. Free output
    // between attempts, but bound the time spent blocking the socket worker.
    int slot = dequeue.getAsInt();
    for (int retry = 0; slot < 0 && keyFrame && retry < 2; retry++) {
      drain.run();
      slot = dequeue.getAsInt();
    }
    return slot;
  }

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
