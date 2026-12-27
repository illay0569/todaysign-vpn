import cv.todaysign.vpn.ConfigBuilder;
import cv.todaysign.vpn.LinkParser;
import org.json.JSONObject;

/** v1.14: real-delay probe config + fallback URLs + failure reasons. */
public class TestV114 {
    static int passed = 0, failed = 0;
    static void check(String name, boolean ok, String detail) {
        if (ok) { passed++; System.out.println("PASS " + name); }
        else { failed++; System.out.println("FAIL " + name + " :: " + detail); }
    }

    public static void main(String[] args) throws Exception {
        // Panel-style plain VLESS + WS + VLESS Encryption (HTTP subscription).
        String enc = "mlkem768x25519plus.native.0rtt.100-111-1111.75-0-111"
                + ".AbC+def/ghi_jkl-mnoPQRstuVWXyz0123456789ab==";
        LinkParser.Server s = LinkParser.parse(
                "vless://11111111-2222-3333-4444-555555555555@panel.example.com:8080"
                + "?encryption=" + enc
                + "&security=none&type=ws&host=panel.example.com&path=%2Fws-vless#Panel");
        JSONObject probe = new JSONObject(
                ConfigBuilder.probeConfig(s.outboundJson, new ConfigBuilder.Options()));
        check("probe has dns", probe.has("dns")
                && probe.getJSONObject("dns").getJSONArray("servers").length() >= 1,
                probe.toString());
        check("probe has routing", probe.has("routing"), probe.toString());
        check("probe log not none", !"none".equals(
                probe.getJSONObject("log").getString("loglevel")), probe.toString());
        check("probe no inbounds", !probe.has("inbounds"), probe.toString());
        String probeStr = probe.toString();
        check("probe keeps encryption", probeStr.contains("mlkem768x25519plus"), probeStr);
        check("probe proxy first", "proxy".equals(probe.getJSONArray("outbounds")
                .getJSONObject(0).optString("tag")), probeStr);

        // TLS VLESS probe too.
        LinkParser.Server tls = LinkParser.parse(
                "vless://11111111-2222-3333-4444-555555555555@example.com:443"
                + "?encryption=none&security=tls&type=tcp&sni=example.com#TLS");
        JSONObject probe2 = new JSONObject(
                ConfigBuilder.probeConfig(tls.outboundJson, new ConfigBuilder.Options()));
        check("tls probe ok", probe2.has("dns") && probe2.has("outbounds"), probe2.toString());

        check("fallback urls", ConfigBuilder.DELAY_TEST_URLS.length >= 2
                && ConfigBuilder.DELAY_TEST_URLS[0].contains("generate_204"),
                String.join(",", ConfigBuilder.DELAY_TEST_URLS));
        check("timeout reason", ConfigBuilder.describeDelayError("context deadline exceeded")
                .contains("timeout"), "");
        check("refused reason", ConfigBuilder.describeDelayError("dial tcp: connection refused")
                .contains("refused"), "");
        check("empty reason", !ConfigBuilder.describeDelayError("").isEmpty(), "");

        System.out.println(passed + " passed, " + failed + " failed");
        if (failed > 0) System.exit(1);
    }
}
