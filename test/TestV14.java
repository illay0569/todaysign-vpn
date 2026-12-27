import cv.todaysign.vpn.DnsTunnel;
import cv.todaysign.vpn.Scanner;
import org.json.JSONObject;
import java.util.List;

public class TestV14 {
    static int passed = 0, failed = 0;
    static void check(String name, boolean ok, String detail) {
        if (ok) { passed++; System.out.println("PASS " + name); }
        else { failed++; System.out.println("FAIL " + name + " :: " + detail); }
    }
    public static void main(String[] args) throws Exception {
        // dnsl link parse (masterdns)
        DnsTunnel.Profile p = DnsTunnel.parseLink(
            "dnsl://masterdns?name=My%20Tunnel&domain=t.example.com&key=secret123&method=3&resolvers=8.8.8.8,1.1.1.1");
        check("dnsl-master", p != null && "My Tunnel".equals(p.name)
            && "t.example.com".equals(p.domain) && "secret123".equals(p.key)
            && p.method == 3 && p.resolverList().size() == 2 && p.validate() == null,
            String.valueOf(p));
        // roundtrip
        DnsTunnel.Profile p2 = DnsTunnel.parseLink(p.toLink());
        check("dnsl-roundtrip", p2 != null && p2.domain.equals(p.domain)
            && p2.key.equals(p.key) && p2.method == 3, p.toLink());
        // soar profile fields
        DnsTunnel.Profile soar = DnsTunnel.parseLink(
            "dnsl://soar?domain=zone.example.com&key=PUBKEY&country=IR&resolvers=9.9.9.9");
        check("dnsl-soar", soar != null && DnsTunnel.ENGINE_SOAR.equals(soar.engine)
            && "IR".equals(soar.country) && soar.engineBundled() && soar.validate() == null,
            String.valueOf(soar));
        // cotten
        DnsTunnel.Profile cot = DnsTunnel.parseLink(
            "dnsl://cottendns?domain=c.example.com&key=k&method=1");
        check("dnsl-cotten", cot != null && DnsTunnel.ENGINE_COTTEN.equals(cot.engine)
            && cot.engineBundled(), String.valueOf(cot));
        // validation failures
        DnsTunnel.Profile bad = new DnsTunnel.Profile();
        check("validate-empty", bad.validate() != null, "expected error");
        bad.domain = "t.example.com"; bad.method = 0; bad.key = "";
        check("validate-method-none", bad.validate() == null, String.valueOf(bad.validate()));
        // config toml
        p.method = 5;
        String toml = DnsTunnel.masterConfigToml(p, 18000, "/data/protect.sock");
        check("toml", toml.contains("DOMAINS = [\"t.example.com\"]")
            && toml.contains("DATA_ENCRYPTION_METHOD = 5")
            && toml.contains("LISTEN_PORT = 18000")
            && toml.contains("FD_CONTROL_UNIX_SOCKET = \"/data/protect.sock\""), toml);
        check("resolvers-file", DnsTunnel.resolversFile(p).equals("8.8.8.8\n1.1.1.1\n"),
            DnsTunnel.resolversFile(p));
        // socks outbound chain
        JSONObject out = new JSONObject(DnsTunnel.socksOutboundJson(18000));
        check("socks-outbound", "socks".equals(out.getString("protocol"))
            && out.toString().contains("18000"), out.toString());
        // scanner CIDR expand + cap
        List<String> ips = Scanner.expandTargets("104.16.0.0/30, 1.2.3.4", 1024);
        check("cidr-expand", ips.size() == 5 && ips.get(0).equals("104.16.0.0")
            && ips.get(4).equals("1.2.3.4"), ips.toString());
        check("cidr-cap", Scanner.expandTargets("10.0.0.0/8", 100).size() == 100, "cap");
        // DNS query/response logic
        byte[] q = Scanner.buildDnsQuery("example.com", 16, 0x1234);
        check("dns-query", q.length > 12 && (q[0] & 255) == 0x12 && (q[1] & 255) == 0x34,
            "len=" + q.length);
        byte[] resp = q.clone();
        resp[2] = (byte) 0x81; resp[3] = (byte) 0x80; resp[7] = 1; // QR + ANCOUNT=1
        check("dns-response-ok", Scanner.dnsResponseOk(resp, resp.length, 0x1234), "ok");
        check("dns-response-bad-id", !Scanner.dnsResponseOk(resp, resp.length, 0x9999), "bad id");
        System.out.println(passed + "/" + (passed + failed) + " passed");
        if (failed > 0) System.exit(1);
    }
}
