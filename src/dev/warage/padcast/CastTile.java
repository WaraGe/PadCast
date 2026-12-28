package dev.warage.padcast;

import android.app.PendingIntent;
import android.content.Intent;
import android.os.Build;
import android.service.quicksettings.TileService;

public final class CastTile extends TileService {
  @Override
  public void onClick() {
    if (isLocked()) unlockAndRun(this::open);
    else open();
  }

  @SuppressWarnings("deprecation")
  private void open() {
    Intent intent =
        Intent.makeMainActivity(new android.content.ComponentName(this, MainActivity.class));
    intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP);
    if (Build.VERSION.SDK_INT >= 34)
      startActivityAndCollapse(
          PendingIntent.getActivity(this, 0, intent, PendingIntent.FLAG_IMMUTABLE));
    else startActivityAndCollapse(intent);
  }
}
