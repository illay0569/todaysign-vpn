package cv.todaysign.vpn;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;

import javax.net.ssl.SNIHostName;
import javax.net.ssl.SSLParameters;
import javax.net.ssl.SSLSocket;
import javax.net.ssl.SSLSocketFactory;

/**
 * Network scanners (v1.4): DNS resolver check (UDP/TCP 53, TXT support) and
 * clean-IP probe (TCP/TLS with SNI). Pure java.net so logic is testable.
 */
public class Scanner {
    public static final String[] DEFAULT_RESOLVERS = {
            "8.8.8.8", "8.8.4.4", "1.1.1.1", "1.0.0.1", "9.9.9.9", "208.67.222.222",
            "208.67.220.220", "94.140.14.14", "94.140.15.15", "185.228.168.9",
            "76.76.2.0", "76.76.10.0", "8.26.56.26", "8.20.247.20", "77.88.8.8",
            "77.88.8.1", "195.46.39.39", "195.46.39.40", "84.200.69.80", "84.200.70.40",
            "91.239.100.100", "89.233.43.71", "74.82.42.42", "109.69.8.51",
            "178.22.122.100", "185.51.200.2", "78.157.42.100", "78.157.42.101"
    };

    public static class Result {
        public String target;
        public long latencyMs = -1;   // -1 = failed/timeout
        public String note = "";      // e.g. "UDP+TXT", "TCP only", "TLS ok"
        public Result(String target) { this.target = target; }
        public boolean ok() { return latencyMs >= 0; }
    }

    /** Expand "1.2.3.4", "1.2.3.0/30", comma/newline lists. Caps at max entries. */
    public static List<String> expandTargets(String input, int max) {
        List<String> out = new ArrayList<>();
        if (input == null) return out;
        for (String part : input.split("[\\n,;\\s]+")) {
            String t = part.trim();
            if (t.isEmpty()) continue;
            int slash = t.indexOf('/');
            if (slash > 0) {
                try {
                    String base = t.substring(0, slash);
                    int prefix = Integer.parseInt(t.substring(slash + 1));
                    long ip = ipv4ToLong(base);
                    if (ip < 0 || prefix < 0 || prefix > 32) continue;
                    long mask = prefix == 0 ? 0 : (0xFFFFFFFFL << (32 - prefix)) & 0xFFFFFFFFL;
                    long network = ip & mask;
                    long count = 1L << (32 - prefix);
                    for (long i = 0; i < count && out.size() < max; i++)
                        out.add(longToIpv4(network + i));
                } catch (Exception ignored) {}
            } else if (out.size() < max) {
                out.add(t);
            }
            if (out.size() >= max) break;
        }
        return out;
    }

    public static long ipv4ToLong(String ip) {
        String[] p = ip.trim().split("\\.");
        if (p.length != 4) return -1;
        long v = 0;
        for (String s : p) {
            try {
                int n = Integer.parseInt(s);
                if (n < 0 || n > 255) return -1;
                v = (v << 8) | n;
            } catch (Exception e) { return -1; }
        }
        return v;
    }

    public static String longToIpv4(long v) {
        return ((v >> 24) & 255) + "." + ((v >> 16) & 255) + "."
                + ((v >> 8) & 255) + "." + (v & 255);
    }

    /** Build a DNS query (type 16=TXT, 1=A) for a name. */
    public static byte[] buildDnsQuery(String name, int qtype, int id) {
        ByteArrayOutputStream b = new ByteArrayOutputStream();
        b.write((id >> 8) & 255); b.write(id & 255);
        b.write(0x01); b.write(0x00); // RD
        b.write(0); b.write(1);       // QDCOUNT
        b.write(0); b.write(0); b.write(0); b.write(0); b.write(0); b.write(0);
        for (String label : name.split("\\.")) {
            if (label.isEmpty()) continue;
            b.write(label.length());
            for (char c : label.toCharArray()) b.write(c);
        }
        b.write(0);
        b.write((qtype >> 8) & 255); b.write(qtype & 255);
        b.write(0); b.write(1); // IN
        return b.toByteArray();
    }

    /** True when response is a DNS reply to id with at least one answer. */
    public static boolean dnsResponseOk(byte[] resp, int len, int id) {
        if (resp == null || len < 12) return false;
        int rid = ((resp[0] & 255) << 8) | (resp[1] & 255);
        if (rid != id) return false;
        if ((resp[2] & 0x80) == 0) return false; // QR bit
        int ancount = ((resp[6] & 255) << 8) | (resp[7] & 255);
        return ancount > 0;
    }

    private static final Random RNG = new Random();

    /** Probe one resolver: UDP TXT query, fallback TCP. Returns latency+note. */
    public static Result probeResolver(String resolver, String testName, int timeoutMs) {
        Result r = new Result(resolver);
        String host = resolver;
        int port = 53;
        int colon = resolver.lastIndexOf(':');
        if (colon > 0 && resolver.indexOf(':') == colon) {
            try {
                port = Integer.parseInt(resolver.substring(colon + 1));
                host = resolver.substring(0, colon);
            } catch (Exception ignored) {}
        }
        int id = RNG.nextInt(65536);
        byte[] query = buildDnsQuery(testName, 16, id); // TXT (tunnel-relevant)
        long t0 = System.currentTimeMillis();
        try (DatagramSocket sock = new DatagramSocket()) {
            sock.setSoTimeout(timeoutMs);
            InetAddress addr = InetAddress.getByName(host);
            sock.send(new DatagramPacket(query, query.length, addr, port));
            byte[] buf = new byte[4096];
            DatagramPacket resp = new DatagramPacket(buf, buf.length);
            sock.receive(resp);
            if (dnsResponseOk(buf, resp.getLength(), id)) {
                r.latencyMs = System.currentTimeMillis() - t0;
                r.note = "UDP · TXT ok";
                return r;
            }
            r.note = "UDP reply without TXT answer";
        } catch (Exception e) {
            r.note = "UDP timeout";
        }
        // TCP fallback (some networks intercept UDP/53)
        t0 = System.currentTimeMillis();
        try (Socket sock = new Socket()) {
            sock.connect(new InetSocketAddress(host, port), timeoutMs);
            sock.setSoTimeout(timeoutMs);
            OutputStream out = sock.getOutputStream();
            out.write((query.length >> 8) & 255); out.write(query.length & 255);
            out.write(query); out.flush();
            InputStream in = sock.getInputStream();
            int hi = in.read(), lo = in.read();
            if (hi < 0 || lo < 0) { r.note += " · TCP no reply"; return r; }
            int len = (hi << 8) | lo;
            byte[] buf = new byte[Math.min(len, 8192)];
            int got = 0;
            while (got < buf.length) {
                int n = in.read(buf, got, buf.length - got);
                if (n < 0) break;
                got += n;
            }
            if (dnsResponseOk(buf, got, id)) {
                r.latencyMs = System.currentTimeMillis() - t0;
                r.note = "TCP · TXT ok";
            } else {
                r.note += " · TCP no TXT answer";
            }
        } catch (Exception e) {
            r.note += " · TCP timeout";
        }
        return r;
    }

    /** Probe one IP: TCP connect, then TLS handshake with SNI when sni given. */
    public static Result probeIp(String ip, int port, String sni, int timeoutMs) {
        Result r = new Result(ip);
        long t0 = System.currentTimeMillis();
        try (Socket sock = new Socket()) {
            sock.connect(new InetSocketAddress(ip, port), timeoutMs);
            long tcpMs = System.currentTimeMillis() - t0;
            if (sni == null || sni.trim().isEmpty()) {
                r.latencyMs = tcpMs;
                r.note = "TCP open";
                return r;
            }
            SSLSocketFactory f = (SSLSocketFactory) SSLSocketFactory.getDefault();
            SSLSocket tls = (SSLSocket) f.createSocket(sock, sni.trim(), port, true);
            tls.setSoTimeout(timeoutMs);
            SSLParameters params = tls.getSSLParameters();
            try {
                List<javax.net.ssl.SNIServerName> names = new ArrayList<>();
                names.add(new SNIHostName(sni.trim()));
                params.setServerNames(names);
                tls.setSSLParameters(params);
            } catch (Exception ignored) {}
            tls.startHandshake();
            r.latencyMs = System.currentTimeMillis() - t0;
            r.note = "TLS ok · " + tls.getSession().getProtocol();
            tls.close();
        } catch (Exception e) {
            String m = e.getMessage();
            r.note = m == null ? "failed" : m;
            if (r.note.length() > 60) r.note = r.note.substring(0, 60);
        }
        return r;
    }
}
