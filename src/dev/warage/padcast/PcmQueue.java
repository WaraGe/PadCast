package dev.warage.padcast;

import java.nio.ByteBuffer;

/** Keep short writes off the decoder's buffers without blocking the video thread. */
final class PcmQueue {
  interface Output {
    // Advance the position by the number of bytes accepted.
    void write(ByteBuffer data);
  }

  private final Output output;
  private final ByteBuffer pending = ByteBuffer.allocateDirect(8192);

  PcmQueue(Output output) {
    this.output = output;
    clear();
  }

  void clear() {
    pending.clear();
    pending.limit(0);
  }

  void offer(ByteBuffer data) {
    if (pending.hasRemaining()) output.write(pending);
    if (!pending.hasRemaining()) output.write(data);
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
