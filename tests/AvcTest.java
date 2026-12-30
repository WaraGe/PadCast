import dev.warage.padcast.Avc;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.util.Arrays;
import java.util.Base64;

public final class AvcTest {
  private static byte[] keyFrame(int prefix, byte[]... units) {
    ByteBuffer buffer = ByteBuffer.allocate(256);
    buffer.put(new byte[] {23, 1, 0, 0, 0});
    for (byte[] unit : units) {
      for (int i = prefix - 1; i >= 0; i--) buffer.put((byte) (unit.length >>> (8 * i)));
      buffer.put(unit);
    }
    return Arrays.copyOf(buffer.array(), buffer.position());
  }

  private static void checkRotation(Avc original, int prefix) throws IOException {
    // Parameter sets from FFmpeg testsrc2, preceded by an SEI NAL as in a concatenated stream.
    byte[] portrait = Base64.getDecoder().decode("Z2QAH6y0BaBQ2AiAAAADAIAAAA9HjBlQ");
    byte[] landscape = Base64.getDecoder().decode("Z2QAH6y0B4CL94CIAAADAAgAAAMA9HjBlQ==");
    byte[] pps = Base64.getDecoder().decode("aO8Pyw==");
    byte[] idr = {101, 1};
    byte[] frame = keyFrame(prefix, new byte[] {6, 1}, portrait, pps, idr);
    Avc rotated = original.configForKeyFrame(frame);
    if (rotated.width != 720 || rotated.height != 1280 || original.width != 640)
      throw new AssertionError("portrait switch");
    if (rotated.configForKeyFrame(frame) != rotated) throw new AssertionError("redundant restart");
    if (!Arrays.equals(original.frame(frame), rotated.frame(frame)))
      throw new AssertionError("prefix changed");
    if (rotated.configForKeyFrame(keyFrame(prefix, landscape, idr)) != rotated
        || rotated.configForKeyFrame(keyFrame(prefix, landscape, pps, new byte[] {65})) != rotated
        || rotated.configForKeyFrame(keyFrame(prefix, landscape, portrait, pps, idr)) != rotated)
      throw new AssertionError("ambiguous or incomplete switch");
    Avc back = rotated.configForKeyFrame(keyFrame(prefix, landscape, pps, idr));
    if (back.width != 960 || back.height != 540) throw new AssertionError("landscape switch");
    try {
      original.configForKeyFrame(Arrays.copyOf(frame, frame.length - 1));
      throw new AssertionError("truncated IDR");
    } catch (IOException expected) {
    }
  }

  private static void checkDirect(Avc avc, int prefix) throws IOException {
    byte[] frame = keyFrame(prefix, new byte[] {6, 1}, new byte[] {101, 12, 34});
    byte[] expected = {0, 0, 0, 1, 6, 1, 0, 0, 0, 1, 101, 12, 34};
    ByteBuffer codec = ByteBuffer.allocateDirect(32).order(java.nio.ByteOrder.LITTLE_ENDIAN);
    codec.put((byte) 42);
    codec.limit(expected.length);
    if (avc.writeFrame(frame, codec) != expected.length || codec.position() != 1 || codec.get(1) != 0)
      throw new AssertionError("Partial frame in short buffer");
    codec.limit(expected.length + 1);
    try {
      avc.writeFrame(Arrays.copyOf(frame, frame.length - 1), codec);
      throw new AssertionError("Truncated frame accepted");
    } catch (IOException expectedFailure) {
      if (codec.position() != 1) throw new AssertionError("Partial malformed frame");
    }
    if (avc.writeFrame(frame, codec) != expected.length || codec.hasRemaining())
      throw new AssertionError("Incorrect output length");
    codec.flip();
    if (codec.get() != 42) throw new AssertionError("Overwrote earlier data");
    for (byte value : expected)
      if (codec.get() != value) throw new AssertionError("Wrong Annex B data");
  }

  private static void checkLargeFrame(Avc avc) throws IOException {
    int size = 2560 * 1024;
    byte[] frame = new byte[size + 5];
    frame[0] = 23;
    frame[1] = 1;
    ByteBuffer.wrap(frame).putInt(5, size - 4);
    frame[9] = 101;
    frame[frame.length - 1] = 42;
    ByteBuffer codec = ByteBuffer.allocateDirect(size);
    codec.limit(2 * 1024 * 1024);
    if (avc.writeFrame(frame, codec) != size || codec.position() != 0)
      throw new AssertionError("Incorrect size for key frame retry");
    codec.clear();
    if (avc.writeFrame(frame, codec) != size || codec.position() != size
        || codec.getInt(0) != 1 || codec.get(4) != 101 || codec.get(size - 1) != 42)
      throw new AssertionError("Large key frame corrupted");
  }

  private static void checkPresentationTime() throws IOException {
    byte[] packet = {39, 1, 0, 0, 0};
    for (int offset : new int[] {-8388608, -257, -33, -1, 0, 33, 255, 65536, 8388607}) {
      packet[2] = (byte) (offset >> 16);
      packet[3] = (byte) (offset >> 8);
      packet[4] = (byte) offset;
      for (long timestamp : new long[] {0, 1000, 0xffffffffL}) {
        long actual = Avc.presentationTimeUs(packet, timestamp);
        if (actual != (timestamp + offset) * 1000L)
          throw new AssertionError("Incorrect AVC timestamp " + timestamp + " + " + offset);
      }
    }
    try {
      Avc.presentationTimeUs(Arrays.copyOf(packet, 4), 0);
      throw new AssertionError("Incomplete composition offset accepted");
    } catch (IOException expected) {
    }
  }

  public static void main(String[] args) throws Exception {
    checkPresentationTime();
    // AVC sequence header, SPS and PPS from a synthetic baseline frame.
    byte[] header = Base64.getDecoder().decode(args[0]);
    Avc a = new Avc(header);
    checkLargeFrame(a);
    if (a.width != 640 || a.height != 360) throw new AssertionError();
    for (int n = 0; n < header.length; n++) {
      try {
        new Avc(Arrays.copyOf(header, n));
        throw new AssertionError("Truncation accepted");
      } catch (IOException expected) {
      }
    }
    byte[] valid = {39, 1, 0, 0, 0, 0, 0, 0, 2, 65, 10};
    if (!Arrays.equals(a.frame(valid), new byte[] {0, 0, 0, 1, 65, 10})) throw new AssertionError();
    for (int n : new int[] {0, 3, 255}) {
      valid[8] = (byte) n;
      try {
        a.frame(valid);
        throw new AssertionError("Invalid length");
      } catch (IOException expected) {
      }
    }
    for (int prefix : new int[] {1, 2, 4}) {
      byte[] next = header.clone();
      next[9] = (byte) (0xfc | (prefix - 1));
      Avc changed = new Avc(next);
      checkRotation(changed, prefix);
      checkDirect(changed, prefix);
      if (!Arrays.equals(a.sps, changed.sps) || !Arrays.equals(a.pps, changed.pps))
        throw new AssertionError();
      byte[] frame = new byte[5 + prefix + 2];
      frame[0] = 39;
      frame[1] = 1;
      frame[4 + prefix] = 2;
      frame[5 + prefix] = 65;
      frame[6 + prefix] = 10;
      if (!Arrays.equals(changed.frame(frame), new byte[] {0, 0, 0, 1, 65, 10}))
        throw new AssertionError("prefix " + prefix);
    }
    System.out.println("PASS SPS cropping, truncation, NAL lengths, rotation and direct key frame writes");
  }
}
