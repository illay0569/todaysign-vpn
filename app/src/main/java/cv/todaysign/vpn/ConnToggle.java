package cv.todaysign.vpn;

import android.content.Context;
import android.content.Intent;
import android.net.VpnService;
import android.os.Build;

import java.util.List;

/**
 * Shared connect/disconnect toggle used by the Quick Settings tile (v1.6),
 * the home-screen widget and launcher shortcuts (v1.8). Uses the last used
 * mode + selected server/profile; never auto-connects a different mode.
 */
public final class ConnToggle {
    public static final String STOPPED = "stopped";
    public static final String STARTED = "started";
    public static final String NEED_PERMISSION = "need_permission";
    public static final String NOT_CONFIGURED = "not_configured";

    public static final class Result {
        public final String kind;
        public final String mode;
        Result(String kind, String mode) { this.kind = kind; this.mode = mode; }
    }

    private ConnToggle() {}

    public static String runningMode() {
        return ConnState.runningMode(VpnSvc.running, VpnSvc.currentMode, ProxySvc.running);
    }

    public static String connectingMode() {
        if (ProxySvc.connecting) return ConnState.DNS_PROXY;
        if (VpnSvc.connecting)
            return "dns".equals(VpnSvc.currentMode) ? ConnState.DNS_FULL : ConnState.V2RAY;
        return null;
    }

    /** Last used mode; falls back to the mode last viewed in the app. */
    public static String lastMode(Store store) {
        String mode = store.getStr("last_active_mode", "");
        if (mode.isEmpty()) {
            mode = ConnState.viewedMode("dns".equals(store.connectMode()),
                    "proxy".equals(store.getStr("dns_run_mode", "full")));
        }
        return mode;
    }

    public static void stopAll(Context ctx) {
        Intent stop = new Intent(ctx, VpnSvc.class);
        stop.setAction(VpnSvc.ACTION_STOP);
        ctx.startService(stop);
        Intent pstop = new Intent(ctx, ProxySvc.class);
        pstop.setAction(ProxySvc.ACTION_STOP);
        ctx.startService(pstop);
    }

    /** Toggle connection. Caller handles NEED_PERMISSION / NOT_CONFIGURED by opening the app. */
    public static Result toggle(Context ctx) {
        if (runningMode() != null || connectingMode() != null) {
            stopAll(ctx);
            return new Result(STOPPED, null);
        }
        Store store = new Store(ctx);
        String mode = lastMode(store);
        boolean needsVpn = !ConnState.DNS_PROXY.equals(mode);
        if (needsVpn && VpnService.prepare(ctx) != null)
            return new Result(NEED_PERMISSION, mode);
        return new Result(startMode(ctx, store, mode) ? STARTED : NOT_CONFIGURED, mode);
    }

    /** Start the given mode with the selected server/profile. False if none. */
    public static boolean startMode(Context ctx, Store store, String mode) {
        try {
            if (ConnState.DNS_PROXY.equals(mode) || ConnState.DNS_FULL.equals(mode)) {
                List<DnsTunnel.Profile> profiles = store.loadProfiles();
                if (profiles.isEmpty()) return false;
                DnsTunnel.Profile p = profiles.get(0);
                String id = store.selectedProfileId();
                for (DnsTunnel.Profile pr : profiles) if (pr.id.equals(id)) p = pr;
                if (p.validate() != null) return false;
                boolean proxy = ConnState.DNS_PROXY.equals(mode);
                Intent intent = new Intent(ctx, proxy ? ProxySvc.class : VpnSvc.class);
                intent.setAction(proxy ? ProxySvc.ACTION_START : VpnSvc.ACTION_START);
                if (!proxy) intent.putExtra("mode", "dns");
                intent.putExtra("profile", p.toJson().toString());
                intent.putExtra("name", p.name.isEmpty() ? p.domain : p.name);
                if (Build.VERSION.SDK_INT >= 26) ctx.startForegroundService(intent);
                else ctx.startService(intent);
                return true;
            }
            List<LinkParser.Server> servers = store.loadServers();
            if (servers.isEmpty()) return false;
            LinkParser.Server s = servers.get(
                    Math.min(store.selected(), servers.size() - 1));
            Intent intent = new Intent(ctx, VpnSvc.class);
            intent.setAction(VpnSvc.ACTION_START);
            intent.putExtra("mode", "v2ray");
            intent.putExtra("outbound", s.outboundJson);
            intent.putExtra("name", s.name);
            if (Build.VERSION.SDK_INT >= 26) ctx.startForegroundService(intent);
            else ctx.startService(intent);
            return true;
        } catch (Exception e) {
            AppLog.add("Toggle failed: " + e.getMessage());
            return false;
        }
    }

    /** Status line shared by tile/widget: mode · country/server · exit IP. */
    public static String statusSubtitle(Context ctx) {
        String running = runningMode();
        String connecting = connectingMode();
        if (running != null) {
            String name = ConnState.DNS_PROXY.equals(running)
                    ? ProxySvc.currentName : VpnSvc.currentName;
            Store store = new Store(ctx);
            String exitIp = store.getStr("exit_ip", "");
            String exitCountry = store.getStr("exit_country", "");
            return ConnState.label(running)
                    + (!exitCountry.isEmpty() ? " · " + exitCountry
                       : (name == null || name.isEmpty() ? "" : " · " + name))
                    + (exitIp.isEmpty() ? "" : " · " + exitIp);
        }
        if (connecting != null) return "Connecting · " + ConnState.label(connecting);
        return "Disconnected";
    }
}
