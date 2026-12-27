package cv.todaysign.vpn;

import android.content.Context;
import android.net.LocalServerSocket;
import android.net.LocalSocket;
import android.net.VpnService;
import android.os.ParcelFileDescriptor;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileDescriptor;
import java.io.FileOutputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.Socket;

/**
 * Runs a bundled DNS-tunnel engine binary (MasterDnsVPN / CottenDNS / Soar,
 * see About for licenses) as a local SOCKS5 proxy and serves the fd-protect
 * unix socket so upstream resolver sockets bypass the TUN
 * (VpnService.protect). CottenDNS has no protect-socket support; its sockets
 * still bypass the TUN because this app's own UID is excluded from it.
 */
public class TunnelEngine {
    private Process process;
    private LocalServerSocket protectServer;
    private Thread protectThread, logThread;
    private volatile boolean stopped = false;
    public volatile String lastLogLine = "";

    public static File binaryFile(Context ctx) {
        return binaryFile(ctx, DnsTunnel.ENGINE_MASTER);
    }

    public static File binaryFile(Context ctx, String engine) {
        String name = "libdnstunnel.so";
        if (DnsTunnel.ENGINE_COTTEN.equals(engine)) name = "libcotten.so";
        else if (DnsTunnel.ENGINE_SOAR.equals(engine)) name = "libsoar.so";
        return new File(ctx.getApplicationInfo().nativeLibraryDir, name);
    }

    public boolean isAlive() {
        if (process == null) return false;
        try { process.exitValue(); return false; }
        catch (IllegalThreadStateException e) { return true; }
    }

    /**
     * Start engine for profile; blocks until local SOCKS port answers or
     * timeout. vpn may be null for proxy-only/test mode (no protect server).
     */
    public void start(Context ctx, DnsTunnel.Profile profile, int socksPort,
                      VpnService vpn, int waitSeconds) throws Exception {
        File bin = binaryFile(ctx, profile.engine);
        if (!bin.exists())
            throw new Exception(profile.engineLabel()
                    + " engine binary is missing in this build");
        File dir = new File(ctx.getFilesDir(), "dnstunnel");
        if (!dir.exists()) dir.mkdirs();
        String protectPath = "";
        if (vpn != null) {
            protectPath = new File(dir, "protect.sock").getAbsolutePath();
            startProtectServer(protectPath, vpn);
        }
        AppLog.add("DNS tunnel: starting " + profile.engineLabel() + " engine for "
                + profile.domain + " via " + profile.resolverList().size() + " resolver(s)");
        java.util.List<String> cmd = new java.util.ArrayList<>();
        cmd.add(bin.getAbsolutePath());
        if (DnsTunnel.ENGINE_SOAR.equals(profile.engine)) {
            cmd.addAll(DnsTunnel.soarArgs(profile, socksPort, protectPath));
        } else {
            File config = new File(dir, "client_config.toml");
            File resolvers = new File(dir, "client_resolvers.txt");
            writeFile(config, DnsTunnel.ENGINE_COTTEN.equals(profile.engine)
                    ? DnsTunnel.cottenConfigToml(profile, socksPort)
                    : DnsTunnel.masterConfigToml(profile, socksPort, protectPath));
            writeFile(resolvers, DnsTunnel.resolversFile(profile));
            cmd.add("-config"); cmd.add(config.getAbsolutePath());
            cmd.add("-resolvers"); cmd.add(resolvers.getAbsolutePath());
        }
        ProcessBuilder pb = new ProcessBuilder(cmd);
        pb.directory(dir);
        pb.redirectErrorStream(true);
        process = pb.start();
        stopped = false;
        logThread = new Thread(() -> {
            try (BufferedReader r = new BufferedReader(
                    new InputStreamReader(process.getInputStream()))) {
                String line;
                while ((line = r.readLine()) != null) {
                    lastLogLine = line;
                    AppLog.add(profile.engine + ": " + line);
                }
            } catch (Exception ignored) {}
        });
        logThread.setDaemon(true);
        logThread.start();
        long deadline = System.currentTimeMillis() + waitSeconds * 1000L;
        while (System.currentTimeMillis() < deadline) {
            if (!isAlive())
                throw new Exception("DNS tunnel engine exited early. "
                        + (lastLogLine.isEmpty() ? "Check domain/key/resolvers in logs." : lastLogLine));
            if (socksReady(socksPort)) {
                AppLog.add("DNS tunnel: local SOCKS5 ready on 127.0.0.1:" + socksPort);
                return;
            }
            Thread.sleep(500);
        }
        throw new Exception("DNS tunnel did not become ready in " + waitSeconds
                + "s. Check domain, key and resolvers (Settings → View logs).");
    }

    /** SOCKS5 greeting check against the local proxy. */
    public static boolean socksReady(int port) {
        try (Socket s = new Socket()) {
            s.connect(new InetSocketAddress("127.0.0.1", port), 800);
            s.setSoTimeout(800);
            OutputStream out = s.getOutputStream();
            out.write(new byte[]{0x05, 0x01, 0x00});
            out.flush();
            int v = s.getInputStream().read();
            return v == 0x05;
        } catch (Exception e) {
            return false;
        }
    }

    private void startProtectServer(String path, final VpnService vpn) throws Exception {
        new File(path).delete();
        protectServer = new LocalServerSocket(path);
        protectThread = new Thread(() -> {
            while (!stopped) {
                LocalSocket client = null;
                try {
                    client = protectServer.accept();
                    client.setSoTimeout(5000);
                    int payload = client.getInputStream().read();
                    boolean ok = payload >= 0;
                    FileDescriptor[] fds = client.getAncillaryFileDescriptors();
                    if (fds != null) {
                        for (FileDescriptor fd : fds) {
                            try {
                                ParcelFileDescriptor pfd = ParcelFileDescriptor.dup(fd);
                                if (!vpn.protect(pfd.getFd())) ok = false;
                                pfd.close();
                            } catch (Exception e) { ok = false; }
                        }
                    } else {
                        ok = false;
                    }
                    client.getOutputStream().write(ok ? 0x01 : 0x00);
                    client.getOutputStream().flush();
                } catch (Exception e) {
                    if (stopped) break;
                } finally {
                    try { if (client != null) client.close(); } catch (Exception ignored) {}
                }
            }
        });
        protectThread.setDaemon(true);
        protectThread.start();
    }

    public void stop() {
        stopped = true;
        try { if (protectServer != null) protectServer.close(); } catch (Exception ignored) {}
        protectServer = null;
        if (process != null) {
            process.destroy();
            try {
                Thread.sleep(300);
                if (isAlive()) process.destroyForcibly();
            } catch (Exception ignored) {}
            process = null;
        }
    }

    private static void writeFile(File f, String content) throws Exception {
        try (FileOutputStream out = new FileOutputStream(f)) {
            out.write(content.getBytes("UTF-8"));
        }
    }
}
