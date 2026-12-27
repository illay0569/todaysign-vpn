package cv.todaysign.vpn;

import org.json.JSONObject;

import java.io.UnsupportedEncodingException;
import java.net.URLDecoder;
import java.net.URLEncoder;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * DNS-tunnel profiles. Engines (all bundled since v1.5):
 *  - masterdns: MasterDnsVPN client (MIT).
 *  - cottendns: CottenDNS client (MIT fork of StormDNS/MasterDnsVPN),
 *    legacy tunnel mode, same domain/key/method profile fields.
 *  - soar: Lantern Soar library (Apache-2.0) behind a small SOCKS5
 *    front-end written for this app; zone + server public key + resolvers.
 * Own link format: dnsl://<engine>?name=..&domain=..&key=..&method=..&resolvers=a,b
 */
public class DnsTunnel {
    public static final String ENGINE_MASTER = "masterdns";
    public static final String ENGINE_COTTEN = "cottendns";
    public static final String ENGINE_SOAR = "soar";
    public static final int TUNNEL_SOCKS_PORT = 18000;

    public static class Profile {
        public String id = "dns_" + UUID.randomUUID().toString().substring(0, 8);
        public String name = "";
        public String engine = ENGINE_MASTER;
        public String domain = "";       // tunnel domain / Soar zone
        public String key = "";          // encryption key / Soar server public key
        public int method = 1;           // MasterDNS encryption method 0..5
        public String resolvers = "8.8.8.8\n1.1.1.1"; // one per line
        public String country = "";      // Soar resolver discovery country (optional)

        public String engineLabel() {
            if (ENGINE_COTTEN.equals(engine)) return "CottenDNS";
            if (ENGINE_SOAR.equals(engine)) return "Soar";
            return "MasterDNS";
        }
        public boolean engineBundled() { return true; }
        public List<String> resolverList() {
            List<String> out = new ArrayList<>();
            if (resolvers != null) for (String r : resolvers.split("[\\n,;]+")) {
                String v = r.trim();
                if (!v.isEmpty()) out.add(v);
            }
            return out;
        }
        public String validate() {
            if (domain == null || domain.trim().isEmpty())
                return ENGINE_SOAR.equals(engine) ? "Zone is required" : "Tunnel domain is required";
            if (!domain.trim().contains(".") || domain.contains(" ") || domain.contains("/"))
                return "Domain looks invalid";
            if (ENGINE_SOAR.equals(engine)) {
                if (key == null || key.trim().isEmpty()) return "Server public key is required";
            } else if (method != 0 && (key == null || key.trim().isEmpty())) {
                return "Encryption key is required (or set method to None)";
            }
            if (resolverList().isEmpty()) return "Add at least one DNS resolver";
            return null;
        }
        public JSONObject toJson() throws Exception {
            JSONObject o = new JSONObject();
            o.put("id", id); o.put("name", name); o.put("engine", engine);
            o.put("domain", domain); o.put("key", key); o.put("method", method);
            o.put("resolvers", resolvers); o.put("country", country);
            return o;
        }
        public static Profile fromJson(JSONObject o) {
            Profile p = new Profile();
            p.id = o.optString("id", p.id); p.name = o.optString("name");
            p.engine = o.optString("engine", ENGINE_MASTER);
            p.domain = o.optString("domain"); p.key = o.optString("key");
            p.method = o.optInt("method", 1);
            p.resolvers = o.optString("resolvers", "8.8.8.8\n1.1.1.1");
            p.country = o.optString("country");
            return p;
        }
        public String toLink() {
            try {
                StringBuilder b = new StringBuilder("dnsl://").append(engine).append("?");
                b.append("name=").append(enc(name.isEmpty() ? domain : name));
                b.append("&domain=").append(enc(domain));
                if (!key.isEmpty()) b.append("&key=").append(enc(key));
                b.append("&method=").append(method);
                StringBuilder rs = new StringBuilder();
                for (String r : resolverList()) { if (rs.length() > 0) rs.append(","); rs.append(r); }
                b.append("&resolvers=").append(enc(rs.toString()));
                if (!country.isEmpty()) b.append("&country=").append(enc(country));
                return b.toString();
            } catch (Exception e) { return ""; }
        }
    }

    private static String enc(String s) throws UnsupportedEncodingException {
        return URLEncoder.encode(s == null ? "" : s, "UTF-8");
    }
    private static String dec(String s) {
        try { return URLDecoder.decode(s, "UTF-8"); } catch (Exception e) { return s; }
    }

    /** Parse dnsl:// link; returns null when not a tunnel link. */
    public static Profile parseLink(String link) {
        if (link == null) return null;
        String t = link.trim();
        if (!t.toLowerCase().startsWith("dnsl://")) return null;
        String rest = t.substring(7);
        int q = rest.indexOf('?');
        String engine = (q >= 0 ? rest.substring(0, q) : rest).trim().toLowerCase();
        Profile p = new Profile();
        if (engine.contains("cotten")) p.engine = ENGINE_COTTEN;
        else if (engine.contains("soar")) p.engine = ENGINE_SOAR;
        else p.engine = ENGINE_MASTER;
        if (q >= 0) {
            for (String pair : rest.substring(q + 1).split("&")) {
                int eq = pair.indexOf('=');
                if (eq <= 0) continue;
                String k = pair.substring(0, eq).trim().toLowerCase();
                String v = dec(pair.substring(eq + 1).trim());
                switch (k) {
                    case "name": p.name = v; break;
                    case "domain": case "zone": p.domain = v; break;
                    case "key": case "serverkey": case "server_key": p.key = v; break;
                    case "method":
                        try { p.method = Integer.parseInt(v); } catch (Exception ignored) {}
                        break;
                    case "resolvers": case "resolver": case "dns":
                        p.resolvers = v.replace(",", "\n"); break;
                    case "country": p.country = v; break;
                }
            }
        }
        if (p.name.isEmpty()) p.name = p.domain;
        return p;
    }

    private static String tomlStr(String s) {
        return "\"" + (s == null ? "" : s.replace("\\", "\\\\").replace("\"", "\\\"")) + "\"";
    }

    /** MasterDnsVPN client_config.toml content for this profile. */
    public static String masterConfigToml(Profile p, int socksPort, String protectSocketPath) {
        StringBuilder b = new StringBuilder();
        b.append("DOMAINS = [").append(tomlStr(p.domain.trim())).append("]\n");
        b.append("DATA_ENCRYPTION_METHOD = ").append(Math.max(0, Math.min(5, p.method))).append("\n");
        b.append("ENCRYPTION_KEY = ").append(tomlStr(p.key.trim())).append("\n");
        b.append("PROTOCOL_TYPE = \"SOCKS5\"\n");
        b.append("LISTEN_IP = \"127.0.0.1\"\n");
        b.append("LISTEN_PORT = ").append(socksPort).append("\n");
        b.append("SOCKS5_AUTH = false\n");
        b.append("LOCAL_DNS_ENABLED = false\n");
        b.append("FD_CONTROL_UNIX_SOCKET = ").append(tomlStr(protectSocketPath == null ? "" : protectSocketPath)).append("\n");
        b.append("LOG_LEVEL = \"INFO\"\n");
        return b.toString();
    }

    /** CottenDNS client_config.toml content for this profile (legacy mode). */
    public static String cottenConfigToml(Profile p, int socksPort) {
        StringBuilder b = new StringBuilder();
        b.append("TUNNEL_MODE = \"legacy\"\n");
        b.append("DOMAINS = [").append(tomlStr(p.domain.trim())).append("]\n");
        b.append("DATA_ENCRYPTION_METHOD = ").append(Math.max(0, Math.min(5, p.method))).append("\n");
        b.append("ENCRYPTION_KEY = ").append(tomlStr(p.key.trim())).append("\n");
        b.append("PROTOCOL_TYPE = \"SOCKS5\"\n");
        b.append("LISTEN_IP = \"127.0.0.1\"\n");
        b.append("LISTEN_PORT = ").append(socksPort).append("\n");
        b.append("SOCKS5_AUTH = false\n");
        b.append("LOCAL_DNS_ENABLED = false\n");
        b.append("STARTUP_MODE = \"resolvers\"\n");
        b.append("TERMINAL_UI = \"plain\"\n");
        b.append("LOG_TO_FILE = false\n");
        b.append("LOG_LEVEL = \"INFO\"\n");
        return b.toString();
    }

    /** Command-line args for the bundled Soar SOCKS5 front-end. */
    public static List<String> soarArgs(Profile p, int socksPort, String protectSocketPath) {
        List<String> a = new ArrayList<>();
        a.add("-zone"); a.add(p.domain.trim());
        a.add("-key"); a.add(p.key.trim());
        a.add("-listen"); a.add("127.0.0.1:" + socksPort);
        StringBuilder rs = new StringBuilder();
        for (String r : p.resolverList()) { if (rs.length() > 0) rs.append(","); rs.append(r); }
        if (rs.length() > 0) { a.add("-resolvers"); a.add(rs.toString()); }
        if (p.country != null && !p.country.trim().isEmpty()) {
            a.add("-country"); a.add(p.country.trim().toUpperCase());
        }
        if (protectSocketPath != null && !protectSocketPath.isEmpty()) {
            a.add("-protect"); a.add(protectSocketPath);
        }
        return a;
    }

    public static String resolversFile(Profile p) {
        StringBuilder b = new StringBuilder();
        for (String r : p.resolverList()) b.append(r).append("\n");
        return b.toString();
    }

    /** Xray outbound that chains TUN traffic into the tunnel's local SOCKS5. */
    public static String socksOutboundJson(int port) {
        return "{\"tag\":\"proxy\",\"protocol\":\"socks\",\"settings\":{\"servers\":["
                + "{\"address\":\"127.0.0.1\",\"port\":" + port + "}]}}";
    }

    public static String[] methodLabels() {
        return new String[]{"None", "XOR", "ChaCha20", "AES-128-GCM", "AES-192-GCM", "AES-256-GCM"};
    }
}
