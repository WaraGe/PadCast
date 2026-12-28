import dev.warage.padcast.*;
import java.io.*;
import java.net.*;
import java.util.concurrent.TimeUnit;

/** Loopback only. Reuse one listener, reconnect with alternating orientations. */
public final class Soak implements Rtmp.Sink {
  private int frames, audio, width, height;
  private Avc config;

  public void published() {}

  public void packet(boolean video, byte[] data, long time) throws IOException {
    if (!video) {
      if (data.length > 2 && data[1] == 1) audio++;
      return;
    }
    if (data[1] == 0) {
      config = new Avc(data);
      width = config.width;
      height = config.height;
    } else if (data[1] == 1 && config != null && config.frame(data).length > 4) frames++;
  }

  public static void main(String[] args) throws Exception {
    int seconds = Integer.parseInt(args[0]);
    int segment = args.length > 2 ? Integer.parseInt(args[2]) : 60;
    if (seconds < 1 || segment < 1) throw new IllegalArgumentException("Positive durations required");
    long until = System.nanoTime() + TimeUnit.SECONDS.toNanos(seconds);
    long frames = 0, audio = 0;
    int n = 0;
    try (ServerSocket server = new ServerSocket(0, 1, InetAddress.getByName("127.0.0.1"))) {
      server.setSoTimeout(15000);
      do {
        Soak sink = new Soak();
        String size = (n % 2 == 0) ? "640x360" : "360x640";
        int duration =
            (int)
                Math.max(
                    1, Math.min(segment, TimeUnit.NANOSECONDS.toSeconds(until - System.nanoTime())));
        Process p =
            new ProcessBuilder(
                    "ffmpeg",
                    "-nostdin",
                    "-loglevel",
                    "error",
                    "-re",
                    "-stream_loop",
                    "-1",
                    "-i",
                    args[1] + "/" + size + ".flv",
                    "-t",
                    "" + duration,
                    "-map",
                    "0",
                    "-c",
                    "copy",
                    "-f",
                    "flv",
                    "rtmp://127.0.0.1:" + server.getLocalPort() + "/live/soak")
                .inheritIO()
                .start();
        try (Socket s = server.accept()) {
          try {
            new Rtmp(s, "soak", sink).run();
          } catch (EOFException expected) {
          }
        } finally {
          if (!p.waitFor(10, TimeUnit.SECONDS)) {
            p.destroyForcibly().waitFor();
            throw new AssertionError("Publisher did not exit");
          }
        }
        if (p.exitValue() != 0
            || !(sink.width + "x" + sink.height).equals(size)
            || sink.frames < duration * 9
            || sink.audio < duration * 35)
          throw new AssertionError(size + " " + sink.frames + "/" + sink.audio);
        frames += sink.frames;
        audio += sink.audio;
        n++;
        System.out.printf(
            "%tT sessions=%d video=%d audio=%d last=%s%n",
            new java.util.Date(), n, frames, audio, size);
      } while (System.nanoTime() < until);
    }
    System.out.println("PASS");
  }
}
