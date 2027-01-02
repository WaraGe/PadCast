package dev.warage.padcast;

import java.net.InetAddress;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

public final class LanSelectionTest {
  private static void check(boolean ok, String message) {
    if (!ok) throw new AssertionError(message);
  }

  private static void checkNetworkUpdates() {
    class Queue {
      Runnable pending;
      long delay;
      int posts, checks;

      void post(Runnable task, long ms) {
        check(pending == null, "duplicate network check");
        pending = task;
        delay = ms;
        posts++;
      }

      void remove(Runnable task) {
        check(task == pending, "removed the wrong check");
        pending = null;
      }

      void tick(long expected) {
        check(pending != null && delay == expected, "missing or delayed network check");
        Runnable task = pending;
        pending = null;
        task.run();
      }
    }
    Queue queue = new Queue();
    NetworkChecks monitor = new NetworkChecks(queue::post, queue::remove, () -> queue.checks++);
    monitor.monitor(true, true);
    for (int i = 0; i < 100; i++) monitor.changed();
    check(queue.posts == 1, "callbacks postponed the original check");
    queue.tick(800);
    check(queue.checks == 1 && queue.pending == null, "polling despite available callback");

    monitor.monitor(true, false);
    for (int i = 0; i < 100; i++) {
      monitor.monitor(true, false); // Redrawing the card must not postpone the fallback.
      queue.tick(3000);
    }
    check(queue.checks == 101 && queue.posts == 102, "fallback stopped or moved");
    monitor.changed(); // Starting reception should trigger an earlier check.
    queue.tick(800);
    monitor.monitor(false, false);
    monitor.changed();
    check(queue.pending == null, "background check");
    monitor.monitor(true, false);
    monitor.monitor(true, true);
    check(queue.pending == null, "fallback retained after registration succeeded");

    int before = queue.posts;
    for (int i = 0; i < 100; i++) monitor.retry();
    monitor.monitor(true, true);
    check(queue.posts == before + 1, "failed interfaces scheduled duplicate retries");
    queue.tick(3000);
    check(queue.pending == null, "successful retry triggered permanent polling");
    monitor.retry();
    monitor.changed();
    monitor.retry();
    queue.tick(800);
    check(queue.pending == null, "retry postponed a pending callback");
    monitor.retry();
    monitor.monitor(false, false);
    monitor.retry();
    check(queue.pending == null, "retry while backgrounded");
  }

  public static void main(String[] args) throws Exception {
    checkNetworkUpdates();
    InetAddress wifi = InetAddress.getByName("192.168.1.8");
    InetAddress wired = InetAddress.getByName("10.0.0.5");
    InetAddress other = InetAddress.getByName("172.16.0.3");
    Map<InetAddress, Long> both = new LinkedHashMap<>();
    both.put(wifi, 101L);
    both.put(wired, 202L);
    Map<InetAddress, Long> reversed = new LinkedHashMap<>();
    reversed.put(InetAddress.getByName("10.0.0.5"), 202L);
    reversed.put(wifi, 101L);
    Map<InetAddress, Long> replacement = new LinkedHashMap<>();
    replacement.put(other, 303L);
    replacement.put(wifi, 101L);
    Map<InetAddress, Long> none = Collections.emptyMap();
    LanSelection lan = new LanSelection();
    check(lan.display(both, true) == null, "partial first scan advertised an unverified address");
    check(!lan.hasAlternatives() && lan.changed(none), "empty retry must clear checking state");
    check(lan.display(none, false) == null && !lan.changed(none), "confirmed offline");
    check(lan.forStart(both) == null, "nothing displayed yet");
    check(wifi.equals(lan.display(both, false)), "initial selection");
    check(lan.next(replacement) == null, "do not cycle a stale list");
    check(wifi.equals(lan.forStart(both).address), "stale tap must not change selection");
    check(wired.equals(lan.next(reversed)), "cycle in displayed order");
    // Rebuilding the home card must not replace Ethernet with the first Wi-Fi result.
    Map<InetAddress, Long> wifiOnly = Collections.singletonMap(wifi, 101L);
    check(wired.equals(lan.display(wifiOnly, true)), "partial redraw discarded Ethernet");
    check(wired.equals(lan.display(none, true)), "empty partial redraw lost selection");
    check(lan.hasAlternatives() && lan.changed(reversed), "retry skipped on equal snapshot");
    check(lan.next(both) == null, "cycled before finishing the retry");
    check(lan.forStart(wifiOnly) == null, "bound an unconfirmed replacement");
    check(wired.equals(lan.display(reversed, false)), "retry did not restore Ethernet");
    check(lan.forStart(reversed).network == 202L, "retry changed network handle");
    check(wired.equals(lan.forStart(reversed).address), "reordered before start");
    check(!lan.changed(reversed), "reordering must not rebuild the card");
    check(wired.equals(lan.display(reversed, false)), "reordered on redraw");
    check(wifi.equals(lan.next(both)), "wrap selection");
    check(wifi.equals(lan.forStart(both).address), "start on the address shown after cycling");
    check(wifi.equals(lan.display(replacement, false)), "retain address when another one changes");
    check(lan.forStart(Collections.singletonMap(other, 303L)) == null, "lost selection before start");
    check(other.equals(lan.display(Collections.singletonMap(other, 303L), false)), "show replacement");
    check(lan.next(Collections.singletonMap(other, 303L)) == null, "only one address");
    check(other.equals(lan.forStart(Collections.singletonMap(other, 303L)).address), "start after redraw");
    check(lan.forStart(none) == null && lan.display(none, false) == null, "offline");
    check(lan.next(none) == null, "no selection while offline");
    check(lan.forStart(both) == null, "do not bind an unseen address on reconnect");
    check(wifi.equals(lan.display(both, false)), "reconnect");
    LanSelection.Binding active = lan.forStart(both);
    check(active.isCurrent(reversed), "unrelated network reordering");
    check(active.isCurrent(replacement), "unrelated network replacement");
    check(!active.isCurrent(none), "active network disconnected");
    Map<InetAddress, Long> reused = new LinkedHashMap<>(both);
    reused.put(InetAddress.getByName("192.168.1.8"), 404L);
    check(lan.next(reused) == null, "refresh if the network changed behind the same IP");
    check(lan.changed(reused), "same IP on a new network must refresh the card");
    check(!active.isCurrent(reused), "old key must expire when another LAN reuses the IP");
    check(lan.forStart(reused) == null, "network changed before Start");
    check(wifi.equals(lan.display(reused, false)), "show the replacement network");
    check(lan.forStart(reused).network == 404L, "fresh start on replacement network");
    check(!active.isCurrent(reused), "redraw cannot migrate an active session");
    Map<InetAddress, Long> three = new LinkedHashMap<>(both);
    three.put(other, 303L);
    Map<InetAddress, Long> rotated = new LinkedHashMap<>(reversed);
    rotated.put(other, 303L);
    lan.display(three, false);
    check(wired.equals(lan.next(three)), "second address");
    check(other.equals(lan.next(rotated)), "cycle in original order");
    check(wifi.equals(lan.next(rotated)), "wrap in original order");
    lan.next(three);
    lan.display(none, true);
    check(wifi.equals(lan.display(wifiOnly, false)), "confirmed removal kept a stale address");
    check(!lan.hasAlternatives(), "address picker stayed enabled on a single network");
    System.out.println("PASS LAN selection, network replacement, address reuse and reconnect");
  }
}
