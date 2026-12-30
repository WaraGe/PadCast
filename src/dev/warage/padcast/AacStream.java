package dev.warage.padcast;

import java.nio.ByteBuffer;
import java.util.Arrays;

/** AAC configuration survives a temporary decoder failure, but never crosses sessions. */
final class AacStream {
  private static final int[] HZ = {
    96000, 88200, 64000, 48000, 44100, 32000, 24000, 22050, 16000, 12000, 11025, 8000, 7350
  };

  private byte[] config;
  private boolean coolingDown;
  private long retryAt;
  int rate, channels;

  // A changed or invalid header must retire the old decoder. Identical headers must not
  // interrupt audio or defeat the retry delay.
  boolean configure(byte[] packet) {
    byte[] next = null;
    if (packet.length >= 4 && packet.length <= 128) {
      int index = (packet[2] & 7) * 2 + ((packet[3] & 128) >> 7);
      int count = (packet[3] & 120) >> 3;
      if (index < HZ.length && (count == 1 || count == 2)) {
        next = Arrays.copyOfRange(packet, 2, packet.length);
        rate = HZ[index];
        channels = count;
      }
    }
    if (Arrays.equals(config, next)) return false;
    config = next;
    coolingDown = false;
    return true;
  }

  ByteBuffer codecData() {
    return ByteBuffer.wrap(config.clone());
  }

  void failed(long now) {
    coolingDown = true;
    retryAt = now + 1_000_000_000L;
  }

  boolean ready(long now) {
    return config != null && (!coolingDown || now - retryAt >= 0);
  }
}
