import dev.warage.padcast.*;
import java.io.*;
import java.net.*;

public class Receive implements Rtmp.Sink {
  Avc config;
  int frames, audio;

  public void published() {
    System.out.println("ACCEPT");
  }

  public void packet(boolean video, byte[] b, long ms) throws IOException {
    if (!video) {
      if (b.length > 2 && b[1] == 1) audio++;
      return;
    }
    if (b[1] == 0) {
      config = new Avc(b);
      System.out.println(config.width + "x" + config.height);
      file.write(config.sps);
      file.write(config.pps);
    } else if (b[1] == 1) {
      file.write(config.frame(b));
      frames++;
    }
  }

  FileOutputStream file;

  public static void main(String[] args) throws Exception {
    Receive r = new Receive();
    try (ServerSocket server = new ServerSocket(0, 1, InetAddress.getByName("127.0.0.1"));
        FileOutputStream f = new FileOutputStream(args[0])) {
      r.file = f;
      System.out.println("PORT " + server.getLocalPort());
      server.setSoTimeout(12000);
      for (int i = 0; i < 2; i++)
        try (Socket s = server.accept()) {
          new Rtmp(s, "82197413", r).run();
        } catch (EOFException end) {
          if (i == 0) throw end;
        } catch (IOException e) {
          if (i == 1)
            System.err.println(
                "Received " + r.frames + " frames, " + r.audio + " AAC packets before I/O failure");
          if (i != 0 || !"KEY".equals(e.getMessage())) throw e;
          System.out.println("REJECT");
        }
      if (r.frames != Integer.parseInt(args[1]) || r.audio < 30)
        throw new AssertionError(r.frames + " / " + r.audio);
      System.out.println("PASS " + r.frames + " frames, " + r.audio + " AAC packets");
    }
  }
}
