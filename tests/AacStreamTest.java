package dev.warage.padcast;

public final class AacStreamTest {
  private static void check(boolean ok, String message) {
    if (!ok) throw new AssertionError(message);
  }

  public static void main(String[] args) {
    AacStream stream = new AacStream();
    byte[] mono = {(byte) 175, 0, 18, 8};
    byte[] stereo = {(byte) 175, 0, 17, (byte) 144};
    check(!stream.ready(0), "AAC before header");
    check(stream.configure(mono) && stream.ready(0), "initial header");
    check(stream.rate == 44100 && stream.channels == 1, "44.1 kHz mono");
    check(!stream.configure(mono.clone()), "duplicate header");
    stream.failed(0);
    check(!stream.configure(mono) && !stream.ready(999_999_999L), "retry storm");
    check(stream.ready(1_000_000_000L), "cannot resume without a repeated header");
    stream.failed(1_000_000_000L);
    check(!stream.ready(1_999_999_999L), "missing second cooldown");
    check(stream.configure(stereo) && stream.ready(1_500_000_000L), "new format unnecessarily delayed");
    check(stream.rate == 48000 && stream.channels == 2, "48 kHz stereo");
    stereo[2] = 0;
    stream.codecData().put(0, (byte) 0);
    check(stream.codecData().get(0) == 17, "decoder or sender changed cached config");

    long now = Long.MAX_VALUE - 500_000_000L;
    stream.failed(now);
    check(!stream.ready(now + 999_999_999L) && stream.ready(now + 1_000_000_000L), "clock wrap");
    byte[] oversized = java.util.Arrays.copyOf(mono, 129);
    for (byte[] invalid : new byte[][] {
      {(byte) 175, 0}, {(byte) 175, 0, 18}, {(byte) 175, 0, 18, 0},
      {(byte) 175, 0, 18, 24}, {(byte) 175, 0, 23, (byte) 144}, oversized
    }) {
      stream.configure(mono);
      check(stream.configure(invalid) && !stream.ready(0), "stale format after invalid header");
    }
    byte[] extended = {(byte) 175, 0, 18, 16, 86, (byte) 229, 0};
    check(stream.configure(extended) && stream.ready(0), "valid header after invalid data");
    check(stream.codecData().remaining() == 5, "lost AAC extension");
    stream.failed(0);
    extended[6] = 1;
    check(stream.configure(extended) && stream.ready(1), "changed AAC extension ignored");
    System.out.println("PASS AAC decoder recovery, format changes and invalid headers");
  }
}
