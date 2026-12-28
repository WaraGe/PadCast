package dev.warage.padcast;

import java.net.InetAddress;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** Keep the address shown on the receiver card stable across network enumeration changes. */
final class LanSelection {
  private List<InetAddress> shown = Collections.emptyList();
  private InetAddress selected;

  boolean changed(List<InetAddress> current) {
    // MainActivity deduplicates addresses. Reordering alone should not reset the UI.
    return shown.size() != current.size() || !shown.containsAll(current);
  }

  InetAddress display(List<InetAddress> current) {
    if (changed(current)) {
      shown = new ArrayList<>(current);
      if (!shown.contains(selected)) selected = shown.isEmpty() ? null : shown.get(0);
    }
    return selected;
  }

  void next() {
    if (!shown.isEmpty()) selected = shown.get((shown.indexOf(selected) + 1) % shown.size());
  }

  // A change between rendering the card and tapping Start must not silently switch networks.
  InetAddress forStart(List<InetAddress> current) {
    return selected != null && current.contains(selected) ? selected : null;
  }
}
