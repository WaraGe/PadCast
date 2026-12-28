package dev.warage.padcast;

import java.net.InetAddress;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

public final class LanSelectionTest {
  private static void check(boolean ok, String message) {
    if (!ok) throw new AssertionError(message);
  }

  public static void main(String[] args) throws Exception {
    InetAddress wifi = InetAddress.getByName("192.168.1.8");
    InetAddress wired = InetAddress.getByName("10.0.0.5");
    InetAddress other = InetAddress.getByName("172.16.0.3");
    List<InetAddress> both = Arrays.asList(wifi, wired);
    List<InetAddress> reversed = Arrays.asList(InetAddress.getByName("10.0.0.5"), wifi);
    List<InetAddress> replacement = Arrays.asList(other, wifi);
    List<InetAddress> none = Collections.emptyList();
    LanSelection lan = new LanSelection();
    check(lan.forStart(both) == null, "nothing displayed yet");
    check(wifi.equals(lan.display(both)), "initial selection");
    lan.next();
    check(wired.equals(lan.display(both)), "change address");
    check(wired.equals(lan.forStart(reversed)), "reordered before start");
    check(!lan.changed(reversed), "reordering must not rebuild the card");
    check(wired.equals(lan.display(reversed)), "reordered on redraw");
    lan.next();
    check(wifi.equals(lan.display(both)), "wrap selection");
    check(wifi.equals(lan.display(replacement)), "retain address when another one changes");
    check(lan.forStart(Collections.singletonList(other)) == null, "lost selection before start");
    check(other.equals(lan.display(Collections.singletonList(other))), "show replacement");
    check(other.equals(lan.forStart(Collections.singletonList(other))), "start after redraw");
    check(lan.forStart(none) == null && lan.display(none) == null, "offline");
    lan.next();
    check(lan.forStart(both) == null, "do not bind an unseen address on reconnect");
    check(wifi.equals(lan.display(both)), "reconnect");
    System.out.println("PASS LAN selection, network changes and reconnect");
  }
}
