package cv.todaysign.vpn;

import android.app.PendingIntent;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.graphics.drawable.Icon;
import android.os.Build;
import android.service.quicksettings.Tile;
import android.service.quicksettings.TileService;

/**
 * Android Quick Settings tile (v1.6): tap to connect/disconnect using the
 * last used mode + selected server/profile, without opening the app.
 * Toggle logic is shared with the home widget / shortcuts (ConnToggle).
 * If VPN permission has not been granted yet, tapping opens the app so the
 * user can grant it there.
 */
public class QsTile extends TileService {

    /** Ask the system to refresh the tile (called on connection changes). */
    public static void requestUpdate(Context ctx) {
        try {
            if (Build.VERSION.SDK_INT >= 24) {
                requestListeningState(ctx, new ComponentName(ctx, QsTile.class));
            }
        } catch (Exception ignored) {}
    }

    @Override public void onStartListening() {
        super.onStartListening();
        updateTile();
    }

    @Override public void onTileAdded() {
        super.onTileAdded();
        updateTile();
    }

    private void updateTile() {
        Tile tile = getQsTile();
        if (tile == null) return;
        tile.setLabel("Today Sign VPN");
        try {
            tile.setIcon(Icon.createWithResource(this, R.drawable.ic_qs_tile));
        } catch (Exception ignored) {}
        boolean active = ConnToggle.runningMode() != null
                || ConnToggle.connectingMode() != null;
        tile.setState(active ? Tile.STATE_ACTIVE : Tile.STATE_INACTIVE);
        if (Build.VERSION.SDK_INT >= 29)
            tile.setSubtitle(ConnToggle.statusSubtitle(this));
        tile.updateTile();
    }

    @Override public void onClick() {
        super.onClick();
        ConnToggle.Result r = ConnToggle.toggle(this);
        AppLog.add("Quick Settings tile: " + r.kind
                + (r.mode == null ? "" : " " + ConnState.label(r.mode)));
        if (ConnToggle.NEED_PERMISSION.equals(r.kind)
                || ConnToggle.NOT_CONFIGURED.equals(r.kind)) {
            Intent open = new Intent(this, MainActivity.class);
            if (ConnToggle.NEED_PERMISSION.equals(r.kind)) {
                open.putExtra("qs_connect", true);
                open.putExtra("qs_mode", r.mode);
            }
            open.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            if (Build.VERSION.SDK_INT >= 34) {
                startActivityAndCollapse(PendingIntent.getActivity(this, 3, open,
                        PendingIntent.FLAG_IMMUTABLE
                                | PendingIntent.FLAG_UPDATE_CURRENT));
            } else {
                startActivityAndCollapse(open);
            }
        }
        updateTile();
    }
}
