import cv.todaysign.vpn.ConfigBuilder;
import cv.todaysign.vpn.LinkParser;
import org.json.JSONObject;
import java.util.Base64;
import java.util.List;

/** v1.13: VLESS Encryption (encryption=mlkem768x25519plus...) client support. */
public class TestV113 {
    static int passed = 0, failed = 0;
    static void check(String name, boolean ok, String detail) {
        if (ok) { passed++; System.out.println("PASS " + name); }
        else { failed++; System.out.println("FAIL " + name + " :: " + detail); }
    }

    static String userEncryption(String outboundJson) throws Exception {
        JSONObject o = new JSONObject(outboundJson);
        return o.getJSONObject("settings").getJSONArray("vnext").getJSONObject(0)
                .getJSONArray("users").getJSONObject(0).getString("encryption");
    }

    public static void main(String[] args) throws Exception {
        // Panel-style plain VLESS + WS (no TLS) with VLESS Encryption.
        // Key material deliberately includes '+', '/', '-', '_' and '=' padding:
        // a literal '+' must survive (it is not an encoded space).
        String enc = "mlkem768x25519plus.native.0rtt.100-111-1111.75-0-111"
                + ".AbC+def/ghi_jkl-mnoPQRstuVWXyz0123456789ab==";
        String link = "vless://11111111-2222-3333-4444-555555555555@panel.example.com:8080"
                + "?encryption=" + enc
                + "&security=none&type=ws&host=panel.example.com&path=%2Fws-vless#Panel%20WS";
        LinkParser.Server s = LinkParser.parse(link);
        check("panel-ws-plain-parsed", s != null && s.port == 8080
                && "Panel WS".equals(s.name), s == null ? "null" : s.outboundJson);
        check("encryption-model-exact", s != null && enc.equals(s.encryption),
                s == null ? "null" : s.encryption);
        check("encryption-in-outbound-users", s != null
                && enc.equals(userEncryption(s.outboundJson)),
                s == null ? "null" : s.outboundJson);
        check("ws-plain-stream", s != null
                && s.outboundJson.contains("\"security\":\"none\"")
                && s.outboundJson.contains("\"wsSettings\"")
                && s.outboundJson.contains("/ws-vless"), s == null ? "null" : s.outboundJson);

        // Full Xray config JSON (what the core receives) keeps it in place.
        JSONObject cfg = new JSONObject(ConfigBuilder.build(s.outboundJson, new ConfigBuilder.Options()));
        JSONObject proxy = cfg.getJSONArray("outbounds").getJSONObject(0);
        String cfgEnc = proxy.getJSONObject("settings").getJSONArray("vnext").getJSONObject(0)
                .getJSONArray("users").getJSONObject(0).getString("encryption");
        check("encryption-in-full-config", enc.equals(cfgEnc), cfgEnc);
        JSONObject probe = new JSONObject(ConfigBuilder.probeConfig(s.outboundJson, new ConfigBuilder.Options()));
        check("encryption-in-probe-config", enc.equals(probe.getJSONArray("outbounds")
                .getJSONObject(0).getJSONObject("settings").getJSONArray("vnext")
                .getJSONObject(0).getJSONArray("users").getJSONObject(0)
                .getString("encryption")), probe.toString());

        // Percent-encoded form decodes to the exact same string.
        String encEncoded = enc.replace("+", "%2B").replace("/", "%2F").replace("=", "%3D");
        LinkParser.Server s2 = LinkParser.parse(link.replace(enc, encEncoded));
        check("encryption-percent-decoded", s2 != null && enc.equals(s2.encryption)
                && enc.equals(userEncryption(s2.outboundJson)),
                s2 == null ? "null" : s2.encryption);

        // Round-trip through the raw link (edit / share / QR all use raw).
        LinkParser.Server rt = LinkParser.parse(s.raw);
        check("raw-roundtrip", rt != null && enc.equals(rt.encryption)
                && s.raw.equals(rt.raw), rt == null ? "null" : rt.encryption);
        // Duplicate path copies the model field alongside raw/outbound.
        LinkParser.Server copy = new LinkParser.Server(s.name + " (copy)", s.protocol,
                s.host, s.port, s.outboundJson, s.raw);
        copy.encryption = s.encryption;
        check("duplicate-preserves", enc.equals(copy.encryption)
                && enc.equals(userEncryption(copy.outboundJson)), copy.encryption);
        // Old stored saves (no model field) recover it from the outbound JSON.
        check("recover-from-outbound", enc.equals(
                LinkParser.encryptionFromOutbound(s.outboundJson)), s.outboundJson);

        // Subscription bodies (plain and base64) preserve it.
        List<LinkParser.Server> sub = LinkParser.parseMany(
                LinkParser.decodeSubscriptionBody(link + "\n"));
        check("subscription-plain", sub.size() == 1 && enc.equals(sub.get(0).encryption),
                "size=" + sub.size());
        String b64 = Base64.getEncoder().encodeToString((link + "\n").getBytes("UTF-8"));
        sub = LinkParser.parseMany(LinkParser.decodeSubscriptionBody(b64));
        check("subscription-base64", sub.size() == 1 && enc.equals(sub.get(0).encryption),
                "size=" + sub.size());

        // Absent param = none, old configs unchanged.
        LinkParser.Server old = LinkParser.parse(
                "vless://11111111-2222-3333-4444-555555555555@de.example.com:443"
                + "?security=reality&sni=www.microsoft.com&fp=chrome&pbk=PUBKEY123&sid=ab12&type=tcp#DE");
        check("absent-is-none", old != null && "none".equals(old.encryption)
                && "none".equals(userEncryption(old.outboundJson)),
                old == null ? "null" : old.outboundJson);
        // Explicit none / empty also normalize to none (core rejects empty).
        LinkParser.Server none = LinkParser.parse(
                "vless://11111111-2222-3333-4444-555555555555@a.example.com:443?encryption=none&security=tls&type=tcp#A");
        check("explicit-none", none != null && "none".equals(userEncryption(none.outboundJson)),
                none == null ? "null" : none.outboundJson);
        LinkParser.Server empty = LinkParser.parse(
                "vless://11111111-2222-3333-4444-555555555555@a.example.com:443?encryption=&security=tls&type=tcp#A");
        check("empty-is-none", empty != null && "none".equals(empty.encryption)
                && "none".equals(userEncryption(empty.outboundJson)),
                empty == null ? "null" : empty.outboundJson);

        // Clear error messages keep the full core error.
        String plainErr = "vless without TLS or other encryption is prohibited "
                + "unless the server address is a private IP or domain";
        String shown = LinkParser.describeCoreError(plainErr);
        check("error-plain-vless-clear", shown.contains("Plain VLESS")
                && shown.contains(plainErr), shown);
        String encErr = "invalid encryption: mlkem768x25519plus key length mismatch";
        shown = LinkParser.describeCoreError(encErr);
        check("error-encryption-clear", shown.contains("VLESS Encryption error")
                && shown.contains(encErr), shown);
        check("error-other-unchanged", "boom".equals(LinkParser.describeCoreError("boom")), "");

        System.out.println("TestV113: " + passed + " passed, " + failed + " failed");
        if (failed > 0) System.exit(1);
    }
}
