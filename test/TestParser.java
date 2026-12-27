import cv.todaysign.vpn.LinkParser;
import java.util.Base64;
import java.util.List;

public class TestParser {
    static int passed = 0, failed = 0;
    static void check(String name, boolean ok, String detail) {
        if (ok) { passed++; System.out.println("PASS " + name); }
        else { failed++; System.out.println("FAIL " + name + " :: " + detail); }
    }
    public static void main(String[] args) throws Exception {
        // VLESS + Reality
        LinkParser.Server s = LinkParser.parse(
            "vless://11111111-2222-3333-4444-555555555555@de.example.com:443?encryption=none&security=reality&sni=www.microsoft.com&fp=chrome&pbk=PUBKEY123&sid=ab12&type=tcp&flow=xtls-rprx-vision#Germany%20Frankfurt");
        check("vless-reality", s != null && s.name.equals("Germany Frankfurt") && s.port == 443
            && s.outboundJson.contains("\"realitySettings\"") && s.outboundJson.contains("PUBKEY123")
            && s.outboundJson.contains("xtls-rprx-vision"), s == null ? "null" : s.outboundJson);

        // VLESS + WS + TLS
        s = LinkParser.parse("vless://aaaaaaaa-bbbb-cccc-dddd-eeeeeeeeeeee@nl.example.com:8443?security=tls&type=ws&path=%2Fws&host=cdn.example.com&sni=cdn.example.com#Netherlands");
        check("vless-ws-tls", s != null && s.outboundJson.contains("\"wsSettings\"")
            && s.outboundJson.contains("\"Host\":\"cdn.example.com\"")
            && s.outboundJson.contains("\"tlsSettings\""), s == null ? "null" : s.outboundJson);

        // VMess
        String vmessJson = "{\"v\":\"2\",\"ps\":\"Turkey Istanbul\",\"add\":\"tr.example.com\",\"port\":\"443\","
            + "\"id\":\"12345678-1234-1234-1234-123456789abc\",\"aid\":\"0\",\"scy\":\"auto\",\"net\":\"ws\","
            + "\"type\":\"none\",\"host\":\"tr.example.com\",\"path\":\"/vmess\",\"tls\":\"tls\",\"sni\":\"tr.example.com\"}";
        String vmessLink = "vmess://" + Base64.getEncoder().encodeToString(vmessJson.getBytes("UTF-8"));
        s = LinkParser.parse(vmessLink);
        check("vmess-ws-tls", s != null && s.name.equals("Turkey Istanbul") && s.host.equals("tr.example.com")
            && s.outboundJson.contains("\"protocol\":\"vmess\"") && s.outboundJson.contains("/vmess"),
            s == null ? "null" : s.outboundJson);

        // Trojan
        s = LinkParser.parse("trojan://secretpass@fi.example.com:443?sni=fi.example.com&type=tcp#Finland");
        check("trojan", s != null && s.outboundJson.contains("\"protocol\":\"trojan\"")
            && s.outboundJson.contains("secretpass") && s.outboundJson.contains("\"security\":\"tls\""),
            s == null ? "null" : s.outboundJson);

        // Shadowsocks SIP002
        String ssUser = Base64.getUrlEncoder().withoutPadding()
            .encodeToString("aes-256-gcm:mypassword".getBytes("UTF-8"));
        s = LinkParser.parse("ss://" + ssUser + "@se.example.com:8388#Sweden");
        check("ss-sip002", s != null && s.port == 8388 && s.outboundJson.contains("aes-256-gcm")
            && s.outboundJson.contains("mypassword"), s == null ? "null" : s.outboundJson);

        // Shadowsocks legacy full base64
        String ssLegacy = "ss://" + Base64.getEncoder()
            .encodeToString("chacha20-ietf-poly1305:pw2@no.example.com:1080".getBytes("UTF-8")) + "#Norway";
        s = LinkParser.parse(ssLegacy);
        check("ss-legacy", s != null && s.host.equals("no.example.com") && s.port == 1080
            && s.outboundJson.contains("chacha20-ietf-poly1305"), s == null ? "null" : s.outboundJson);

        // Base64 subscription body with 3 links
        String body = "vless://11111111-2222-3333-4444-555555555555@a.example.com:443?security=tls&sni=a.example.com#A\n"
            + vmessLink + "\n"
            + "trojan://pw@b.example.com:443#B\n";
        String b64body = Base64.getEncoder().encodeToString(body.getBytes("UTF-8"));
        List<LinkParser.Server> list = LinkParser.parseMany(LinkParser.decodeSubscriptionBody(b64body));
        check("subscription-base64", list.size() == 3, "size=" + list.size());

        // Plain subscription body
        list = LinkParser.parseMany(LinkParser.decodeSubscriptionBody(body));
        check("subscription-plain", list.size() == 3, "size=" + list.size());

        System.out.println("RESULT passed=" + passed + " failed=" + failed);
        if (failed > 0) System.exit(1);
    }
}
