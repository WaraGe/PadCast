package dev.warage.padcast;

import android.media.*;
import android.view.Surface;
import java.io.*;
import java.nio.ByteBuffer;
import java.util.Arrays;
import java.util.function.IntSupplier;

/** Decoders and their buffers belong to the socket worker. */
final class Player implements Rtmp.Sink, AutoCloseable {
  interface Events {
    void status(String state);

    void size(int w, int h);

    void stats(int fps, long kbps);
  }

  private final Surface display;
  private final Events events;
  private MediaCodec video, audio;
  private AudioTrack sound;
  private final AacStream aac = new AacStream();
  private final PcmQueue samples = new PcmQueue(this::writeSound);
  private long retrySoundAt, lastAudioInput;
  private int pendingAudio;
  private Avc avc;
  private final MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();
  private boolean started, waitKey = true;
  private long last, bytes;
  private int frames;
  private final VideoDrain videoDrain = new VideoDrain();
  private final IntSupplier videoInput = () -> video.dequeueInputBuffer(18_000);
  private final Runnable videoOutput = this::drainVideo;
  private int videoInputSize = 2 * 1024 * 1024;

  Player(Surface surface, Events listener, boolean mute) {
    display = surface;
    events = listener;
    samples.mute(mute);
  }

  void mute(boolean value) {
    samples.mute(value);
  }

  public void published() {
    events.status("connected");
  }

  public boolean waitingForVideo() {
    return !started;
  }

  public boolean hasPendingVideo() {
    return videoDrain.shouldPoll(System.nanoTime());
  }

  public void drainVideo() {
    if (video != null) drain(video, true);
  }

  public boolean hasPendingAudio() {
    return pendingAudio > 0 || samples.hasPending();
  }

  private void expireAudio() {
    // Bound retries during a pause. A late decoder buffer must not play over resumed audio.
    if (!hasPendingAudio() || System.nanoTime() - lastAudioInput < 500_000_000L) return;
    if (pendingAudio > 0) resetSound();
    else samples.clear();
  }

  public void drainAudio() {
    if (samples.takeReset()) resetSound();
    expireAudio();
    if (!hasPendingAudio() || !samples.audible()) return;
    try {
      samples.drain();
      if (pendingAudio > 0) drain(audio, false);
    } catch (RuntimeException unavailable) {
      audioFailed();
    }
  }

  private void audioFailed() {
    // Some senders publish their AAC header only once. Retry on fresh data, never sleep.
    resetSound();
    aac.failed(System.nanoTime());
  }

  private static void release(MediaCodec codec) {
    if (codec != null)
      try {
        codec.release();
      } catch (RuntimeException ignored) {
      }
  }

  private void resetSound() {
    release(audio);
    audio = null;
    pendingAudio = 0;
    samples.clear();
    retrySoundAt = 0;
    releaseTrack();
  }

  private void releaseTrack() {
    AudioTrack track = sound;
    sound = null;
    if (track != null)
      try {
        track.release();
      } catch (IllegalStateException alreadyClosed) {
        // A lost output route must not interrupt video.
      }
  }

  public void close() {
    release(video);
    video = null;
    videoDrain.reset();
    resetSound();
  }

  private void configureVideo(Avc next) throws IOException {
    avc = next;
    release(video);
    video = null;
    videoDrain.reset();
    waitKey = true;
    MediaFormat f = MediaFormat.createVideoFormat("video/avc", avc.width, avc.height);
    f.setByteBuffer("csd-0", ByteBuffer.wrap(avc.sps));
    f.setByteBuffer("csd-1", ByteBuffer.wrap(avc.pps));
    f.setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, videoInputSize);
    video = MediaCodec.createDecoderByType("video/avc");
    video.configure(f, display, null, 0);
    video.start();
    events.size(avc.width, avc.height);
  }

  public void packet(boolean picture, byte[] b, long ms) throws IOException {
    if (samples.takeReset()) resetSound();
    bytes += b.length;
    drainVideo();
    if (picture) {
      if (b.length < 5 || (b[0] & 15) != 7 || (b[0] & 128) != 0) throw new IOException("AVC");
      if (b[1] == 0) {
        Avc next = new Avc(b);
        if (avc != null && Arrays.equals(avc.sps, next.sps) && Arrays.equals(avc.pps, next.pps)) {
          // A sender can switch NAL length prefixes without changing the decoder configuration.
          avc = next;
          return;
        }
        configureVideo(next);
      } else if (b[1] == 1 && video != null) {
        boolean keyFrame = ((b[0] & 255) >> 4) == 1;
        if (waitKey && !keyFrame) return;
        if (keyFrame) {
          Avc next = avc.configForKeyFrame(b);
          if (next != avc) configureVideo(next);
        }
        waitKey = !feedVideo(b, Avc.presentationTimeUs(b, ms), keyFrame);
      }
    } else if (b.length >= 2 && ((b[0] & 255) >> 4) == 10) {
      if (b[1] == 0) {
        if (aac.configure(b)) resetSound();
      } else if (b[1] == 1 && b.length >= 4 && samples.audible() && aac.ready(System.nanoTime())) {
        try {
          expireAudio();
          if (audio == null) startAudio();
          feedAudio(b, ms * 1000);
        } catch (IOException | RuntimeException unavailable) {
          audioFailed();
        }
      }
    }
    long now = System.nanoTime(), duration = now - last;
    if (started && duration >= 1000000000L) {
      events.stats((int) (frames * 1000000000L / duration), bytes * 8000000L / duration);
      bytes = 0;
      frames = 0;
      last = now;
    }
  }

  private boolean feedVideo(byte[] data, long pts, boolean keyFrame) throws IOException {
    while (true) {
      int slot = VideoDrain.inputSlot(keyFrame, videoInput, videoOutput);
      if (slot < 0) return false;
      ByteBuffer dst = video.getInputBuffer(slot);
      if (dst == null) throw new IOException("Video input unavailable");
      dst.clear();
      int size = avc.writeFrame(data, dst);
      if (size > dst.capacity()) {
        // Grow at most once per session. A fresh decoder must start with a key frame.
        if (videoInputSize == Avc.MAX_FRAME_SIZE) throw new IOException("Frame size");
        videoInputSize = Avc.MAX_FRAME_SIZE;
        configureVideo(avc);
        if (!keyFrame) return false;
        continue;
      }
      video.queueInputBuffer(slot, 0, size, pts, 0);
      videoDrain.queued(System.nanoTime());
      drainVideo();
      return true;
    }
  }

  // Keep the latest AAC header across mute, but never reuse pre-mute decoder output.
  private void startAudio() throws IOException {
    MediaFormat f = MediaFormat.createAudioFormat("audio/mp4a-latm", aac.rate, aac.channels);
    f.setByteBuffer("csd-0", aac.codecData());
    audio = MediaCodec.createDecoderByType("audio/mp4a-latm");
    audio.configure(f, null, null, 0);
    audio.start();
  }

  private void feedAudio(byte[] data, long pts) throws IOException {
    drain(audio, false);
    int slot = audio.dequeueInputBuffer(18000);
    if (slot < 0) return;
    ByteBuffer dst = audio.getInputBuffer(slot);
    int size = data.length - 2;
    if (dst == null || dst.capacity() < size) throw new IOException("Audio frame size");
    dst.clear();
    dst.put(data, 2, size);
    audio.queueInputBuffer(slot, 0, size, pts, 0);
    pendingAudio++;
    lastAudioInput = System.nanoTime();
    drain(audio, false);
  }

  private void openSound(MediaFormat f) {
    int hz = f.getInteger(MediaFormat.KEY_SAMPLE_RATE);
    int mask =
        f.getInteger(MediaFormat.KEY_CHANNEL_COUNT) == 1
            ? AudioFormat.CHANNEL_OUT_MONO
            : AudioFormat.CHANNEL_OUT_STEREO;
    sound =
        new AudioTrack.Builder()
            .setAudioAttributes(
                new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).build())
            .setAudioFormat(
                new AudioFormat.Builder()
                    .setSampleRate(hz)
                    .setChannelMask(mask)
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .build())
            .setBufferSizeInBytes(
                Math.max(
                    16384,
                    AudioTrack.getMinBufferSize(hz, mask, AudioFormat.ENCODING_PCM_16BIT)
                        * 2))
            .build();
    sound.play();
  }

  private void writeSound(ByteBuffer data) {
    // Retry a lost route once without restarting AAC or blocking the video thread.
    for (int attempt = 0; attempt < 2; attempt++) {
      if (sound == null) {
        if (retrySoundAt != 0 && System.nanoTime() - retrySoundAt < 0) return;
        try {
          openSound(audio.getOutputFormat());
        } catch (IllegalStateException | UnsupportedOperationException unavailable) {
          releaseTrack();
          retrySoundAt = System.nanoTime() + 1_000_000_000L;
          return;
        }
      }
      if (!samples.audible()) return;
      int written = sound.write(data, data.remaining(), AudioTrack.WRITE_NON_BLOCKING);
      if (written >= 0) return;
      releaseTrack();
      if (written != AudioTrack.ERROR_DEAD_OBJECT || attempt == 1) {
        retrySoundAt = System.nanoTime() + 1_000_000_000L;
        return;
      }
    }
  }

  private void drain(MediaCodec codec, boolean picture) {
    while (true) {
      int slot = codec.dequeueOutputBuffer(info, 0);
      if (slot == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
        if (!picture) {
          releaseTrack();
          samples.clear();
          retrySoundAt = 0;
        }
        continue;
      }
      if (slot < 0) return;
      if (picture) {
        codec.releaseOutputBuffer(slot, true);
        videoDrain.rendered();
        frames++;
        if (!started) {
          started = true;
          last = System.nanoTime();
          bytes = 0;
          frames = 0;
          events.status("playing");
        }
      } else {
        if (pendingAudio > 0 && info.size > 0) pendingAudio--;
        ByteBuffer pcm = codec.getOutputBuffer(slot);
        if (pcm != null && info.size > 0) samples.offer(pcm);
        codec.releaseOutputBuffer(slot, false);
      }
    }
  }
}
