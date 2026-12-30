package dev.warage.padcast;

import java.io.ByteArrayOutputStream;
import java.nio.ByteBuffer;
import java.util.Arrays;

public final class PcmQueueTest {
  private static final class Track implements PcmQueue.Output {
    final ByteArrayOutputStream played = new ByteArrayOutputStream();
    int available;

    public void write(ByteBuffer data) {
      while (data.hasRemaining() && available > 0) {
        played.write(data.get());
        available--;
      }
    }
  }

  private static ByteBuffer block(int value) {
    byte[] bytes = new byte[4096];
    Arrays.fill(bytes, (byte) value);
    return ByteBuffer.wrap(bytes).asReadOnlyBuffer();
  }

  private static void checkPausedSender() {
    Track track = new Track();
    PcmQueue queue = new PcmQueue(track);
    track.available = 2;
    byte[] samples = {1, 2, 3, 4, 5, 6, 7, 8};
    queue.offer(ByteBuffer.wrap(samples));
    queue.drain(); // Still full. Do not spin or lose the unwritten samples.
    if (!queue.hasPending() || track.played.size() != 2) throw new AssertionError("Missing tail");
    track.available = 2;
    queue.drain();
    if (!queue.hasPending() || track.played.size() != 4) throw new AssertionError("Partial retry");
    track.available = 100;
    queue.drain();
    queue.drain();
    if (queue.hasPending() || !Arrays.equals(track.played.toByteArray(), samples))
      throw new AssertionError("Lost or repeated tail without another packet");

    track.available = 0;
    queue.offer(block(9));
    queue.mute(true);
    queue.mute(false);
    track.available = 4096;
    queue.drain();
    if (track.played.size() != 8 || !queue.takeReset() || queue.hasPending())
      throw new AssertionError("Late retry crossed a mute boundary");
  }

  private static void checkMuteBetweenPackets() {
    Track track = new Track();
    PcmQueue queue = new PcmQueue(track);
    queue.offer(block(1)); // A full track leaves the entire block pending.
    queue.mute(true);
    queue.mute(false);
    track.available = 16384;
    queue.offer(block(2)); // Late output from the old decoder.
    if (queue.audible() || !queue.takeReset() || queue.takeReset())
      throw new AssertionError("Missed or repeated mute reset");
    queue.offer(block(3));
    if (track.played.size() != 4096 || track.played.toByteArray()[0] != 3)
      throw new AssertionError("Replayed audio after rapid mute and unmute");

    queue.mute(true);
    if (!queue.takeReset() || queue.audible()) throw new AssertionError("Mute not held");
    queue.offer(block(4));
    queue.mute(true);
    if (queue.takeReset()) throw new AssertionError("Repeated mute reset");
    queue.mute(false);
    queue.offer(block(5));
    if (track.played.size() != 8192 || track.played.toByteArray()[4096] != 5)
      throw new AssertionError("Muted block escaped on resume");
  }

  public static void main(String[] args) {
    checkPausedSender();
    checkMuteBetweenPackets();
    Track track = new Track();
    PcmQueue queue = new PcmQueue(track);
    byte[] decoded = {1, 2, 3, 4, 5, 6, 7, 8};
    track.available = 4;
    queue.offer(ByteBuffer.wrap(decoded).asReadOnlyBuffer());
    Arrays.fill(decoded, (byte) 0); // Decoder reused the released output slot.
    queue.offer(ByteBuffer.wrap(new byte[] {9, 10, 11, 12}));
    track.available = 16;
    queue.offer(ByteBuffer.wrap(new byte[] {13, 14, 15, 16}));
    byte[] played = track.played.toByteArray();
    if (played.length != 16) throw new AssertionError("lost short write");
    for (int i = 0; i < played.length; i++)
      if (played[i] != i + 1) throw new AssertionError("out of order");

    track.played.reset();
    track.available = 0;
    queue.offer(block(1));
    queue.clear();
    track.available = 4096;
    queue.offer(block(2));
    if (track.played.size() != 4096 || track.played.toByteArray()[0] != 2)
      throw new AssertionError("old audio after reset");

    track.played.reset();
    for (int i = 1; i <= 100; i++) queue.offer(block(i));
    track.available = 16384;
    queue.offer(block(101));
    played = track.played.toByteArray();
    if (played.length != 12288) throw new AssertionError("unbounded backlog");
    for (int i = 0; i < played.length; i++)
      if (played[i] != 99 + i / 4096) throw new AssertionError("stale audio");
    System.out.println("PASS PCM mute transitions, partial writes, decoder reuse, reset and bounded backlog");
  }
}
