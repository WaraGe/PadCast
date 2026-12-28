import dev.warage.padcast.Avc;
import java.io.IOException;
import java.util.Arrays;

public final class AvcTest {
  public static void main(String[] args) throws Exception {
    // AVC sequence header, SPS and PPS from a synthetic baseline frame.
    byte[] header = java.util.Base64.getDecoder().decode(args[0]);
    Avc a = new Avc(header);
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
    System.out.println("PASS SPS cropping, truncation and NAL lengths");
  }
}
