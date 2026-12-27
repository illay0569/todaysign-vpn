import cv.todaysign.vpn.ConfigBuilder;
import cv.todaysign.vpn.LinkParser;
import org.json.JSONObject;

public class TestV13 {
    static int passed = 0, failed = 0;
    static void check(String name, boolean ok, String detail) {
        if (ok) { passed++; System.out.println("PASS " + name); }
        else { failed++; System.out.println("FAIL " + name + " :: " + detail); }
    }

    public static void main(String[] args) throws Exception {
        LinkParser.Server s = LinkParser.parse(
            "vless://11111111-2222-3333-4444-555555555555@de.example.com:443?encryption=none&security=reality&sni=www.microsoft.com&fp=chrome&pbk=PUBKEY123&sid=ab12&type=tcp#DE");

        // Default global config
        ConfigBuilder.Options o = new ConfigBuilder.Options();
        JSONObject c = new JSONObject(ConfigBuilder.build(s.outboundJson, o));
        check("global-inbounds", c.getJSONArray("inbounds").length() == 3
            && c.toString().contains("\"socks\"") && c.toString().contains("10808")
            && c.toString().contains("10809"), c.toString());
        check("global-no-direct-rules", c.getJSONObject("routing").getJSONArray("rules").length() == 0,
            c.getJSONObject("routing").toString());
        check("stats-policy", c.has("stats")
            && c.getJSONObject("policy").getJSONObject("system").getBoolean("statsOutboundDownlink"),
            c.toString());

        // Bypass Iran
        o.routingMode = "bypass_iran";
        c = new JSONObject(ConfigBuilder.build(s.outboundJson, o));
        String cs = c.toString();
        check("bypass-iran", cs.contains("geosite:category-ir") && cs.contains("geoip:ir")
            && cs.contains("geoip:private"), cs);

        // Custom rules + ports + LAN
        o = new ConfigBuilder.Options();
        o.routingMode = "custom";
        o.customDirectDomains = "example.com\ngeosite:cn";
        o.customDirectIps = "10.0.0.0/8\ngeoip:ir";
        o.socksPort = 20170; o.httpPort = 20171; o.allowLan = true;
        cs = ConfigBuilder.build(s.outboundJson, o);
        check("custom-rules", cs.contains("domain:example.com") && cs.contains("geosite:cn")
            && cs.contains("10.0.0.0/8") && cs.contains("20170") && cs.contains("0.0.0.0"), cs);

        // Mux + fragment + fakedns + log level
        o = new ConfigBuilder.Options();
        o.mux = true; o.muxConcurrency = 4;
        o.fragment = true; o.fakeDns = true; o.logLevel = "debug";
        cs = ConfigBuilder.build(s.outboundJson, o);
        check("mux-fragment-fakedns", cs.contains("\"mux\"") && cs.contains("\"concurrency\":4")
            && cs.contains("dialerProxy") && cs.contains("tlshello")
            && cs.contains("fakedns") && cs.contains("\"debug\""), cs);

        // Sniffing off
        o = new ConfigBuilder.Options();
        o.sniffing = false;
        cs = ConfigBuilder.build(s.outboundJson, o);
        check("sniffing-off", !cs.contains("sniffing"), cs);

        // Stats delta parsing (AndroidLibXrayLite format)
        long[] d = ConfigBuilder.parseStatsDelta("proxy,uplink,1024;proxy,downlink,8192;direct,downlink,999;");
        check("stats-parse", d != null && d[0] == 1024 && d[1] == 8192,
            d == null ? "null" : d[0] + "/" + d[1]);
        check("stats-empty", ConfigBuilder.parseStatsDelta("") == null
            && ConfigBuilder.parseStatsDelta(null) == null, "not null");
        d = ConfigBuilder.parseStatsDelta("proxy,downlink,500;");
        check("stats-partial", d != null && d[0] == 0 && d[1] == 500, "bad");

        // Probe config
        cs = ConfigBuilder.probeConfig(s.outboundJson, new ConfigBuilder.Options());
        check("probe-config", cs.contains("\"proxy\"") && !cs.contains("inbounds"), cs);

        System.out.println(passed + " passed, " + failed + " failed");
        if (failed > 0) System.exit(1);
    }
}
