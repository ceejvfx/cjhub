package com.cjd.ziijhayhub;

import android.app.PendingIntent;
import android.content.Intent;
import android.os.Build;
import android.service.quicksettings.Tile;
import android.service.quicksettings.TileService;

/** Quick Settings tile: opens CJ Hub and runs an update check.
 *  (A tile, not a home-screen widget.) */
public class CheckUpdatesTileService extends TileService {

    @Override
    public void onStartListening() {
        super.onStartListening();
        try {
            Tile tile = getQsTile();
            if (tile == null) return;
            tile.setLabel("CJ Hub updates");
            if (Build.VERSION.SDK_INT >= 29) tile.setSubtitle("Tap to check");
            tile.setState(Tile.STATE_INACTIVE);
            tile.updateTile();
        } catch (Throwable ignored) { }
    }

    @Override
    public void onClick() {
        super.onClick();
        try {
            Intent intent = new Intent(this, MainActivity.class);
            intent.putExtra(MainActivity.EXTRA_CHECK_UPDATES, true);
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK
                    | Intent.FLAG_ACTIVITY_CLEAR_TOP);
            if (isLocked()) {
                unlockAndRun(() -> launch(intent));
            } else {
                launch(intent);
            }
        } catch (Throwable ignored) { }
    }

    private void launch(Intent intent) {
        try {
            if (Build.VERSION.SDK_INT >= 34) {
                PendingIntent pi = PendingIntent.getActivity(this, 0, intent,
                        PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
                startActivityAndCollapse(pi);
            } else {
                startActivityAndCollapse(intent);
            }
        } catch (Throwable ignored) { }
    }
}
