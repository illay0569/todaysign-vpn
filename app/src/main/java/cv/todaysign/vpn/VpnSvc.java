package cv.todaysign.vpn;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Intent;
import android.net.TrafficStats;
import android.net.VpnService;
import android.os.Build;
import android.os.ParcelFileDescriptor;
import android.util.Log;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.util.Locale;
import java.util.Set;

import libv2ray.CoreCallbackHandler;
import libv2ray.CoreController;
import libv2ray.Libv2ray;

public class VpnSvc extends VpnService {
    public static final String ACTION_START = "cv.todaysign.vpn.START";
    public static final String ACTION_STOP = "cv.todaysign.vpn.STOP";
    private static final String TAG = "TodaySignVPN";

    public static volatile boolean running = false;
    public static volatile boolean connecting = false;
    public static volatile long startTime = 0;
    public static volatile String lastError = "";
    public static volatile String currentName = "";
    // Live traffic (bytes/sec + session totals), updated every second.
    public static volatile long downSpeed = 0, upSpeed = 0;
    public static volatile long sessionDown = 0, sessionUp = 0;
    public static VpnSvc instance;

    private ParcelFileDescriptor tun;
    private TunnelEngine tunnelEngine;
    public static volatile String currentMode = "v2ray";
    private CoreController core;
    private Thread statsThread;
    private volatile boolean statsRunning = false;
    private boolean coreStatsSeen = false;
    private long lastRx = -1, lastTx = -1;

    @Override public void onCreate() { super.onCreate(); instance = this; }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent != null && ACTION_STOP.equals(intent.getAction())) {
            stopVpn();
            return START_NOT_STICKY;
        }
        String outbound = intent != null ? intent.getStringExtra("outbound") : null;
        String mode = intent != null && intent.getStringExtra("mode") != null
                ? intent.getStringExtra("mode") : "v2ray";
        String profileJson = intent != null ? intent.getStringExtra("profile") : null;
        currentMode = mode;
        connecting = true;
        QsTile.requestUpdate(this); HomeWidget.requestUpdate(this);
        currentName = intent != null && intent.getStringExtra("name") != null
                ? intent.getStringExtra("name") : "";
        if ((outbound == null || outbound.isEmpty()) && !"dns".equals(mode)) {
            connecting = false;
            stopSelf(); return START_NOT_STICKY;
        }
        startForegroundWithNotification("Connecting…");
        new Thread(() -> startVpn(outbound, mode, profileJson)).start();
        return START_STICKY;
    }

    private Notification buildNotification(String text) {
        Intent open = new Intent(this, MainActivity.class);
        PendingIntent pi = PendingIntent.getActivity(this, 0, open,
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        return new Notification.Builder(this, "vpn")
                .setContentTitle("Today Sign VPN")
                .setContentText(text)
                .setSmallIcon(R.mipmap.ic_launcher)
                .setContentIntent(pi)
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .build();
    }

    private void startForegroundWithNotification(String text) {
        NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        if (Build.VERSION.SDK_INT >= 26) {
            nm.createNotificationChannel(new NotificationChannel(
                    "vpn", "VPN connection", NotificationManager.IMPORTANCE_LOW));
        }
        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(1, buildNotification(text),
                    android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE);
        } else {
            startForeground(1, buildNotification(text));
        }
    }

    private void updateNotification(String text) {
        NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        if (nm != null) nm.notify(1, buildNotification(text));
    }

    private void copyAssets() {
        for (String name : new String[]{"geoip.dat", "geosite.dat"}) {
            File dest = new File(getFilesDir(), name);
            if (dest.exists() && dest.length() > 0) continue;
            try (InputStream in = getAssets().open(name);
                 FileOutputStream out = new FileOutputStream(dest)) {
                byte[] buf = new byte[65536];
                int r;
                while ((r = in.read(buf)) > 0) out.write(buf, 0, r);
            } catch (Exception e) {
                Log.w(TAG, "asset copy failed: " + name, e);
            }
        }
    }

    private synchronized void startVpn(String outboundJson, String mode, String profileJson) {
        try {
            lastError = "";
            Store store = new Store(this);
            ConfigBuilder.Options opts = store.options();
            copyAssets();
            Libv2ray.initCoreEnv(getFilesDir().getAbsolutePath(), "");
            Builder builder = new Builder();
            builder.setSession("Today Sign VPN")
                    .setMtu(1500)
                    .addAddress("172.19.0.1", 30)
                    .addRoute("0.0.0.0", 0)
                    .addDnsServer(opts.remoteDns)
                    .addDnsServer(opts.domesticDns);
            applyPerApp(builder, store);
            tun = builder.establish();
            if (tun == null) throw new Exception("VPN permission was not granted");
            if ("dns".equals(mode)) {
                // DNS Tunnel: engine exposes local SOCKS5, Xray chains TUN into it.
                DnsTunnel.Profile profile = DnsTunnel.Profile.fromJson(
                        new org.json.JSONObject(profileJson));
                String invalid = profile.validate();
                if (invalid != null) throw new Exception(invalid);
                updateNotification("Starting DNS tunnel…");
                tunnelEngine = new TunnelEngine();
                tunnelEngine.start(this, profile, DnsTunnel.TUNNEL_SOCKS_PORT, this, 90);
                outboundJson = DnsTunnel.socksOutboundJson(DnsTunnel.TUNNEL_SOCKS_PORT);
            }
            core = Libv2ray.newCoreController(new CoreCallbackHandler() {
                @Override public long onEmitStatus(long code, String msg) {
                    Log.i(TAG, "core: " + code + " " + msg);
                    AppLog.add("core: " + msg);
                    return 0;
                }
                @Override public long shutdown() { AppLog.add("core shutdown"); return 0; }
                @Override public long startup() { AppLog.add("core startup"); return 0; }
            });
            String config = ConfigBuilder.build(outboundJson, opts);
            AppLog.add("Starting core for " + currentName + " (routing=" + opts.routingMode
                    + ", socks=" + opts.socksPort + ", http=" + opts.httpPort + ")");
            if (LinkParser.hasVlessEncryption(outboundJson))
                AppLog.add("VLESS Encryption enabled (mlkem768x25519plus)");
            core.startLoop(config, tun.getFd());
            running = true;
            connecting = false;
            startTime = System.currentTimeMillis();
            sessionDown = sessionUp = downSpeed = upSpeed = 0;
            coreStatsSeen = false;
            lastRx = TrafficStats.getTotalRxBytes();
            lastTx = TrafficStats.getTotalTxBytes();
            store.saveLastConnection(outboundJson, currentName);
            store.setStr("last_active_mode", "dns".equals(mode) ? ConnState.DNS_FULL : ConnState.V2RAY);
            QsTile.requestUpdate(this); HomeWidget.requestUpdate(this);
            store.setWasConnected(true);
            updateNotification("Connected" + (currentName.isEmpty() ? "" : " · " + currentName));
            startStatsThread(store);
            Log.i(TAG, "core started");
            AppLog.add("Connected: " + currentName);
        } catch (Exception e) {
            Log.e(TAG, "start failed", e);
            String rawError = e.getMessage() != null ? e.getMessage() : e.toString();
            lastError = LinkParser.describeCoreError(rawError);
            AppLog.add("Start failed: " + rawError);
            if (!lastError.equals(rawError)) AppLog.add(lastError);
            running = false;
            connecting = false;
            cleanup();
            QsTile.requestUpdate(this); HomeWidget.requestUpdate(this);
            stopForeground(true);
            stopSelf();
        }
    }

    private void applyPerApp(Builder builder, Store store) {
        String mode = store.perAppMode();
        Set<String> pkgs = store.perAppPackages();
        try {
            if ("only".equals(mode) && !pkgs.isEmpty()) {
                for (String p : pkgs) {
                    try { builder.addAllowedApplication(p); } catch (Exception ignored) {}
                }
                AppLog.add("Per-app proxy: only " + pkgs.size() + " app(s)");
            } else if ("bypass".equals(mode)) {
                builder.addDisallowedApplication(getPackageName());
                for (String p : pkgs) {
                    try { builder.addDisallowedApplication(p); } catch (Exception ignored) {}
                }
                AppLog.add("Per-app proxy: bypass " + pkgs.size() + " app(s)");
            } else {
                builder.addDisallowedApplication(getPackageName());
            }
        } catch (Exception ignored) {}
    }

    /**
     * Speed source: core stats first. queryAllOutboundTrafficStats() returns
     * per-outbound deltas since the previous call and resets counters
     * (format "tag,direction,value;..."), so each 1s poll is the byte count
     * for that second. If the core never reports stats, fall back to device
     * TrafficStats deltas so the user still sees real numbers.
     */
    private void startStatsThread(Store store) {
        statsRunning = true;
        statsThread = new Thread(() -> {
            while (statsRunning && running) {
                try { Thread.sleep(1000); } catch (InterruptedException e) { break; }
                if (!running) break;
                long up = 0, down = 0;
                boolean fromCore = false;
                try {
                    if (core != null) {
                        long[] delta = ConfigBuilder.parseStatsDelta(core.queryAllOutboundTrafficStats());
                        if (delta != null) {
                            up = delta[0]; down = delta[1];
                            fromCore = true;
                            coreStatsSeen = true;
                        }
                    }
                } catch (Exception ignored) {}
                long rx = TrafficStats.getTotalRxBytes();
                long tx = TrafficStats.getTotalTxBytes();
                if (!fromCore && !coreStatsSeen && rx >= 0 && tx >= 0 && lastRx >= 0) {
                    down = Math.max(0, rx - lastRx);
                    up = Math.max(0, tx - lastTx);
                }
                lastRx = rx; lastTx = tx;
                downSpeed = down;
                upSpeed = up;
                sessionDown += down;
                sessionUp += up;
                if (store.speedInNotification()) {
                    updateNotification("↓ " + formatRate(down) + "  ↑ " + formatRate(up)
                            + (currentName.isEmpty() ? "" : " · " + currentName));
                }
            }
        });
        statsThread.setDaemon(true);
        statsThread.start();
    }

    public static String formatRate(long bytesPerSec) {
        if (bytesPerSec >= 1024 * 1024)
            return String.format(Locale.US, "%.2f MB/s", bytesPerSec / 1048576.0);
        if (bytesPerSec >= 1024)
            return String.format(Locale.US, "%.1f KB/s", bytesPerSec / 1024.0);
        return bytesPerSec + " B/s";
    }

    public static String formatBytes(long bytes) {
        if (bytes >= 1024L * 1024 * 1024)
            return String.format(Locale.US, "%.2f GB", bytes / 1073741824.0);
        if (bytes >= 1024 * 1024)
            return String.format(Locale.US, "%.1f MB", bytes / 1048576.0);
        if (bytes >= 1024)
            return String.format(Locale.US, "%.1f KB", bytes / 1024.0);
        return bytes + " B";
    }

    /** Real proxy delay through the running core (ms). Throws with reason. */
    public long measureDelay(String url) throws Exception {
        if (core == null || !running) throw new Exception("core is not running");
        return core.measureDelay(url);
    }

    private void cleanup() {
        statsRunning = false;
        if (statsThread != null) statsThread.interrupt();
        statsThread = null;
        try { if (core != null) core.stopLoop(); } catch (Exception ignored) {}
        core = null;
        try { if (tunnelEngine != null) tunnelEngine.stop(); } catch (Exception ignored) {}
        tunnelEngine = null;
        try { if (tun != null) tun.close(); } catch (Exception ignored) {}
        tun = null;
        downSpeed = upSpeed = 0;
    }

    private synchronized void stopVpn() {
        boolean was = running;
        running = false;
        connecting = false;
        cleanup();
        QsTile.requestUpdate(this); HomeWidget.requestUpdate(this);
        try { new Store(this).setWasConnected(false); } catch (Exception ignored) {}
        if (was) AppLog.add("Disconnected");
        stopForeground(true);
        stopSelf();
    }

    @Override
    public void onRevoke() {
        stopVpn();
        super.onRevoke();
    }

    @Override
    public void onDestroy() {
        running = false;
        connecting = false;
        cleanup();
        super.onDestroy();
    }
}
