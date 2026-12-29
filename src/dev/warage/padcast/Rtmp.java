package dev.warage.padcast;

import java.io.*;
import java.net.Socket;
import java.net.SocketTimeoutException;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.*;
import java.util.function.LongSupplier;

/** One RTMP/AMF0 publishing session. No playback, forwarding or file output. */
public final class Rtmp {
  public interface Sink {
    void published();

    // Recording sinks have no decoder. Playback sinks wait for the first rendered frame.
    default boolean waitingForVideo() {
      return false;
    }

    default boolean hasPendingVideo() {
      return false;
    }

    default void drainVideo() {}

    default boolean hasPendingAudio() {
      return false;
    }

    default void drainAudio() {}

    void packet(boolean video, byte[] data, long millis) throws IOException;
  }

  private static final int LIMIT = 4 * 1024 * 1024;
  private static final int OUTPUT_POLL_MS = 50;

  private static final class Chunk {
    long clock, delta;
    int type, size, pos;
    boolean extended;
    byte[] data;
  }

  private final Map<Integer, Chunk> streams = new HashMap<>();
  private final DataInputStream in;
  private final DataOutputStream out;
  private final Socket socket;
  private final Sink sink;
  private final String key;
  private boolean accepted, connected;
  private int unit = 128, reserved;
  // Our outgoing window does not request acknowledgements on the publisher's behalf.
  // Unread replies at shutdown can make a sender reset TCP before its last frame arrives.
  private long received, acknowledged, window;
  private final LongSupplier clock;
  private long deadline, lastOutputPoll;
  private boolean starting = true;
  private boolean finishing;
  private int readTimeout;

  public Rtmp(Socket s, String key, Sink sink) throws IOException {
    this(s, key, sink, System::nanoTime);
  }

  Rtmp(Socket s, String key, Sink sink, LongSupplier clock) throws IOException {
    this.clock = clock;
    this.socket = s;
    this.key = key;
    this.sink = sink;
    // Cap each underlying read, even inside readFully. A ping or partial message must not
    // restart the first-frame timer and hold the only receiver slot indefinitely.
    InputStream timed =
        new FilterInputStream(s.getInputStream()) {
          @Override
          public int read(byte[] b, int off, int len) throws IOException {
            if (finishing) return super.read(b, off, len);
            if (!starting && !hasPendingOutput()) {
              setReadTimeout(15000);
              return super.read(b, off, len);
            }
            // Retry the same read, including mid-chunk, without resetting the idle deadline.
            long idleEnd = clock.getAsLong() + 15_000_000_000L;
            while (true) {
              long remaining = starting ? remainingNanos() : idleEnd - clock.getAsLong();
              if (remaining <= 0) throw new SocketTimeoutException("RTMP idle");
              int ms = (int) ((remaining + 999_999L) / 1_000_000L);
              boolean poll = accepted && hasPendingOutput();
              if (!accepted) ms = Math.min(ms, 6500);
              // At normal frame rates the next packet usually arrives before this wake-up.
              setReadTimeout(poll ? Math.min(ms, OUTPUT_POLL_MS) : ms);
              try {
                int count = super.read(b, off, len);
                // Short reads may keep succeeding without completing the next packet.
                // Service the decoder on elapsed time as well as socket timeouts.
                if (count > 0
                    && poll
                    && clock.getAsLong() - lastOutputPoll >= OUTPUT_POLL_MS * 1_000_000L)
                  pollOutput();
                return count;
              } catch (SocketTimeoutException timeout) {
                if (poll) pollOutput();
                else if (starting && accepted) throw new IOException("NO_VIDEO", timeout);
                else throw timeout;
              }
            }
          }
        };
    in = new DataInputStream(new BufferedInputStream(timed, 65536));
    out = new DataOutputStream(new BufferedOutputStream(s.getOutputStream()));
  }

  private void setReadTimeout(int ms) throws IOException {
    if (ms == readTimeout) return;
    socket.setSoTimeout(ms);
    readTimeout = ms;
  }

  private boolean hasPendingOutput() {
    return sink.hasPendingVideo() || sink.hasPendingAudio();
  }

  private void pollOutput() {
    if (sink.hasPendingVideo()) sink.drainVideo();
    if (sink.hasPendingAudio()) sink.drainAudio();
    lastOutputPoll = clock.getAsLong();
    if (starting && !sink.waitingForVideo()) starting = false;
  }

  private long remainingNanos() throws IOException {
    long left = deadline - clock.getAsLong();
    if (left <= 0) throw new IOException(accepted ? "NO_VIDEO" : "Timeout");
    return left;
  }

  private int u8() throws IOException {
    received++;
    return in.readUnsignedByte();
  }

  private int u24() throws IOException {
    return u8() << 16 | u8() << 8 | u8();
  }

  private long u32() throws IOException {
    received += 4;
    return in.readInt() & 0xffffffffL;
  }

  private void put24(int n) throws IOException {
    out.writeByte(n >>> 16);
    out.writeShort(n);
  }

  private void send(int type, int stream, byte[] body) throws IOException {
    int cs = type < 8 ? 2 : 3;
    out.writeByte(cs);
    put24(0);
    put24(body.length);
    out.writeByte(type);
    out.writeInt(Integer.reverseBytes(stream));
    for (int i = 0; i < body.length; i += 128) {
      if (i != 0) out.writeByte(192 | cs);
      out.write(body, i, Math.min(128, body.length - i));
    }
    out.flush();
  }

  private void control(int type, long value, int extra) throws IOException {
    ByteArrayOutputStream b = new ByteArrayOutputStream();
    DataOutputStream d = new DataOutputStream(b);
    if (type == 4) d.writeShort(extra);
    d.writeInt((int) value);
    if (type == 6) d.writeByte(extra);
    send(type, 0, b.toByteArray());
  }

  private void amf(DataOutputStream d, Object v) throws IOException {
    if (v == null) d.writeByte(5);
    else if (v instanceof String) {
      d.writeByte(2);
      d.writeUTF((String) v);
    } else if (v instanceof Number) {
      d.writeByte(0);
      d.writeDouble(((Number) v).doubleValue());
    } else {
      Object[] a = (Object[]) v;
      d.writeByte(3);
      for (int i = 0; i < a.length; i += 2) {
        d.writeUTF((String) a[i]);
        amf(d, a[i + 1]);
      }
      d.writeShort(0);
      d.writeByte(9);
    }
  }

  private void reply(int stream, Object... args) throws IOException {
    ByteArrayOutputStream b = new ByteArrayOutputStream();
    DataOutputStream d = new DataOutputStream(b);
    for (Object arg : args) amf(d, arg);
    send(20, stream, b.toByteArray());
  }

  private String string(DataInputStream d) throws IOException {
    if (d.readUnsignedByte() != 2) throw new IOException("Expected AMF string");
    int n = d.readUnsignedShort();
    if (n > 2048) throw new IOException("Long command");
    byte[] b = new byte[n];
    d.readFully(b);
    return new String(b, StandardCharsets.UTF_8);
  }

  private void command(DataInputStream d) throws IOException {
    String name = string(d);
    if (d.readUnsignedByte() != 0) throw new IOException("Missing transaction");
    double id = d.readDouble();
    switch (name) {
      case "connect":
        if (connected) throw new IOException("Duplicate connect");
        connected = true;
        control(5, 2500000, 0);
        control(6, 2500000, 2);
        reply(
            0,
            "_result",
            id,
            new Object[] {"fmsVer", "FMS/3,5,7,7009", "capabilities", 31},
            new Object[] {
              "level",
              "status",
              "code",
              "NetConnection.Connect.Success",
              "description",
              "Connected",
              "objectEncoding",
              0
            });
        break;
      case "releaseStream":
      case "FCPublish":
        reply(0, "_result", id, null, null);
        break;
      case "createStream":
        reply(0, "_result", id, null, 1);
        break;
      case "publish":
        if (!connected || accepted || d.readUnsignedByte() != 5 || !key.equals(string(d))) {
          reply(
              1,
              "onStatus",
              0,
              null,
              new Object[] {
                "level",
                "error",
                "code",
                "NetStream.Publish.BadName",
                "description",
                "Check stream key"
              });
          throw new IOException("KEY");
        }
        accepted = true;
        control(4, 1, 0);
        reply(
            1,
            "onStatus",
            0,
            null,
            new Object[] {
              "level", "status", "code", "NetStream.Publish.Start", "description", "Publishing"
            });
        sink.published();
        starting = sink.waitingForVideo();
        deadline = clock.getAsLong() + 15_000_000_000L;
        setReadTimeout(15000);
        break;
      case "FCUnpublish":
        finishing = true;
        finishPublisher();
        throw new EOFException();
      case "deleteStream":
      case "closeStream":
        throw new EOFException();
    }
  }

  private void finishPublisher() throws IOException {
    // FFmpeg may send deleteStream in a separate write after FCUnpublish.
    // Give that final write a short grace period, without holding the next sender indefinitely.
    if (!accepted) return;
    long end = System.nanoTime() + 200_000_000L;
    byte[] tail = new byte[4096];
    int used = 0;
    while (used < tail.length) {
      long left = end - System.nanoTime();
      if (left <= 0) return;
      socket.setSoTimeout((int) Math.max(1L, left / 1_000_000L));
      try {
        int n = in.read(tail, used, tail.length - used);
        if (n < 0) return;
        used += n;
      } catch (java.net.SocketTimeoutException done) {
        return;
      }
    }
  }

  private void dispatch(Chunk c) throws IOException {
    if (accepted && c.type != 8 && c.type != 9 && hasPendingOutput()) pollOutput();
    DataInputStream d = new DataInputStream(new ByteArrayInputStream(c.data));
    switch (c.type) {
      case 1:
        unit = d.readInt();
        if (unit < 1 || unit > 1048576) throw new IOException("Chunk size");
        break;
      case 2:
        Chunk other = streams.get(d.readInt());
        if (other != null && other.data != null) {
          reserved -= other.size;
          other.data = null;
        }
        break;
      case 4:
        if (d.readUnsignedShort() == 6) control(4, d.readInt(), 7);
        break;
      case 5:
        window = Math.max(32768, d.readInt() & 0xffffffffL);
        break;
      case 17:
        if (d.readUnsignedByte() == 0) command(d);
        break;
      case 20:
        command(d);
        break;
      case 8:
      case 9:
        if (accepted) {
          sink.packet(c.type == 9, c.data, c.clock);
          if (c.type == 9) {
            // Video may keep arriving after the last AAC packet, preventing socket timeouts.
            if (sink.hasPendingAudio()) sink.drainAudio();
            lastOutputPoll = clock.getAsLong();
          }
          if (starting && !sink.waitingForVideo()) {
            starting = false;
            setReadTimeout(15000);
          }
        }
        break;
    }
  }

  private void acknowledge() throws IOException {
    control(3, received, 0);
    acknowledged = received;
  }

  private void readPayload(Chunk chunk, int length) throws IOException {
    // The sender can pause for an acknowledgement inside a single large RTMP chunk.
    // Keep the RTMP boundary intact while splitting the underlying socket reads.
    while (length > 0) {
      long credit = window - (received - acknowledged);
      boolean split = window != 0 && length > credit;
      int part = split ? (int) Math.max(0, credit) : length;
      in.readFully(chunk.data, chunk.pos, part);
      chunk.pos += part;
      received += part;
      length -= part;
      if (split) acknowledge();
    }
  }

  public void run() throws IOException {
    deadline = clock.getAsLong() + 12_000_000_000L;
    socket.setTcpNoDelay(true);
    if (in.readUnsignedByte() != 3) throw new IOException("RTMP version");
    byte[] c1 = new byte[1536], s1 = new byte[1536];
    in.readFully(c1);
    new SecureRandom().nextBytes(s1);
    Arrays.fill(s1, 0, 8, (byte) 0);
    out.writeByte(3);
    out.write(s1);
    out.write(c1);
    out.flush();
    in.readFully(c1);
    received = 3073;
    while (!socket.isClosed()) {
      if (starting) remainingNanos();
      int b = u8(), fmt = b >>> 6, cs = b & 63;
      if (cs == 0) cs = 64 + u8();
      else if (cs == 1) cs = 64 + u8() + (u8() << 8);
      Chunk c = streams.get(cs);
      if (c == null) {
        if (fmt != 0 || streams.size() >= 32) throw new IOException("Chunk header");
        c = new Chunk();
        streams.put(cs, c);
      }
      if (fmt != 3 && c.data != null) throw new IOException("Incomplete chunk");
      long ts = 0;
      if (fmt < 3) {
        ts = u24();
        c.extended = ts == 0xffffff;
        if (fmt <= 1) {
          c.size = u24();
          c.type = u8();
        }
        if (fmt == 0) u32();
      }
      if (c.extended) ts = u32();
      if (c.data == null) {
        if (fmt != 3) c.delta = ts;
        c.clock = (fmt == 0 ? ts : c.clock + c.delta) & 0xffffffffL;
        if (c.size > LIMIT || reserved + c.size > LIMIT * 2 || (!accepted && c.size > 65536))
          throw new IOException("Message size");
        reserved += c.size;
        c.data = new byte[c.size];
        c.pos = 0;
      }
      readPayload(c, Math.min(unit, c.size - c.pos));
      if (c.pos == c.size) {
        dispatch(c);
        if (c.data != null) {
          reserved -= c.size;
          c.data = null;
        }
      }
      // Leave room for another chunk and its largest header before the peer has to pause.
      long ackAt = Math.max(window / 2, window - unit - 18L);
      if (window != 0 && received - acknowledged >= ackAt) acknowledge();
    }
  }
}
