package dev.warage.padcast;

import java.util.function.BiConsumer;
import java.util.function.Consumer;

/** A single UI-thread check shared by network callbacks and the registration fallback. */
final class NetworkChecks implements Runnable {
  private static final long SETTLE_MS = 800, POLL_MS = 3000;
  private final BiConsumer<Runnable, Long> post;
  private final Consumer<Runnable> remove;
  private final Runnable refresh;
  private boolean enabled, polling;
  private long scheduled;

  NetworkChecks(BiConsumer<Runnable, Long> post, Consumer<Runnable> remove, Runnable refresh) {
    this.post = post;
    this.remove = remove;
    this.refresh = refresh;
  }

  void monitor(boolean needed, boolean hasCallback) {
    boolean wasPolling = polling;
    enabled = needed;
    polling = needed && !hasCallback;
    if (!enabled || (wasPolling && hasCallback && scheduled == POLL_MS)) cancel();
    if (polling) schedule(POLL_MS);
  }

  void changed() {
    if (enabled) schedule(SETTLE_MS);
  }

  // An incomplete scan may be the last event even when the callback is registered.
  void retry() {
    if (enabled) schedule(POLL_MS);
  }

  private void schedule(long delay) {
    // A burst of link updates must not keep moving an already scheduled check into the future.
    if (scheduled != 0 && scheduled <= delay) return;
    cancel();
    scheduled = delay;
    post.accept(this, delay);
  }

  private void cancel() {
    if (scheduled != 0) remove.accept(this);
    scheduled = 0;
  }

  @Override
  public void run() {
    scheduled = 0;
    if (!enabled) return;
    refresh.run();
    // Refresh can stop the receiver or rebuild the card, changing the monitoring policy.
    if (polling) schedule(POLL_MS);
  }
}
