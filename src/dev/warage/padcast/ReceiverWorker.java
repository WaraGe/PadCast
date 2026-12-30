package dev.warage.padcast;

import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

/** Owned by one activity. Only the UI thread changes the requested session. */
final class ReceiverWorker implements AutoCloseable {
  interface Session extends Runnable {
    void shutdown();

    void mute(boolean value);
  }

  // A socket can close before MediaCodec releases the surface. Serialize the entire
  // session, including cleanup, without joining a decoder thread from the UI.
  private final ThreadPoolExecutor worker =
      new ThreadPoolExecutor(
          1,
          1,
          0L,
          TimeUnit.MILLISECONDS,
          new ArrayBlockingQueue<>(1),
          task -> new Thread(task, "PadCast LAN"));
  private Session current;

  boolean active() {
    return current != null;
  }

  void start(Session next) {
    if (active()) throw new IllegalStateException("Receiver already active");
    worker.execute(next);
    current = next;
  }

  void mute(boolean value) {
    if (current != null) current.mute(value);
  }

  void stop() {
    if (current == null) return;
    worker.remove(current);
    current.shutdown();
    current = null;
  }

  @Override
  public void close() {
    stop();
    worker.shutdown();
  }
}
