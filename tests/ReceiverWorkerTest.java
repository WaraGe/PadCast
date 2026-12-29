package dev.warage.padcast;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

public final class ReceiverWorkerTest {
  private static final class Session implements ReceiverWorker.Session {
    final CountDownLatch running = new CountDownLatch(1);
    final CountDownLatch stopped = new CountDownLatch(1);
    final CountDownLatch released = new CountDownLatch(1);
    final CountDownLatch cleanup;
    final AtomicInteger starts;
    volatile boolean muted, failed;

    Session(AtomicInteger starts, CountDownLatch cleanup) {
      this.starts = starts;
      this.cleanup = cleanup;
    }

    public void run() {
      starts.incrementAndGet();
      running.countDown();
      try {
        failed = !stopped.await(5, TimeUnit.SECONDS) || !cleanup.await(5, TimeUnit.SECONDS);
      } catch (InterruptedException interrupted) {
        failed = true;
      } finally {
        released.countDown();
      }
    }

    public void shutdown() {
      stopped.countDown();
    }

    public void mute(boolean value) {
      muted = value;
    }
  }

  private static void await(CountDownLatch event) throws InterruptedException {
    if (!event.await(3, TimeUnit.SECONDS)) throw new AssertionError("Worker timed out");
  }

  public static void main(String[] args) throws Exception {
    AtomicInteger starts = new AtomicInteger();
    CountDownLatch releaseFirst = new CountDownLatch(1);
    Session first = new Session(starts, releaseFirst);
    Session latest = new Session(starts, new CountDownLatch(0));
    try (ReceiverWorker worker = new ReceiverWorker()) {
      worker.start(first);
      await(first.running);
      worker.stop();
      if (worker.active()) throw new AssertionError("Stop did not clear the active session");
      for (int i = 0; i < 100; i++) {
        Session cancelled = new Session(starts, new CountDownLatch(0));
        worker.start(cancelled);
        worker.stop();
        if (cancelled.stopped.getCount() != 0) throw new AssertionError("Missed cancellation");
      }
      worker.start(latest);
      worker.mute(true);
      if (!latest.muted || first.muted) throw new AssertionError("Mute applied to old receiver");
      if (starts.get() != 1) throw new AssertionError("Overlapping receivers");
      releaseFirst.countDown();
      await(latest.running);
      if (first.released.getCount() != 0 || starts.get() != 2)
        throw new AssertionError("Queued stale receiver or premature restart");
    } finally {
      releaseFirst.countDown();
    }
    await(latest.released);
    if (first.failed || latest.failed) throw new AssertionError("Shutdown stalled");
    System.out.println("PASS receiver cleanup, rapid cancellation, mute and restart");
  }
}
