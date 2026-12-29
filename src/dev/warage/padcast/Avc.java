package dev.warage.padcast;

import java.io.*;
import java.nio.ByteBuffer;
import java.util.Arrays;

/** Convert AVCDecoderConfigurationRecord + length-prefixed NALs to Annex B. */
public final class Avc {
  public int width, height;
  public byte[] sps, pps;
  private int length;
  static final int MAX_FRAME_SIZE = 4 * 1024 * 1024;
  private static final byte[] START_CODE = {0, 0, 0, 1};

  private static IOException invalid() {
    return new IOException("AVC");
  }

  // FLV carries a signed 24-bit composition offset in milliseconds, relative to decode time.
  public static long presentationTimeUs(byte[] data, long decodeTimeMs) throws IOException {
    if (data.length < 5) throw invalid();
    int offset = (data[2] << 16) | ((data[3] & 255) << 8) | (data[4] & 255);
    return (decodeTimeMs + offset) * 1000L;
  }

  private static byte[] nal(ByteBuffer b) throws IOException {
    int n = b.getShort() & 65535;
    if (n < 1 || n > b.remaining()) throw invalid();
    byte[] data = new byte[n + 4];
    data[3] = 1;
    b.get(data, 4, n);
    return data;
  }

  public Avc(byte[] data) throws IOException {
    try {
      ByteBuffer b = ByteBuffer.wrap(data);
      b.position(9);
      length = (b.get() & 3) + 1;
      int count = b.get() & 31;
      for (int i = 0; i < count; i++) {
        byte[] n = nal(b);
        if (i == 0) sps = n;
      }
      count = b.get() & 255;
      for (int i = 0; i < count; i++) {
        byte[] n = nal(b);
        if (i == 0) pps = n;
      }
      if (sps == null || pps == null || (sps[4] & 31) != 7 || (pps[4] & 31) != 8) throw invalid();
      dimensions();
    } catch (RuntimeException e) {
      throw invalid();
    }
  }

  private Avc(int length, byte[] sps, byte[] pps) throws IOException {
    this.length = length;
    this.sps = sps;
    this.pps = pps;
    dimensions();
  }

  private int nalLength(byte[] data, int p) throws IOException {
    if (length > data.length - p) throw invalid();
    int n = 0;
    for (int i = 0; i < length; i++) n = (n << 8) | (data[p++] & 255);
    if (n <= 0 || n > data.length - p) throw invalid();
    return n;
  }

  // Some publishers change resolution with in-band SPS/PPS instead of a new FLV header.
  // Only switch on an unambiguous pair followed by an IDR slice.
  public Avc configForKeyFrame(byte[] data) throws IOException {
    byte[] sequence = null, picture = null;
    for (int p = 5; p < data.length; ) {
      int n = nalLength(data, p);
      p += length;
      int type = data[p] & 31;
      if (type == 7 || type == 8) {
        if (n > 65535 || (type == 7 ? sequence != null : picture != null)) return this;
        byte[] parameter = new byte[n + 4];
        parameter[3] = 1;
        System.arraycopy(data, p, parameter, 4, n);
        if (type == 7) sequence = parameter;
        else picture = parameter;
      } else if (type >= 1 && type <= 5) {
        if (type != 5 || sequence == null || picture == null) return this;
        if (Arrays.equals(sequence, sps) && Arrays.equals(picture, pps)) return this;
        return new Avc(length, sequence, picture);
      }
      p += n;
    }
    return this;
  }

  private int frameSize(byte[] data) throws IOException {
    int size = 0;
    for (int p = 5; p < data.length; ) {
      int n = nalLength(data, p);
      if (n > MAX_FRAME_SIZE - size - START_CODE.length) throw invalid();
      size += START_CODE.length + n;
      p += length + n;
    }
    if (size == 0) throw invalid();
    return size;
  }

  private void putFrame(byte[] data, ByteBuffer out) throws IOException {
    for (int p = 5; p < data.length; ) {
      int n = nalLength(data, p);
      p += length;
      out.put(START_CODE);
      out.put(data, p, n);
      p += n;
    }
  }

  // Return the required Annex B size. Leave the codec buffer untouched if it is too small.
  public int writeFrame(byte[] data, ByteBuffer out) throws IOException {
    int size = frameSize(data);
    if (size <= out.remaining()) putFrame(data, out);
    return size;
  }

  public byte[] frame(byte[] data) throws IOException {
    byte[] result = new byte[frameSize(data)];
    putFrame(data, ByteBuffer.wrap(result));
    return result;
  }

  private byte[] rbsp;
  private int pos;

  private int read(int n) throws IOException {
    if (pos + n > rbsp.length * 8) throw invalid();
    int v = 0;
    while (n-- > 0) {
      v = (v << 1) | ((rbsp[pos / 8] >> (7 - pos % 8)) & 1);
      pos++;
    }
    return v;
  }

  private int ue() throws IOException {
    int zeros = 0;
    while (read(1) == 0) if (++zeros > 20) throw invalid();
    return (1 << zeros) - 1 + read(zeros);
  }

  private void dimensions() throws IOException {
    ByteArrayOutputStream raw = new ByteArrayOutputStream();
    for (int i = 5; i < sps.length; i++) {
      if (i >= 7 && sps[i] == 3 && sps[i - 1] == 0 && sps[i - 2] == 0) continue;
      raw.write(sps[i]);
    }
    rbsp = raw.toByteArray();
    int profile = read(8);
    read(16);
    ue();
    if (profile != 66 && profile != 77 && profile != 88) {
      if (ue() != 1 || ue() != 0 || ue() != 0) throw invalid();
      read(1);
      if (read(1) != 0)
        for (int j = 0; j < 8; j++)
          if (read(1) != 0) {
            int last = 8, next = 8;
            for (int k = 0; k < (j < 6 ? 16 : 64); k++) {
              if (next != 0) {
                int x = ue();
                next = (last + ((x & 1) == 0 ? -x / 2 : (x + 1) / 2)) & 255;
              }
              if (next != 0) last = next;
            }
          }
    }
    ue();
    int order = ue();
    if (order == 0) ue();
    else if (order == 1) {
      read(1);
      ue();
      ue();
      int m = ue();
      if (m > 255) throw invalid();
      while (m-- > 0) ue();
    }
    ue();
    read(1);
    int w = ue() + 1, h = ue() + 1, field = 1 - read(1);
    if (field == 1) read(1);
    read(1);
    width = w * 16;
    height = h * 16 * (1 + field);
    if (read(1) != 0) {
      width -= 2 * (ue() + ue());
      height -= 2 * (1 + field) * (ue() + ue());
    }
    if (width < 16 || height < 16 || width > 4096 || height > 4096 || width * height > 9437184)
      throw invalid();
  }
}
