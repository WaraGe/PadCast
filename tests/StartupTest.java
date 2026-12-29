package dev.warage.padcast;

import java.io.*;
import java.net.*;

/** Feed a publisher in separate socket reads without sleeping or opening a port. */
public final class StartupTest {
  static class Publisher extends Socket implements Rtmp.Sink {
    long now;
    int timeout, read;
    boolean started;
    final boolean sendVideo;
    final ByteArrayOutputStream replies = new ByteArrayOutputStream();

    Publisher(boolean video) {
      sendVideo = video;
    }

    public void published() {}

    public boolean waitingForVideo() {
      return !started;
    }

    public void packet(boolean video, byte[] data, long ms) {
      started = video;
    }

    public void setTcpNoDelay(boolean value) {}

    public void setSoTimeout(int ms) {
      timeout = ms;
    }

    public OutputStream getOutputStream() {
      return replies;
    }

    final byte[] message(int type, byte[] data) throws IOException {
      ByteArrayOutputStream out = new ByteArrayOutputStream();
      DataOutputStream d = new DataOutputStream(out);
      d.writeInt(3 << 24);
      d.writeInt(data.length << 8 | type);
      d.writeInt(0);
      d.write(data);
      return out.toByteArray();
    }

    private byte[] command(String name) throws IOException {
      ByteArrayOutputStream out = new ByteArrayOutputStream();
      DataOutputStream d = new DataOutputStream(out);
      d.writeByte(2);
      d.writeUTF(name);
      d.writeByte(0);
      d.writeDouble(1);
      d.writeByte(5);
      if (name.equals("publish")) {
        d.writeByte(2);
        d.writeUTF("test");
      }
      return message(20, out.toByteArray());
    }

    public InputStream getInputStream() {
      return new InputStream() {
        public int read() {
          throw new AssertionError("Expected buffered reads");
        }

        public int read(byte[] b, int off, int len) throws IOException {
          byte[] next;
          switch (read++) {
            case 0:
              next = new byte[3073];
              next[0] = 3;
              break;
            case 1:
              next = command("connect");
              break;
            case 2:
              next = command("publish");
              break;
            case 3:
              now += 10_000_000_000L;
              next = message(4, new byte[] {0, 6, 0, 0, 0, 1});
              break;
            case 4:
              if (timeout != 5000) throw new AssertionError("Read budget: " + timeout);
              now += sendVideo ? 4_000_000_000L : 5_000_000_000L;
              if (!sendVideo) throw new SocketTimeoutException();
              next = message(9, new byte[] {23, 1, 0, 0, 0, 1});
              break;
            case 5:
              if (timeout != 15000) throw new AssertionError("Playback budget: " + timeout);
              now += 2_000_000_000L;
              next = command("deleteStream");
              break;
            default:
              throw new AssertionError("Unexpected read");
          }
          System.arraycopy(next, 0, b, off, next.length);
          return next.length;
        }
      };
    }
  }

  private static void checkAcknowledgements(boolean requestWindow) throws IOException {
    ByteArrayOutputStream wire = new ByteArrayOutputStream();
    Publisher p = new Publisher(true) {
      public InputStream getInputStream() {
        return new ByteArrayInputStream(wire.toByteArray());
      }

      public void published() {
        replies.reset();
      }
    };
    byte[] handshake = new byte[3073];
    handshake[0] = 3;
    wire.write(handshake);
    wire.write(p.command("connect"));
    wire.write(p.command("publish"));
    wire.write(p.message(1, new byte[] {0, 1, 0, 0}));
    if (requestWindow) wire.write(p.message(5, new byte[] {0, 2, 0, 0}));
    int expected = wire.size();
    byte[] video = p.message(9, new byte[65536]);
    int count = requestWindow ? 2 : 40;
    for (int i = 0; i < count; i++) wire.write(video);
    wire.write(p.command("deleteStream"));
    try {
      new Rtmp(p, "test", p, () -> p.now).run();
      throw new AssertionError("Session did not terminate");
    } catch (EOFException done) {
      if (!p.started) throw done;
    }
    if (!requestWindow) {
      if (p.replies.size() != 0) throw new AssertionError("Unrequested acknowledgement");
      return;
    }
    DataInputStream replies = new DataInputStream(new ByteArrayInputStream(p.replies.toByteArray()));
    for (int i = 0; i < count; i++) {
      expected += video.length;
      if (replies.readInt() != 2 << 24 || replies.readInt() != (4 << 8 | 3)
          || replies.readInt() != 0 || replies.readInt() != expected)
        throw new AssertionError("Incorrect acknowledgement");
    }
    if (replies.available() != 0) throw new AssertionError("Extra acknowledgement");
  }

  // A sender can stop at the edge of its acknowledgement window, even mid-chunk.
  private static void checkWindowLimitedSender() throws IOException {
    final int window = 32768;
    byte[] frame = new byte[65536];
    for (int i = 0; i < frame.length; i++) frame[i] = (byte) (i * 31);
    ByteArrayOutputStream wire = new ByteArrayOutputStream();
    Publisher p = new Publisher(true) {
      boolean publishing;

      public InputStream getInputStream() {
        return new ByteArrayInputStream(wire.toByteArray()) {
          int seen, ack;

          @Override
          public int read(byte[] b, int off, int len) {
            if (!publishing) return super.read(b, off, Math.min(128, len));
            byte[] data = replies.toByteArray();
            while (seen < data.length) {
              if (data.length - seen < 16 || data[seen + 7] != 3)
                throw new AssertionError("Unexpected response");
              int next = java.nio.ByteBuffer.wrap(data, seen + 12, 4).getInt();
              if (next <= ack || next > pos) throw new AssertionError("Invalid byte count");
              ack = next;
              seen += 16;
            }
            int credit = window - (pos - ack);
            if (credit <= 0) throw new AssertionError("Sender waiting for acknowledgement at " + pos);
            return super.read(b, off, Math.min(credit, len));
          }
        };
      }

      public void published() {
        replies.reset();
        publishing = true;
      }

      public void packet(boolean video, byte[] data, long ms) {
        if (!video || started || !java.util.Arrays.equals(data, frame))
          throw new AssertionError("Split video payload changed");
        started = true;
      }
    };
    byte[] handshake = new byte[3073];
    handshake[0] = 3;
    wire.write(handshake);
    wire.write(p.command("connect"));
    wire.write(p.command("publish"));
    wire.write(p.message(5, new byte[] {0, 0, (byte) 128, 0}));
    wire.write(p.message(1, new byte[] {0, 1, 0, 0}));
    wire.write(p.message(9, frame));
    wire.write(p.command("deleteStream"));
    try {
      new Rtmp(p, "test", p, () -> p.now).run();
      throw new AssertionError("Session did not terminate");
    } catch (EOFException end) {
      if (!p.started) throw end;
    }
  }

  // A video-only publisher pauses with a partially transmitted second frame. No audio
  // or new video packet is available to trigger the decoder's normal output check.
  private static final class PausedPublisher extends Publisher {
    final boolean stalled;
    int packets, rendered, polls;
    long idleStart;

    PausedPublisher(boolean stalled) {
      super(true);
      this.stalled = stalled;
    }

    @Override
    public void packet(boolean video, byte[] data, long ms) {
      if (!video || data.length != 6 || data[5] != packets + 1)
        throw new AssertionError("Frame corrupted across partial read");
      packets++;
    }

    @Override
    public boolean hasPendingVideo() {
      return rendered < packets;
    }

    @Override
    public void drainVideo() {
      if (++polls > 1000) throw new AssertionError("Read deadline lost");
      if (!stalled && polls % 3 == 0) {
        started = true;
        rendered++;
      }
    }

    @Override
    public InputStream getInputStream() {
      return new FilterInputStream(super.getInputStream()) {
        boolean partial;

        @Override
        public int read(byte[] b, int off, int len) throws IOException {
          if (packets == 0) return super.read(b, off, len);
          if (!partial) {
            partial = true;
            byte[] frame = message(9, new byte[] {39, 1, 0, 0, 0, 2});
            System.arraycopy(frame, 0, b, off, frame.length - 1);
            idleStart = now;
            return frame.length - 1;
          }
          if (hasPendingVideo()) {
            if (timeout <= 0 || timeout > 50) throw new AssertionError("Decoder not polled");
            now += timeout * 1_000_000L;
            throw new SocketTimeoutException();
          }
          if (now - idleStart + timeout * 1_000_000L != 15_000_000_000L)
            throw new AssertionError("Idle deadline reset: " + timeout);
          if (packets == 1) {
            idleStart = now;
            b[off] = 2;
            return 1;
          }
          now += timeout * 1_000_000L;
          throw new SocketTimeoutException();
        }
      };
    }
  }

  private static void checkPausedVideo(boolean stalled) throws IOException {
    PausedPublisher p = new PausedPublisher(stalled);
    try {
      new Rtmp(p, "test", p, () -> p.now).run();
      throw new AssertionError("Missing timeout");
    } catch (SocketTimeoutException idle) {
      if (stalled || p.rendered != 2 || p.now - p.idleStart != 15_000_000_000L) throw idle;
    } catch (IOException startup) {
      if (!stalled || !"NO_VIDEO".equals(startup.getMessage()) || p.now != 15_000_000_000L)
        throw startup;
    }
  }

  // Frequent short reads can defer the next complete packet well past the startup deadline.
  // A decoder may already have a frame ready even though no socket read has timed out.
  private static final class SlowTransfer extends Publisher {
    int packets, rendered, polls;
    long queuedAt;

    final boolean stalled;

    SlowTransfer(boolean stalled) {
      super(true);
      this.stalled = stalled;
    }

    public void packet(boolean video, byte[] data, long ms) {
      if (!video || packets != rendered) throw new AssertionError("Previous frame not drained");
      if (packets > 0 && (data.length != 80 || data[79] != packets + 1))
        throw new AssertionError("Fragmented payload changed");
      queuedAt = now;
      packets++;
    }

    public boolean hasPendingVideo() {
      return packets > rendered;
    }

    public void drainVideo() {
      if (++polls > (stalled ? 20 : 10)) throw new AssertionError("Polled decoder for every byte");
      if (stalled) return;
      if (now - queuedAt < 125_000_000L) return;
      if (now - queuedAt > 200_000_000L) throw new AssertionError("Delayed frame");
      started = true;
      rendered++;
    }

    public InputStream getInputStream() {
      return new FilterInputStream(super.getInputStream()) {
        byte[] fragment;
        int pos;

        public int read(byte[] b, int off, int len) throws IOException {
          if (packets == 0) return super.read(b, off, len);
          if (packets == 3) return -1;
          if (pos == 0) {
            byte[] data = new byte[80];
            data[79] = (byte) (packets + 1);
            fragment = message(9, data);
          }
          now += 25_000_000L;
          b[off] = fragment[pos++];
          if (pos == fragment.length) pos = 0;
          return 1;
        }
      };
    }
  }

  private static void checkSlowTransfer(boolean stalled) throws IOException {
    SlowTransfer p = new SlowTransfer(stalled);
    try {
      new Rtmp(p, "test", p, () -> p.now).run();
      throw new AssertionError("Expected end of stream");
    } catch (EOFException end) {
      if (stalled || p.packets != 3 || p.rendered != 2) throw new AssertionError("Lost frame", end);
    } catch (IOException startup) {
      if (!stalled || !"NO_VIDEO".equals(startup.getMessage()) || p.now != 15_000_000_000L)
        throw startup;
    }
  }

  // Leave one audio block pending, then send either video, nothing, or no first frame at all.
  private static void checkPausedAudio(boolean firstVideo, boolean moreVideo) throws IOException {
    class AudioTail extends Publisher {
      boolean queued;
      int drains;

      AudioTail() {
        super(true);
      }

      public void packet(boolean video, byte[] data, long ms) {
        if (video) started = true;
        else queued = true;
      }

      public boolean hasPendingAudio() {
        return queued && drains < 3;
      }

      public void drainAudio() {
        if (!hasPendingAudio()) throw new AssertionError("Polled empty audio queue");
        drains++;
      }

      public InputStream getInputStream() {
        return new FilterInputStream(super.getInputStream()) {
          public int read(byte[] b, int off, int len) throws IOException {
            if (AudioTail.this.read < 3) return super.read(b, off, len);
            if (!queued) {
              byte[] video = message(9, new byte[] {23, 1, 0, 0, 0, 1});
              ByteArrayOutputStream packets = new ByteArrayOutputStream();
              if (firstVideo) packets.write(video);
              packets.write(message(8, new byte[] {(byte) 175, 1, 1, 2}));
              if (moreVideo) for (int i = 0; i < 4; i++) packets.write(video);
              System.arraycopy(packets.toByteArray(), 0, b, off, packets.size());
              return packets.size();
            }
            if (hasPendingAudio() && (moreVideo || timeout != 50))
              throw new AssertionError("Audio stranded behind video or a blocking read");
            if (timeout <= 0 || now > 15_000_000_000L) throw new AssertionError("Idle timer");
            now += timeout * 1_000_000L;
            throw new SocketTimeoutException();
          }
        };
      }
    }
    AudioTail p = new AudioTail();
    try {
      new Rtmp(p, "test", p, () -> p.now).run();
      throw new AssertionError("Expected timeout");
    } catch (SocketTimeoutException idle) {
      if (!firstVideo) throw idle;
    } catch (IOException startup) {
      if (firstVideo || !"NO_VIDEO".equals(startup.getMessage())) throw startup;
    }
    if (p.drains != 3 || p.now != 15_000_000_000L)
      throw new AssertionError("Audio retry changed the first-frame or idle deadline");
  }

  private static void checkVideoInput(boolean keyFrame, int misses, int expectedSlot, int attempts) {
    class Decoder {
      int reads, drains;

      int dequeue() {
        if (reads != drains || reads >= attempts) throw new AssertionError("Unexpected input retry");
        return ++reads <= misses ? -1 : 7;
      }

      void drain() {
        drains++;
      }
    }
    Decoder decoder = new Decoder();
    int slot = VideoDrain.inputSlot(keyFrame, decoder::dequeue, decoder::drain);
    if (slot != expectedSlot || decoder.reads != attempts || decoder.drains != attempts - 1)
      throw new AssertionError("Decoder input pressure");
  }

  private static void checkDecoderReplacement() {
    VideoDrain drain = new VideoDrain();
    long now = 0;
    for (int i = 0; i < 4; i++) {
      drain.reset();
      if (drain.shouldPoll(now)) throw new AssertionError("Stale pending frames");
      drain.queued(now);
      if (!drain.shouldPoll(now + 750_000_000L) || drain.shouldPoll(now + 15_000_000_000L))
        throw new AssertionError("First output budget for decoder " + i);
      drain.rendered();
      now += 750_000_000L;
      if (drain.shouldPoll(now)) throw new AssertionError("Empty decoder still polled");
      drain.queued(now);
      drain.queued(now);
      drain.rendered();
      if (!drain.shouldPoll(now) || drain.shouldPoll(now + 500_000_000L))
        throw new AssertionError("Retained frame budget");
      now += 100_000_000L;
    }
  }

  public static void main(String[] args) throws Exception {
    checkPausedAudio(false, false);
    checkPausedAudio(true, false);
    checkPausedAudio(true, true);
    System.out.println("PASS delayed audio during video and sender pauses");
    checkVideoInput(true, 0, 7, 1);
    checkVideoInput(true, 1, 7, 2);
    checkVideoInput(true, 2, 7, 3);
    checkVideoInput(true, 3, -1, 3);
    checkVideoInput(false, 1, -1, 1);
    System.out.println("PASS bounded key frame retries under decoder input pressure");
    checkDecoderReplacement();
    checkSlowTransfer(false);
    checkSlowTransfer(true);
    checkPausedVideo(false);
    checkPausedVideo(true);
    System.out.println("PASS delayed video output, partial reads and idle deadlines");
    checkAcknowledgements(false);
    checkAcknowledgements(true);
    checkWindowLimitedSender();
    System.out.println("PASS RTMP acknowledgements, including a window smaller than a chunk");
    for (boolean video : new boolean[] {false, true}) {
      Publisher p = new Publisher(video);
      try {
        new Rtmp(p, "test", p, () -> p.now).run();
        throw new AssertionError("Session did not terminate");
      } catch (EOFException done) {
        if (!video || !p.started) throw done;
      } catch (IOException e) {
        if (video || !"NO_VIDEO".equals(e.getMessage())) throw e;
      }
      if (p.read != (video ? 6 : 5)) throw new AssertionError("Missing read");
    }
    System.out.println("PASS first video deadline and normal playback timeout");
  }
}
