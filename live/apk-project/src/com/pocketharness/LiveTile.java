package com.pocketharness.live;

import android.service.quicksettings.Tile;
import android.service.quicksettings.TileService;
import android.widget.Toast;

/** User-added shortcut. Starting Live does not capture the screen or microphone. */
public final class LiveTile extends TileService {
    @Override public void onStartListening() {
        super.onStartListening();
        refresh();
    }
    private void refresh() {
        Tile tile=getQsTile();
        if (tile==null) return;
        boolean active=HarnessService.live!=null;
        tile.setState(active?Tile.STATE_ACTIVE:Tile.STATE_INACTIVE);
        if (android.os.Build.VERSION.SDK_INT>=29)
            tile.setSubtitle(active?"Stop":"Start");
        tile.updateTile();
    }
    @Override public void onClick() {
        super.onClick();
        if (isLocked()) { unlockAndRun(this::toggle); return; }
        toggle();
    }
    private void toggle() {
        if (HarnessService.live!=null) HarnessService.stopLive();
        else if (HarnessService.isEnabled()) {
            HarnessService.startLive();
        } else Toast.makeText(this,"Open Pocket Live and choose Float over apps first",Toast.LENGTH_LONG).show();
        refresh();
    }
}
