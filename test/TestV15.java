import cv.todaysign.vpn.DnsTunnel;
import java.util.List;

public class TestV15 {
    static int passed = 0, failed = 0;
    static void check(String name, boolean ok, String detail) {
        if (ok) { passed++; System.out.println("PASS " + name); }
        else { failed++; System.out.println("FAIL " + name + " :: " + detail); }
    }
    public static void main(String[] args) {
        // all three engines bundled in v1.5
        for (String eng : new String[]{DnsTunnel.ENGINE_MASTER,
                DnsTunnel.ENGINE_COTTEN, DnsTunnel.ENGINE_SOAR}) {
            DnsTunnel.Profile p = new DnsTunnel.Profile();
            p.engine = eng;
            check("bundled-" + eng, p.engineBundled(), eng);
        }
        // CottenDNS config toml
        DnsTunnel.Profile cot = DnsTunnel.parseLink(
            "dnsl://cottendns?domain=c.example.com&key=mykey&method=3&resolvers=8.8.8.8,1.1.1.1");
        String toml = DnsTunnel.cottenConfigToml(cot, 18000);
        check("cotten-toml-mode", toml.contains("TUNNEL_MODE = \"legacy\""), toml);
        check("cotten-toml-domain", toml.contains("DOMAINS = [\"c.example.com\"]"), toml);
        check("cotten-toml-key-method",
            toml.contains("ENCRYPTION_KEY = \"mykey\"")
            && toml.contains("DATA_ENCRYPTION_METHOD = 3"), toml);
        check("cotten-toml-socks",
            toml.contains("PROTOCOL_TYPE = \"SOCKS5\"")
            && toml.contains("LISTEN_PORT = 18000")
            && toml.contains("STARTUP_MODE = \"resolvers\"")
            && toml.contains("LOG_TO_FILE = false"), toml);
        // Soar args
        DnsTunnel.Profile soar = DnsTunnel.parseLink(
            "dnsl://soar?domain=zone.example.com&key=ABC123&country=ir&resolvers=9.9.9.9,8.8.4.4");
        List<String> a = DnsTunnel.soarArgs(soar, 18000, "/data/protect.sock");
        String joined = String.join(" ", a);
        check("soar-args-zone-key",
            joined.contains("-zone zone.example.com") && joined.contains("-key ABC123"), joined);
        check("soar-args-listen-resolvers",
            joined.contains("-listen 127.0.0.1:18000")
            && joined.contains("-resolvers 9.9.9.9,8.8.4.4"), joined);
        check("soar-args-country-protect",
            joined.contains("-country IR") && joined.contains("-protect /data/protect.sock"), joined);
        // Soar args without country/protect
        DnsTunnel.Profile soar2 = DnsTunnel.parseLink(
            "dnsl://soar?domain=z.example.com&key=K&resolvers=1.1.1.1");
        String j2 = String.join(" ", DnsTunnel.soarArgs(soar2, 18007, ""));
        check("soar-args-minimal",
            !j2.contains("-country") && !j2.contains("-protect")
            && j2.contains("-listen 127.0.0.1:18007"), j2);
        System.out.println(passed + "/" + (passed + failed) + " passed");
        if (failed > 0) System.exit(1);
    }
}
