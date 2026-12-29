package dev.warage.padcast;

import java.io.*;
import java.net.*;

public class Receive implements Rtmp.Sink {
  private static final int AAC_SAMPLES = 1024;
  Avc config;
  int frames, audio;
  private final AacStream aac = new AacStream();
  private final int hz, channels;
  private long firstAudioMs;

  private Receive(int hz, int channels) {
    this.hz = hz;
    this.channels = channels;
  }

  private void audioPacket(byte[] b, long ms) {
    if (b.length < 4 || (b[0] & 0xf0) != 0xa0) throw new AssertionError("Expected AAC");
    if (b[1] == 0) {
      aac.configure(b);
      if (!aac.ready(0) || aac.rate != hz || aac.channels != channels)
        throw new AssertionError("Unexpected AAC format: " + aac.rate + " Hz, " + aac.channels + " ch");
      return;
    }
    if (b[1] != 1 || !aac.ready(0)) throw new AssertionError("Missing AAC sequence header");
    // The synthetic AAC-LC source produces 1024 samples per packet. Allow for FLV ms rounding.
    if (audio == 0) firstAudioMs = ms;
    long expected = firstAudioMs + audio * 1000L * AAC_SAMPLES / hz;
    if (Math.abs(ms - expected) > 2)
      throw new AssertionError("AAC packet " + audio + " expected at " + expected + " ms, got " + ms);
    audio++;
  }

  public void published() {
    System.out.println("ACCEPT");
  }

  public void packet(boolean video, byte[] b, long ms) throws IOException {
    if (!video) {
      audioPacket(b, ms);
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
    Receive r = new Receive(Integer.parseInt(args[2]), Integer.parseInt(args[3]));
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
      if (r.frames != Integer.parseInt(args[1])) throw new AssertionError("Video frames: " + r.frames);
      // Two seconds of audio, plus at most one encoder priming packet and final padding.
      int packets = (2 * r.hz + AAC_SAMPLES - 1) / AAC_SAMPLES;
      if (r.audio < packets || r.audio > packets + 1)
        throw new AssertionError(
            "Expected " + packets + " or " + (packets + 1) + " AAC packets, got " + r.audio);
      System.out.println("PASS " + r.frames + " frames, " + r.audio + " AAC packets");
    }
  }
}
