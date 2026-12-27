package cv.todaysign.vpn;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Intent;
import android.net.TrafficStats;
import android.os.Build;
import android.os.IBinder;

import java.io.InputStream;
import java.io.OutputStream;
import java.net.ServerSocket;
import java.net.Socket;

/**
 * DNS Tunnel "Proxy Only" mode (v1.4): no VpnService permission. Runs the
 * tunnel engine's local SOCKS5 (127.0.0.1:18000) plus a small HTTP proxy
 * bridge (127.0.0.1:18001) that forwards through that SOCKS5, for apps like
 * Telegram that accept a proxy address.
 */
public class ProxySvc extends Service {
    public static final String ACTION_START = "cv.todaysign.vpn.PROXY_START";
    public static final String ACTION_STOP = "cv.todaysign.vpn.PROXY_STOP";
    public static final int HTTP_PORT = 18001;
    public static volatile boolean running = false;
    public static volatile boolean connecting = false;
    public static volatile String lastError = "";
    public static volatile String currentName = "";
    public static volatile long startTime = 0;

    private TunnelEngine engine;
    private ServerSocket httpServer;
    private Thread httpThread, statsThread;
    private volatile boolean stopped = false;

    @Override public IBinder onBind(Intent intent) { return null; }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent != null && ACTION_STOP.equals(intent.getAction())) {
            stopProxy();
            return START_NOT_STICKY;
        }
        String profileJson = intent != null ? intent.getStringExtra("profile") : null;
        currentName = intent != null && intent.getStringExtra("name") != null
                ? intent.getStringExtra("name") : "";
        if (profileJson == null) { stopSelf(); return START_NOT_STICKY; }
        connecting = true;
        QsTile.requestUpdate(this); HomeWidget.requestUpdate(this);
        startForegroundWithNotification("Starting DNS proxy…");
        new Thread(() -> startProxy(profileJson)).start();
        return START_STICKY;
    }

    private Notification buildNotification(String text) {
        Intent open = new Intent(this, MainActivity.class);
        PendingIntent pi = PendingIntent.getActivity(this, 1, open,
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        return new Notification.Builder(this, "proxy")
                .setContentTitle("Today Sign VPN · DNS Proxy")
                .setContentText(text)
                .setSmallIcon(R.mipmap.ic_launcher)
                .setContentIntent(pi)
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .build();
    }

    private void startForegroundWithNotification(String text) {
        NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        if (Build.VERSION.SDK_INT >= 26)
            nm.createNotificationChannel(new NotificationChannel(
                    "proxy", "DNS proxy", NotificationManager.IMPORTANCE_LOW));
        if (Build.VERSION.SDK_INT >= 34)
            startForeground(2, buildNotification(text),
                    android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE);
        else startForeground(2, buildNotification(text));
    }

    private void updateNotification(String text) {
        NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        if (nm != null) nm.notify(2, buildNotification(text));
    }

    private synchronized void startProxy(String profileJson) {
        try {
            lastError = "";
            stopped = false;
            DnsTunnel.Profile profile = DnsTunnel.Profile.fromJson(
                    new org.json.JSONObject(profileJson));
            String invalid = profile.validate();
            if (invalid != null) throw new Exception(invalid);
            engine = new TunnelEngine();
            engine.start(this, profile, DnsTunnel.TUNNEL_SOCKS_PORT, null, 90);
            startHttpBridge();
            running = true;
            connecting = false;
            try { new Store(this).setStr("last_active_mode", ConnState.DNS_PROXY); } catch (Exception ignored) {}
            QsTile.requestUpdate(this); HomeWidget.requestUpdate(this);
            startTime = System.currentTimeMillis();
            VpnSvc.sessionDown = VpnSvc.sessionUp = VpnSvc.downSpeed = VpnSvc.upSpeed = 0;
            updateNotification("SOCKS5 127.0.0.1:" + DnsTunnel.TUNNEL_SOCKS_PORT
                    + " · HTTP 127.0.0.1:" + HTTP_PORT);
            AppLog.add("DNS proxy only: SOCKS5 127.0.0.1:" + DnsTunnel.TUNNEL_SOCKS_PORT
                    + ", HTTP 127.0.0.1:" + HTTP_PORT);
            startStats();
        } catch (Exception e) {
            lastError = e.getMessage() != null ? e.getMessage() : e.toString();
            AppLog.add("DNS proxy failed: " + lastError);
            running = false;
            connecting = false;
            cleanup();
            QsTile.requestUpdate(this); HomeWidget.requestUpdate(this);
            stopForeground(true);
            stopSelf();
        }
    }

    private void startStats() {
        statsThread = new Thread(() -> {
            long lastRx = TrafficStats.getTotalRxBytes();
            long lastTx = TrafficStats.getTotalTxBytes();
            Store store = new Store(this);
            while (running && !stopped) {
                try { Thread.sleep(1000); } catch (InterruptedException e) { break; }
                long rx = TrafficStats.getTotalRxBytes();
                long tx = TrafficStats.getTotalTxBytes();
                if (rx >= 0 && tx >= 0 && lastRx >= 0) {
                    VpnSvc.downSpeed = Math.max(0, rx - lastRx);
                    VpnSvc.upSpeed = Math.max(0, tx - lastTx);
                    VpnSvc.sessionDown += VpnSvc.downSpeed;
                    VpnSvc.sessionUp += VpnSvc.upSpeed;
                }
                lastRx = rx; lastTx = tx;
                if (store.speedInNotification())
                    updateNotification("↓ " + VpnSvc.formatRate(VpnSvc.downSpeed)
                            + "  ↑ " + VpnSvc.formatRate(VpnSvc.upSpeed)
                            + " · SOCKS5 :" + DnsTunnel.TUNNEL_SOCKS_PORT);
                if (engine != null && !engine.isAlive() && running) {
                    lastError = "DNS tunnel engine stopped";
                    stopProxy();
                    break;
                }
            }
        });
        statsThread.setDaemon(true);
        statsThread.start();
    }

    // ---- HTTP proxy bridge -> SOCKS5 ----
    private void startHttpBridge() throws Exception {
        httpServer = new ServerSocket(HTTP_PORT, 50, java.net.InetAddress.getByName("127.0.0.1"));
        httpThread = new Thread(() -> {
            while (!stopped) {
                try {
                    Socket client = httpServer.accept();
                    new Thread(() -> handleHttp(client)).start();
                } catch (Exception e) {
                    if (stopped) break;
                }
            }
        });
        httpThread.setDaemon(true);
        httpThread.start();
    }

    private void handleHttp(Socket client) {
        try {
            client.setSoTimeout(30000);
            InputStream in = client.getInputStream();
            StringBuilder head = new StringBuilder();
            int matched = 0;
            while (matched < 4) {
                int c = in.read();
                if (c < 0) { client.close(); return; }
                head.append((char) c);
                if (c == '\r' && (matched == 0 || matched == 2)) matched++;
                else if (c == '\n' && (matched == 1 || matched == 3)) matched++;
                else matched = 0;
                if (head.length() > 65536) { client.close(); return; }
            }
            String firstLine = head.toString().split("\r\n")[0];
            String[] parts = firstLine.split(" ");
            if (parts.length < 2) { client.close(); return; }
            String method = parts[0], target = parts[1];
            String host; int port;
            Socket upstream;
            if ("CONNECT".equalsIgnoreCase(method)) {
                int colon = target.lastIndexOf(':');
                host = target.substring(0, colon);
                port = Integer.parseInt(target.substring(colon + 1));
                upstream = socksConnect(host, port);
                OutputStream out = client.getOutputStream();
                out.write("HTTP/1.1 200 Connection Established\r\n\r\n".getBytes("UTF-8"));
                out.flush();
            } else {
                java.net.URL url = new java.net.URL(target);
                host = url.getHost();
                port = url.getPort() > 0 ? url.getPort() : 80;
                upstream = socksConnect(host, port);
                String path = url.getFile().isEmpty() ? "/" : url.getFile();
                String rewritten = method + " " + path + " HTTP/1.1\r\n"
                        + head.toString().substring(firstLine.length() + 2);
                OutputStream out = upstream.getOutputStream();
                out.write(rewritten.getBytes("UTF-8"));
                out.flush();
            }
            relay(client, upstream);
        } catch (Exception e) {
            try { client.close(); } catch (Exception ignored) {}
        }
    }

    private Socket socksConnect(String host, int port) throws Exception {
        Socket s = new Socket();
        s.connect(new java.net.InetSocketAddress("127.0.0.1", DnsTunnel.TUNNEL_SOCKS_PORT), 15000);
        s.setSoTimeout(30000);
        OutputStream out = s.getOutputStream();
        InputStream in = s.getInputStream();
        out.write(new byte[]{0x05, 0x01, 0x00});
        out.flush();
        if (in.read() != 0x05 || in.read() != 0x00) throw new Exception("SOCKS greeting failed");
        byte[] hostBytes = host.getBytes("UTF-8");
        out.write(0x05); out.write(0x01); out.write(0x00); out.write(0x03);
        out.write(hostBytes.length); out.write(hostBytes);
        out.write((port >> 8) & 255); out.write(port & 255);
        out.flush();
        byte[] resp = new byte[4];
        readFully(in, resp);
        if (resp[1] != 0x00) throw new Exception("SOCKS connect failed: " + resp[1]);
        int atyp = resp[3] & 255;
        if (atyp == 1) readFully(in, new byte[4]);
        else if (atyp == 3) { int len = in.read(); readFully(in, new byte[len]); }
        else if (atyp == 4) readFully(in, new byte[16]);
        readFully(in, new byte[2]);
        s.setSoTimeout(0);
        return s;
    }

    private static void readFully(InputStream in, byte[] buf) throws Exception {
        int got = 0;
        while (got < buf.length) {
            int n = in.read(buf, got, buf.length - got);
            if (n < 0) throw new Exception("unexpected EOF");
            got += n;
        }
    }

    private void relay(Socket a, Socket b) {
        Thread t = new Thread(() -> pump(a, b));
        t.setDaemon(true);
        t.start();
        pump(b, a);
    }

    private void pump(Socket from, Socket to) {
        try {
            InputStream in = from.getInputStream();
            OutputStream out = to.getOutputStream();
            byte[] buf = new byte[16384];
            int n;
            while ((n = in.read(buf)) > 0) { out.write(buf, 0, n); out.flush(); }
        } catch (Exception ignored) {}
        try { to.close(); } catch (Exception ignored) {}
        try { from.close(); } catch (Exception ignored) {}
    }

    private void cleanup() {
        stopped = true;
        try { if (httpServer != null) httpServer.close(); } catch (Exception ignored) {}
        httpServer = null;
        try { if (engine != null) engine.stop(); } catch (Exception ignored) {}
        engine = null;
        VpnSvc.downSpeed = VpnSvc.upSpeed = 0;
    }

    private synchronized void stopProxy() {
        boolean was = running;
        running = false;
        connecting = false;
        cleanup();
        QsTile.requestUpdate(this); HomeWidget.requestUpdate(this);
        if (was) AppLog.add("DNS proxy stopped");
        stopForeground(true);
        stopSelf();
    }

    @Override public void onDestroy() {
        running = false;
        connecting = false;
        cleanup();
        super.onDestroy();
    }
}
