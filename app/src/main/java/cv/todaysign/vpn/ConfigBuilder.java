package cv.todaysign.vpn;

import org.json.JSONArray;
import org.json.JSONObject;

/**
 * Builds the full Xray config JSON from a proxy outbound + user settings,
 * mirroring v2rayNG's options (routing, DNS, local ports, mux, fragment,
 * sniffing, fakeDNS, log level). Pure Java (org.json only) so it is unit-testable.
 */
public class ConfigBuilder {

    public static class Options {
        public String routingMode = "global"; // global | bypass_lan | bypass_iran | custom
        public String customDirectDomains = "";
        public String customDirectIps = "";
        public String remoteDns = "1.1.1.1";
        public String domesticDns = "8.8.8.8";
        public boolean sniffing = true;
        public boolean fakeDns = false;
        public int socksPort = 10808;
        public int httpPort = 10809;
        public boolean allowLan = false;
        public boolean mux = false;
        public int muxConcurrency = 8;
        public boolean fragment = false;
        public String fragmentPackets = "tlshello";
        public String fragmentLength = "100-200";
        public String fragmentInterval = "10-20";
        public String logLevel = "warning";
    }

    private static JSONArray splitList(String text, String prefixPlain) {
        JSONArray arr = new JSONArray();
        if (text == null) return arr;
        for (String part : text.split("[,\\n;]+")) {
            String v = part.trim();
            if (v.isEmpty()) continue;
            if (v.contains(":") || v.startsWith("geoip:") || v.startsWith("geosite:"))
                arr.put(v);
            else if (prefixPlain != null)
                arr.put(prefixPlain + v);
            else
                arr.put(v);
        }
        return arr;
    }

    private static JSONObject rule(String key, JSONArray values, String outbound) throws Exception {
        JSONObject r = new JSONObject();
        r.put("type", "field");
        r.put(key, values);
        r.put("outboundTag", outbound);
        return r;
    }

    private static JSONArray arr(String... values) {
        JSONArray a = new JSONArray();
        for (String v : values) a.put(v);
        return a;
    }

    /** Apply mux / fragment to the proxy outbound; returns extra outbounds to append. */
    private static JSONArray decorateOutbound(JSONObject proxy, Options o) throws Exception {
        JSONArray extra = new JSONArray();
        if (o.mux) {
            JSONObject mux = new JSONObject();
            mux.put("enabled", true);
            mux.put("concurrency", Math.max(1, o.muxConcurrency));
            proxy.put("mux", mux);
        }
        if (o.fragment) {
            JSONObject fragSettings = new JSONObject();
            JSONObject frag = new JSONObject();
            frag.put("packets", o.fragmentPackets);
            frag.put("length", o.fragmentLength);
            frag.put("interval", o.fragmentInterval);
            fragSettings.put("fragment", frag);
            JSONObject fragOut = new JSONObject();
            fragOut.put("tag", "fragment");
            fragOut.put("protocol", "freedom");
            fragOut.put("settings", fragSettings);
            extra.put(fragOut);
            JSONObject stream = proxy.optJSONObject("streamSettings");
            if (stream == null) { stream = new JSONObject(); proxy.put("streamSettings", stream); }
            JSONObject sockopt = stream.optJSONObject("sockopt");
            if (sockopt == null) { sockopt = new JSONObject(); stream.put("sockopt", sockopt); }
            sockopt.put("dialerProxy", "fragment");
        }
        return extra;
    }

    public static String build(String outboundJson, Options o) throws Exception {
        JSONObject proxy = new JSONObject(outboundJson);
        JSONArray extraOutbounds = decorateOutbound(proxy, o);

        JSONObject root = new JSONObject();
        root.put("log", new JSONObject().put("loglevel", o.logLevel));

        // DNS
        JSONObject dns = new JSONObject();
        JSONArray dnsServers = new JSONArray();
        if (o.fakeDns) {
            dnsServers.put("fakedns");
            JSONArray pools = new JSONArray();
            pools.put(new JSONObject().put("ipPool", "198.18.0.0/15").put("poolSize", 10000));
            dns.put("fakedns", pools);
        }
        dnsServers.put(o.remoteDns);
        if ("bypass_iran".equals(o.routingMode)) {
            JSONObject domestic = new JSONObject();
            domestic.put("address", o.domesticDns);
            domestic.put("port", 53);
            domestic.put("domains", arr("geosite:category-ir"));
            domestic.put("expectIPs", arr("geoip:ir"));
            dnsServers.put(domestic);
        } else if (!o.domesticDns.equals(o.remoteDns)) {
            dnsServers.put(o.domesticDns);
        }
        dns.put("servers", dnsServers);
        dns.put("queryStrategy", "UseIPv4");
        root.put("dns", dns);

        // Inbounds
        String listen = o.allowLan ? "0.0.0.0" : "127.0.0.1";
        JSONArray inbounds = new JSONArray();
        JSONObject tun = new JSONObject();
        tun.put("tag", "tun-in");
        tun.put("protocol", "tun");
        tun.put("settings", new JSONObject().put("name", "todaysign0").put("mtu", 1500));
        if (o.sniffing) tun.put("sniffing", sniffing(o));
        inbounds.put(tun);

        JSONObject socks = new JSONObject();
        socks.put("tag", "socks-in");
        socks.put("protocol", "socks");
        socks.put("listen", listen);
        socks.put("port", o.socksPort);
        socks.put("settings", new JSONObject().put("udp", true).put("auth", "noauth"));
        if (o.sniffing) socks.put("sniffing", sniffing(o));
        inbounds.put(socks);

        JSONObject http = new JSONObject();
        http.put("tag", "http-in");
        http.put("protocol", "http");
        http.put("listen", listen);
        http.put("port", o.httpPort);
        if (o.sniffing) http.put("sniffing", sniffing(o));
        inbounds.put(http);
        root.put("inbounds", inbounds);

        // Outbounds
        JSONArray outbounds = new JSONArray();
        outbounds.put(proxy);
        for (int i = 0; i < extraOutbounds.length(); i++) outbounds.put(extraOutbounds.get(i));
        outbounds.put(new JSONObject().put("tag", "direct").put("protocol", "freedom")
                .put("settings", new JSONObject().put("domainStrategy", "UseIPv4")));
        outbounds.put(new JSONObject().put("tag", "block").put("protocol", "blackhole"));
        root.put("outbounds", outbounds);

        // Routing
        JSONArray rules = new JSONArray();
        switch (o.routingMode) {
            case "bypass_lan":
                rules.put(rule("ip", arr("geoip:private"), "direct"));
                break;
            case "bypass_iran":
                rules.put(rule("domain", arr("geosite:category-ir"), "direct"));
                rules.put(rule("ip", arr("geoip:ir", "geoip:private"), "direct"));
                break;
            case "custom": {
                JSONArray domains = splitList(o.customDirectDomains, "domain:");
                JSONArray ips = splitList(o.customDirectIps, null);
                if (domains.length() > 0) rules.put(rule("domain", domains, "direct"));
                ips.put("geoip:private");
                rules.put(rule("ip", ips, "direct"));
                break;
            }
            default: // global: everything through proxy (LAN still reachable via TUN exclusion of own app)
                break;
        }
        JSONObject routing = new JSONObject();
        routing.put("domainStrategy", "IPIfNonMatch");
        routing.put("rules", rules);
        root.put("routing", routing);

        root.put("stats", new JSONObject());
        root.put("policy", new JSONObject().put("system", new JSONObject()
                .put("statsOutboundUplink", true)
                .put("statsOutboundDownlink", true)));
        return root.toString();
    }

    private static JSONObject sniffing(Options o) throws Exception {
        JSONObject s = new JSONObject();
        s.put("enabled", true);
        JSONArray dest = new JSONArray();
        if (o.fakeDns) dest.put("fakedns");
        dest.put("http"); dest.put("tls"); dest.put("quic");
        s.put("destOverride", dest);
        s.put("routeOnly", true);
        return s;
    }

    /**
     * Test URLs for real-delay measurement, tried in order until one answers.
     * A single endpoint (google generate_204) can be unreachable through some
     * servers even when the proxy itself works, which made the test always
     * fail for those servers; fallbacks fix that.
     */
    public static final String[] DELAY_TEST_URLS = {
            "https://www.google.com/generate_204",
            "https://cp.cloudflare.com/generate_204",
            "https://www.gstatic.com/generate_204"
    };

    /** Short human reason for a real-delay failure (full error stays in log). */
    public static String describeDelayError(String msg) {
        if (msg == null || msg.isEmpty()) return "no answer from server";
        String low = msg.toLowerCase(java.util.Locale.US);
        if (low.contains("timeout") || low.contains("deadline"))
            return "timeout (server did not answer in time)";
        if (low.contains("connection refused")) return "connection refused by server";
        if (low.contains("no such host") || low.contains("unknown host")
                || low.contains("dns")) return "DNS lookup failed";
        if (low.contains("tls") || low.contains("certificate") || low.contains("handshake"))
            return "TLS handshake failed";
        if (low.contains("unexpected status") || low.contains("status code"))
            return "test endpoint returned an unexpected status";
        if (low.contains("eof") || low.contains("reset") || low.contains("closed"))
            return "connection closed by server";
        return msg.length() > 90 ? msg.substring(0, 90) + "…" : msg;
    }

    /**
     * Config for real-delay measurement (no inbounds). Includes DNS and
     * routing like the live config: without them the probe instance could
     * fail to resolve the test host on networks with poisoned/blocked DNS,
     * so real delay never returned a result while TCP ping worked.
     */
    public static String probeConfig(String outboundJson, Options o) throws Exception {
        JSONObject proxy = new JSONObject(outboundJson);
        JSONArray extra = decorateOutbound(proxy, o);
        JSONObject root = new JSONObject();
        root.put("log", new JSONObject().put("loglevel", "warning"));
        JSONObject dns = new JSONObject();
        JSONArray dnsServers = new JSONArray();
        dnsServers.put(o.remoteDns);
        if (!o.domesticDns.equals(o.remoteDns)) dnsServers.put(o.domesticDns);
        dns.put("servers", dnsServers);
        dns.put("queryStrategy", "UseIPv4");
        root.put("dns", dns);
        JSONArray outbounds = new JSONArray();
        outbounds.put(proxy);
        for (int i = 0; i < extra.length(); i++) outbounds.put(extra.get(i));
        outbounds.put(new JSONObject().put("tag", "direct").put("protocol", "freedom")
                .put("settings", new JSONObject().put("domainStrategy", "UseIPv4")));
        root.put("outbounds", outbounds);
        JSONObject routing = new JSONObject();
        routing.put("domainStrategy", "IPIfNonMatch");
        routing.put("rules", new JSONArray());
        root.put("routing", routing);
        return root.toString();
    }

    /**
     * Parse one queryAllOutboundTrafficStats() result.
     * Format (AndroidLibXrayLite): "tag,direction,value;tag,direction,value;"
     * Values are deltas since the previous query (counters reset on read).
     * Returns {uplinkBytes, downlinkBytes} summed over all outbounds except direct/block,
     * or null when the string is empty/unparseable.
     */
    public static long[] parseStatsDelta(String stats) {
        if (stats == null || stats.trim().isEmpty()) return null;
        long up = 0, down = 0;
        boolean any = false;
        for (String entry : stats.split(";")) {
            String[] p = entry.trim().split(",");
            if (p.length != 3) continue;
            String tag = p[0].trim(), dir = p[1].trim();
            long value;
            try { value = Long.parseLong(p[2].trim()); } catch (Exception e) { continue; }
            if ("direct".equals(tag) || "block".equals(tag) || "fragment".equals(tag)) continue;
            if ("uplink".equals(dir)) { up += value; any = true; }
            else if ("downlink".equals(dir)) { down += value; any = true; }
        }
        return any ? new long[]{up, down} : null;
    }
}
