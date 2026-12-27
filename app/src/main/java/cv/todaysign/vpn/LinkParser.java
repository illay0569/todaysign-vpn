package cv.todaysign.vpn;

import java.io.UnsupportedEncodingException;
import java.net.URLDecoder;
import java.util.ArrayList;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Parses vless/vmess/trojan/ss share links into Xray outbound JSON. Pure Java (no Android deps). */
public class LinkParser {

    public static class Server {
        public String name, protocol, host, outboundJson, raw, source;
        /** VLESS Encryption string (mlkem768x25519plus...), or "none". */
        public String encryption = "none";
        public int port;
        public long ping = -1;
        public Server() {}
        public Server(String name, String protocol, String host, int port, String outboundJson, String raw) {
            this.name = name; this.protocol = protocol; this.host = host; this.port = port;
            this.outboundJson = outboundJson; this.raw = raw; this.source = "manual";
        }
    }

    public static List<Server> parseMany(String text) {
        List<Server> out = new ArrayList<>();
        if (text == null) return out;
        for (String line : text.split("[\\r\\n]+")) {
            line = line.trim();
            if (line.isEmpty()) continue;
            try {
                Server s = parse(line);
                if (s != null) out.add(s);
            } catch (Exception ignored) {}
        }
        return out;
    }

    public static Server parse(String link) throws Exception {
        link = link.trim();
        if (link.startsWith("vless://")) return parseVless(link);
        if (link.startsWith("vmess://")) return parseVmess(link);
        if (link.startsWith("trojan://")) return parseTrojan(link);
        if (link.startsWith("ss://")) return parseSs(link);
        return null;
    }

    // ---------- helpers ----------
    static String esc(String s) {
        if (s == null) return "";
        return s.replace("\\", "\\\\").replace("\"", "\\\"")
                .replace("\n", "\\n").replace("\r", "\\r").replace("\t", "\\t");
    }
    static String q(String s) { return "\"" + esc(s) + "\""; }
    static String dec(String s) {
        try { return URLDecoder.decode(s, "UTF-8"); } catch (Exception e) { return s; }
    }
    static Map<String, String> query(String qs) {
        Map<String, String> m = new LinkedHashMap<>();
        if (qs == null) return m;
        for (String p : qs.split("&")) {
            int i = p.indexOf('=');
            if (i > 0) {
                String key = dec(p.substring(0, i));
                String val = p.substring(i + 1);
                // The encryption value is a dot-joined key string: a literal
                // '+' in it is key material, not an encoded space, so only
                // percent-decode it (URLDecoder would corrupt '+' to ' ').
                m.put(key, "encryption".equals(key) ? percentDecode(val) : dec(val));
            } else if (!p.isEmpty()) m.put(dec(p), "");
        }
        return m;
    }

    /** Percent-decode (%XX as UTF-8 bytes) leaving '+' untouched. */
    static String percentDecode(String s) {
        if (s == null || s.indexOf('%') < 0) return s;
        java.io.ByteArrayOutputStream bytes = new java.io.ByteArrayOutputStream();
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '%' && i + 2 < s.length()) {
                int hi = Character.digit(s.charAt(i + 1), 16);
                int lo = Character.digit(s.charAt(i + 2), 16);
                if (hi >= 0 && lo >= 0) { bytes.write(hi * 16 + lo); i += 2; continue; }
            }
            if (c < 128) bytes.write(c);
            else {
                try { bytes.write(String.valueOf(c).getBytes("UTF-8")); }
                catch (Exception ignored) {}
            }
        }
        try { return new String(bytes.toByteArray(), "UTF-8"); }
        catch (Exception e) { return s; }
    }

    /** Absent/empty encryption means none (the core rejects an empty value);
     *  any real value is preserved exactly as given. */
    public static String normalizeEncryption(String v) {
        if (v == null) return "none";
        String t = v.trim();
        if (t.isEmpty() || t.equalsIgnoreCase("none")) return "none";
        return t;
    }

    public static boolean hasVlessEncryption(String outboundJson) {
        return outboundJson != null && outboundJson.contains("mlkem768x25519plus");
    }

    /** Recover the encryption value from a stored outbound JSON (old saves). */
    public static String encryptionFromOutbound(String outboundJson) {
        if (outboundJson == null) return "none";
        java.util.regex.Matcher m = java.util.regex.Pattern
                .compile("\"encryption\"\\s*:\\s*\"((?:\\\\.|[^\"\\\\])*)\"")
                .matcher(outboundJson);
        if (!m.find()) return "none";
        return normalizeEncryption(m.group(1).replace("\\\"", "\"").replace("\\\\", "\\"));
    }

    /** Turn a raw core failure into a clear message, keeping the full
     *  original error text at the end (also logged verbatim by callers). */
    public static String describeCoreError(String msg) {
        if (msg == null || msg.isEmpty()) return "Unknown core error";
        String low = msg.toLowerCase(java.util.Locale.US);
        if (low.contains("without tls") || low.contains("prohibited"))
            return "Plain VLESS without TLS/encryption was rejected by the core "
                    + "for a public server. Use a link with TLS/Reality, or with "
                    + "VLESS Encryption (encryption=mlkem768x25519plus...). Core said: " + msg;
        if (low.contains("mlkem") || low.contains("encryption") || low.contains("decryption"))
            return "VLESS Encryption error: the core rejected this server's "
                    + "encryption settings. Check that the link's encryption value "
                    + "matches the panel/server. Core said: " + msg;
        return msg;
    }
    static String b64decode(String s) throws UnsupportedEncodingException {
        s = s.trim().replaceAll("\\s", "").replace('-', '+').replace('_', '/');
        while (s.length() % 4 != 0) s += "=";
        return new String(Base64.getDecoder().decode(s), "UTF-8");
    }
    /** split link into [userinfo, host, port, query, fragment] */
    static String[] splitLink(String rest) {
        String frag = "";
        int h = rest.indexOf('#');
        if (h >= 0) { frag = dec(rest.substring(h + 1)); rest = rest.substring(0, h); }
        String qs = "";
        int qi = rest.indexOf('?');
        if (qi >= 0) { qs = rest.substring(qi + 1); rest = rest.substring(0, qi); }
        String user = "", hostport = rest;
        int at = rest.lastIndexOf('@');
        if (at >= 0) { user = rest.substring(0, at); hostport = rest.substring(at + 1); }
        int slash = hostport.indexOf('/');
        if (slash >= 0) hostport = hostport.substring(0, slash);
        String host; int port;
        if (hostport.startsWith("[")) {
            int close = hostport.indexOf(']');
            host = hostport.substring(1, close);
            port = Integer.parseInt(hostport.substring(close + 2));
        } else {
            int c = hostport.lastIndexOf(':');
            host = hostport.substring(0, c);
            port = Integer.parseInt(hostport.substring(c + 1));
        }
        return new String[]{user, host, String.valueOf(port), qs, frag};
    }

    static String streamSettings(Map<String, String> p, String defaultSecurity) {
        String net = p.getOrDefault("type", "tcp").toLowerCase();
        if (net.equals("h2")) net = "http";
        String security = p.getOrDefault("security", defaultSecurity).toLowerCase();
        StringBuilder sb = new StringBuilder();
        sb.append("\"streamSettings\":{\"network\":").append(q(net));
        sb.append(",\"security\":").append(q(security));
        String sni = p.getOrDefault("sni", p.getOrDefault("peer", ""));
        String host = p.getOrDefault("host", "");
        String path = p.getOrDefault("path", "/");
        if (security.equals("tls")) {
            sb.append(",\"tlsSettings\":{\"serverName\":").append(q(sni.isEmpty() ? host : sni));
            if (p.containsKey("fp")) sb.append(",\"fingerprint\":").append(q(p.get("fp")));
            if (p.containsKey("alpn") && !p.get("alpn").isEmpty()) {
                sb.append(",\"alpn\":[");
                String[] parts = p.get("alpn").split(",");
                for (int i = 0; i < parts.length; i++) { if (i > 0) sb.append(","); sb.append(q(parts[i].trim())); }
                sb.append("]");
            }
            if ("1".equals(p.get("allowInsecure")) || "true".equals(p.get("allowInsecure")))
                sb.append(",\"allowInsecure\":true");
            sb.append("}");
        } else if (security.equals("reality")) {
            sb.append(",\"realitySettings\":{\"serverName\":").append(q(sni));
            sb.append(",\"fingerprint\":").append(q(p.getOrDefault("fp", "chrome")));
            sb.append(",\"publicKey\":").append(q(p.getOrDefault("pbk", "")));
            sb.append(",\"shortId\":").append(q(p.getOrDefault("sid", "")));
            if (p.containsKey("spx")) sb.append(",\"spiderX\":").append(q(p.get("spx")));
            sb.append("}");
        }
        switch (net) {
            case "ws":
                sb.append(",\"wsSettings\":{\"path\":").append(q(path));
                if (!host.isEmpty()) sb.append(",\"headers\":{\"Host\":").append(q(host)).append("}");
                sb.append("}");
                break;
            case "grpc":
                sb.append(",\"grpcSettings\":{\"serviceName\":")
                  .append(q(p.getOrDefault("serviceName", path.replace("/", "")))).append("}");
                break;
            case "httpupgrade":
                sb.append(",\"httpupgradeSettings\":{\"path\":").append(q(path));
                if (!host.isEmpty()) sb.append(",\"host\":").append(q(host));
                sb.append("}");
                break;
            case "xhttp":
                sb.append(",\"xhttpSettings\":{\"path\":").append(q(path));
                if (!host.isEmpty()) sb.append(",\"host\":").append(q(host));
                if (p.containsKey("mode")) sb.append(",\"mode\":").append(q(p.get("mode")));
                sb.append("}");
                break;
            case "http":
                sb.append(",\"httpSettings\":{\"path\":").append(q(path));
                if (!host.isEmpty()) sb.append(",\"host\":[").append(q(host)).append("]");
                sb.append("}");
                break;
            default:
                if ("http".equals(p.get("headerType"))) {
                    sb.append(",\"tcpSettings\":{\"header\":{\"type\":\"http\",\"request\":{\"path\":[")
                      .append(q(path)).append("]");
                    if (!host.isEmpty()) sb.append(",\"headers\":{\"Host\":[").append(q(host)).append("]}");
                    sb.append("}}}");
                }
        }
        sb.append("}");
        return sb.toString();
    }

    // ---------- protocols ----------
    static Server parseVless(String link) {
        String[] parts = splitLink(link.substring("vless://".length()));
        Map<String, String> p = query(parts[3]);
        String uuid = dec(parts[0]);
        String encryption = normalizeEncryption(p.get("encryption"));
        StringBuilder user = new StringBuilder();
        user.append("{\"id\":").append(q(uuid));
        // Per Xray schema the client VLESS Encryption string lives on the
        // user object: settings.vnext[].users[].encryption ("none" = off).
        user.append(",\"encryption\":").append(q(encryption));
        if (p.containsKey("flow") && !p.get("flow").isEmpty())
            user.append(",\"flow\":").append(q(p.get("flow")));
        user.append("}");
        String json = "{\"tag\":\"proxy\",\"protocol\":\"vless\",\"settings\":{\"vnext\":[{\"address\":"
                + q(parts[1]) + ",\"port\":" + parts[2] + ",\"users\":[" + user + "]}]},"
                + streamSettings(p, "none") + "}";
        String name = parts[4].isEmpty() ? parts[1] : parts[4];
        Server server = new Server(name, "VLESS", parts[1], Integer.parseInt(parts[2]), json, link);
        server.encryption = encryption;
        return server;
    }

    static Server parseTrojan(String link) {
        String[] parts = splitLink(link.substring("trojan://".length()));
        Map<String, String> p = query(parts[3]);
        if (!p.containsKey("sni") && !p.containsKey("peer")) p.put("sni", parts[1]);
        String json = "{\"tag\":\"proxy\",\"protocol\":\"trojan\",\"settings\":{\"servers\":[{\"address\":"
                + q(parts[1]) + ",\"port\":" + parts[2] + ",\"password\":" + q(dec(parts[0])) + "}]},"
                + streamSettings(p, "tls") + "}";
        String name = parts[4].isEmpty() ? parts[1] : parts[4];
        return new Server(name, "Trojan", parts[1], Integer.parseInt(parts[2]), json, link);
    }

    static Server parseSs(String link) throws Exception {
        String rest = link.substring("ss://".length());
        String frag = "";
        int h = rest.indexOf('#');
        if (h >= 0) { frag = dec(rest.substring(h + 1)); rest = rest.substring(0, h); }
        int qi = rest.indexOf('?');
        if (qi >= 0) rest = rest.substring(0, qi); // plugin params ignored in v1
        String method, password, host; int port;
        if (rest.contains("@")) {
            String[] parts = splitLink(rest);
            String userinfo = parts[0];
            String decoded;
            try { decoded = b64decode(userinfo); } catch (Exception e) { decoded = dec(userinfo); }
            int c = decoded.indexOf(':');
            if (c < 0) { decoded = dec(userinfo); c = decoded.indexOf(':'); }
            method = decoded.substring(0, c);
            password = decoded.substring(c + 1);
            host = parts[1]; port = Integer.parseInt(parts[2]);
        } else {
            String decoded = b64decode(rest);
            int at = decoded.lastIndexOf('@');
            String cred = decoded.substring(0, at);
            String[] hp = splitLink(decoded.substring(at + 1));
            int c = cred.indexOf(':');
            method = cred.substring(0, c);
            password = cred.substring(c + 1);
            host = hp[1]; port = Integer.parseInt(hp[2]);
        }
        String json = "{\"tag\":\"proxy\",\"protocol\":\"shadowsocks\",\"settings\":{\"servers\":[{\"address\":"
                + q(host) + ",\"port\":" + port + ",\"method\":" + q(method)
                + ",\"password\":" + q(password) + "}]}}";
        return new Server(frag.isEmpty() ? host : frag, "Shadowsocks", host, port, json, link);
    }

    static Server parseVmess(String link) throws Exception {
        String jsonText = b64decode(link.substring("vmess://".length()));
        Map<String, String> f = parseFlatJson(jsonText);
        String add = f.getOrDefault("add", "");
        int port = Integer.parseInt(f.getOrDefault("port", "443"));
        Map<String, String> p = new LinkedHashMap<>();
        p.put("type", f.getOrDefault("net", "tcp"));
        String tls = f.getOrDefault("tls", "");
        p.put("security", tls.isEmpty() ? "none" : tls);
        if (f.containsKey("sni")) p.put("sni", f.get("sni"));
        if (f.containsKey("host")) p.put("host", f.get("host"));
        if (f.containsKey("path")) p.put("path", f.get("path"));
        if (f.containsKey("alpn")) p.put("alpn", f.get("alpn"));
        if (f.containsKey("fp")) p.put("fp", f.get("fp"));
        if ("http".equals(f.get("type"))) p.put("headerType", "http");
        String aid = f.getOrDefault("aid", "0");
        String json = "{\"tag\":\"proxy\",\"protocol\":\"vmess\",\"settings\":{\"vnext\":[{\"address\":"
                + q(add) + ",\"port\":" + port + ",\"users\":[{\"id\":" + q(f.getOrDefault("id", ""))
                + ",\"alterId\":" + aid + ",\"security\":" + q(f.getOrDefault("scy", "auto")) + "]}]},"
                + streamSettings(p, "none") + "}";
        String name = f.getOrDefault("ps", add);
        return new Server(name.isEmpty() ? add : name, "VMess", add, port, json, link);
    }

    /** Minimal flat JSON object parser (string/number values) for vmess links. */
    static Map<String, String> parseFlatJson(String s) {
        Map<String, String> m = new LinkedHashMap<>();
        int i = 0, n = s.length();
        while (i < n) {
            int ks = s.indexOf('"', i);
            if (ks < 0) break;
            StringBuilder key = new StringBuilder();
            i = ks + 1;
            while (i < n && s.charAt(i) != '"') {
                if (s.charAt(i) == '\\' && i + 1 < n) i++;
                key.append(s.charAt(i)); i++;
            }
            i++; // closing quote
            int colon = s.indexOf(':', i);
            if (colon < 0) break;
            i = colon + 1;
            while (i < n && Character.isWhitespace(s.charAt(i))) i++;
            String value;
            if (i < n && s.charAt(i) == '"') {
                StringBuilder v = new StringBuilder();
                i++;
                while (i < n && s.charAt(i) != '"') {
                    if (s.charAt(i) == '\\' && i + 1 < n) {
                        i++;
                        char c = s.charAt(i);
                        if (c == 'n') v.append('\n');
                        else if (c == 't') v.append('\t');
                        else if (c == 'u' && i + 4 < n) {
                            v.append((char) Integer.parseInt(s.substring(i + 1, i + 5), 16));
                            i += 4;
                        } else v.append(c);
                    } else v.append(s.charAt(i));
                    i++;
                }
                i++;
                value = v.toString();
            } else {
                int start = i;
                while (i < n && ",}] \t\r\n".indexOf(s.charAt(i)) < 0) i++;
                value = s.substring(start, i);
            }
            m.put(key.toString(), value);
        }
        return m;
    }

    /** Decode a subscription body: plain links, base64 of links, or an
     *  HTML/JSON page that embeds the links (some panels serve an info
     *  page over plain HTTP). Returns newline-separated share links. */
    public static String decodeSubscriptionBody(String body) {
        if (body == null) return "";
        String t = body.trim()
                .replace("&amp;", "&").replace("&quot;", "\"")
                .replace("&#39;", "'").replace("&lt;", "<").replace("&gt;", ">");
        String found = extractLinks(t);
        if (!found.isEmpty()) return found;
        try {
            String dec = b64decode(t.replaceAll("\\s+", ""));
            String f2 = extractLinks(dec);
            return f2.isEmpty() ? dec : f2;
        } catch (Exception e) { return t; }
    }

    /** Pull vless/vmess/trojan/ss links out of arbitrary text. */
    public static String extractLinks(String text) {
        if (text == null) return "";
        java.util.regex.Matcher m = java.util.regex.Pattern.compile(
                "(?:vless|vmess|trojan|ss)://[^\\s\"<>\\\\]+").matcher(text);
        StringBuilder out = new StringBuilder();
        while (m.find()) {
            String link = m.group();
            while (link.endsWith(")") || link.endsWith("]") || link.endsWith(","))
                link = link.substring(0, link.length() - 1);
            out.append(link).append("\n");
        }
        return out.toString().trim();
    }

    /** Normalize a subscription URL: add a scheme when the user pasted a
     *  bare host/path. Explicit http:// and https:// are kept as-is. */
    public static String normalizeSubUrl(String url) {
        if (url == null) return "";
        String u = url.trim();
        if (u.isEmpty()) return u;
        String low = u.toLowerCase(java.util.Locale.US);
        if (low.startsWith("http://") || low.startsWith("https://")) return u;
        return "http://" + u;
    }
}
