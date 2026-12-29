package dev.warage.padcast;

import java.net.InetAddress;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

public final class LanSelectionTest {
  private static void check(boolean ok, String message) {
    if (!ok) throw new AssertionError(message);
  }

  public static void main(String[] args) throws Exception {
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
    check(lan.forStart(both) == null, "nothing displayed yet");
    check(wifi.equals(lan.display(both)), "initial selection");
    lan.next();
    check(wired.equals(lan.display(both)), "change address");
    check(wired.equals(lan.forStart(reversed).address), "reordered before start");
    check(!lan.changed(reversed), "reordering must not rebuild the card");
    check(wired.equals(lan.display(reversed)), "reordered on redraw");
    lan.next();
    check(wifi.equals(lan.display(both)), "wrap selection");
    check(wifi.equals(lan.display(replacement)), "retain address when another one changes");
    check(lan.forStart(Collections.singletonMap(other, 303L)) == null, "lost selection before start");
    check(other.equals(lan.display(Collections.singletonMap(other, 303L))), "show replacement");
    check(other.equals(lan.forStart(Collections.singletonMap(other, 303L)).address), "start after redraw");
    check(lan.forStart(none) == null && lan.display(none) == null, "offline");
    lan.next();
    check(lan.forStart(both) == null, "do not bind an unseen address on reconnect");
    check(wifi.equals(lan.display(both)), "reconnect");
    LanSelection.Binding active = lan.forStart(both);
    check(active.isCurrent(reversed), "unrelated network reordering");
    check(active.isCurrent(replacement), "unrelated network replacement");
    check(!active.isCurrent(none), "active network disconnected");
    Map<InetAddress, Long> reused = new LinkedHashMap<>(both);
    reused.put(InetAddress.getByName("192.168.1.8"), 404L);
    check(lan.changed(reused), "same IP on a new network must refresh the card");
    check(!active.isCurrent(reused), "old key must expire when another LAN reuses the IP");
    check(lan.forStart(reused) == null, "network changed before Start");
    check(wifi.equals(lan.display(reused)), "show the replacement network");
    check(lan.forStart(reused).network == 404L, "fresh start on replacement network");
    check(!active.isCurrent(reused), "redraw cannot migrate an active session");
    System.out.println("PASS LAN selection, network replacement, address reuse and reconnect");
  }
}
