package dev.warage.padcast;

import java.net.InetAddress;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Keep the displayed address stable, but never reuse a session on a different network. */
final class LanSelection {
  static final class Binding {
    final InetAddress address;
    final long network;

    Binding(InetAddress address, long network) {
      this.address = address;
      this.network = network;
    }

    boolean isCurrent(Map<InetAddress, Long> current) {
      Long handle = current.get(address);
      return handle != null && handle == network;
    }
  }

  private Map<InetAddress, Long> shown = Collections.emptyMap();
  private InetAddress selected;
  private boolean checking;

  boolean changed(Map<InetAddress, Long> current) {
    // A completed retry must also clear the pending label when the list stayed the same.
    return checking || !shown.equals(current);
  }

  boolean hasAlternatives() {
    return shown.size() > 1;
  }

  InetAddress display(Map<InetAddress, Long> current, boolean incomplete) {
    // The selection outlives a home card. Never seed a new card from a partial scan.
    checking = incomplete;
    if (incomplete) return selected;
    if (changed(current)) {
      shown = new LinkedHashMap<>(current);
      if (!shown.containsKey(selected))
        selected = shown.isEmpty() ? null : shown.keySet().iterator().next();
    }
    return selected;
  }

  // A tap belongs to the choices on screen. Refresh the card if those choices changed.
  InetAddress next(Map<InetAddress, Long> current) {
    if (!hasAlternatives() || changed(current)) return null;
    List<InetAddress> addresses = new ArrayList<>(shown.keySet());
    selected = addresses.get((addresses.indexOf(selected) + 1) % addresses.size());
    return selected;
  }

  // A network change between rendering the card and tapping Start requires a fresh selection.
  Binding forStart(Map<InetAddress, Long> current) {
    if (selected == null) return null;
    Binding binding = new Binding(selected, shown.get(selected));
    return binding.isCurrent(current) ? binding : null;
  }
}
