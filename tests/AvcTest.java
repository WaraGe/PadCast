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
    System.out.println("PASS SPS cropping, truncation and NAL lengths");
  }
}
