package cv.todaysign.vpn;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.os.Build;

/** Restarts the VPN after reboot when the user enabled it and was connected. */
public class BootReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context context, Intent intent) {
        if (intent == null || !Intent.ACTION_BOOT_COMPLETED.equals(intent.getAction())) return;
        try {
            Store store = new Store(context);
            if (!store.startOnBoot() || !store.wasConnected()) return;
            String outbound = store.lastOutbound();
            if (outbound == null || outbound.isEmpty()) return;
            Intent svc = new Intent(context, VpnSvc.class);
            svc.setAction(VpnSvc.ACTION_START);
            svc.putExtra("outbound", outbound);
            svc.putExtra("name", store.lastName());
            if (Build.VERSION.SDK_INT >= 26) context.startForegroundService(svc);
            else context.startService(svc);
            AppLog.add("Start on boot: restarting VPN");
        } catch (Exception e) {
            AppLog.add("Start on boot failed: " + e.getMessage());
        }
    }
}
