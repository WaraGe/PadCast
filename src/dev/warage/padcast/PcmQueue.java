package dev.warage.padcast;

import java.nio.ByteBuffer;

/** Keep short writes off the decoder's buffers without blocking the video thread. */
final class PcmQueue {
  interface Output {
    // Advance the position by the number of bytes accepted.
    void write(ByteBuffer data);
  }

  private final Output output;
  private volatile boolean muted, resetRequired;
  private final ByteBuffer pending = ByteBuffer.allocateDirect(8192);

  PcmQueue(Output output) {
    this.output = output;
    clear();
  }

  // The UI only signals a change. The socket worker owns all audio buffers.
  synchronized void mute(boolean value) {
    if (value && !muted) resetRequired = true;
    muted = value;
  }

  boolean audible() {
    return !muted && !resetRequired;
  }

  // A mute/unmute pair between two packets must still invalidate both PCM and decoder output.
  synchronized boolean takeReset() {
    if (!resetRequired) return false;
    clear();
    resetRequired = false;
    return true;
  }

  void clear() {
    pending.clear();
    pending.limit(0);
  }

  boolean hasPending() {
    return pending.hasRemaining();
  }

  void drain() {
    if (audible() && hasPending()) output.write(pending);
  }

  void offer(ByteBuffer data) {
    if (!audible()) return;
    drain();
    if (!pending.hasRemaining() && audible()) output.write(data);
    if (!data.hasRemaining()) return;

    // Under sustained backpressure keep only the newest two stereo AAC-LC blocks.
    int room = pending.capacity() - data.remaining();
    if (room < 0) {
      clear();
      data.position(data.limit() - pending.capacity());
    } else if (pending.remaining() > room) {
      pending.position(pending.limit() - room);
    }
    pending.compact();
    pending.put(data);
    pending.flip();
  }
}
