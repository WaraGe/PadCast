package dev.warage.padcast;

import android.view.Surface;
import java.io.*;
import java.net.*;

final class Receiver implements ReceiverWorker.Session {
  private final InetAddress address;
  private final String key;
  private final Surface surface;
  private final Player.Events events;
  private volatile boolean stopped, muted;
  private volatile ServerSocket server;
  private volatile Socket peer;
  private Player player;

  Receiver(
      InetAddress address, String key, Surface surface, boolean muted, Player.Events listener) {
    this.address = address;
    this.key = key;
    this.surface = surface;
    this.muted = muted;
    events = listener;
  }

  @Override
  public synchronized void mute(boolean value) {
    muted = value;
    if (player != null) player.mute(value);
  }

  private synchronized void attach(Player next) {
    player = next;
    if (next != null) next.mute(muted);
  }

  @Override
  public void shutdown() {
    stopped = true;
    close(server);
    close(peer);
  }

  private static void close(Closeable s) {
    if (s != null)
      try {
        s.close();
      } catch (IOException ignored) {
      }
  }

  @Override
  public void run() {
    boolean listening = false;
    try (ServerSocket s = new ServerSocket()) {
      server = s;
      if (stopped) return;
      s.setReuseAddress(true);
      s.bind(new InetSocketAddress(address, 1935), 1);
      listening = true;
      events.status("ready");
      while (!stopped) {
        try (Socket socket = s.accept()) {
          peer = socket;
          if (stopped) return;
          if (!socket.getInetAddress().isSiteLocalAddress()) continue;
          try (Player decoder = new Player(surface, events, muted)) {
            attach(decoder);
            new Rtmp(socket, key, decoder).run();
          } catch (IOException | RuntimeException e) {
            if (!stopped)
              events.status(
                  "NO_VIDEO".equals(e.getMessage())
                      ? "noVideo"
                      : "KEY".equals(e.getMessage())
                          ? "key"
                          : "AVC".equals(e.getMessage())
                              ? "format"
                              : e instanceof EOFException ? "ended" : "retry");
          } finally {
            attach(null);
          }
        }
      }
    } catch (IOException | RuntimeException e) {
      if (!stopped) events.status(listening ? "listenerLost" : "bind");
    }
  }
}
