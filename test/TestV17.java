import cv.todaysign.vpn.ExitIp;

public class TestV17 {
    static int passed = 0, failed = 0;
    static void check(String name, boolean ok, String detail) {
        if (ok) { passed++; System.out.println("PASS " + name); }
        else { failed++; System.out.println("FAIL " + name + " :: " + detail); }
    }
    public static void main(String[] args) {
        // ip-api.com format
        ExitIp.Info a = ExitIp.parse("{\"status\":\"success\",\"country\":\"Germany\","
                + "\"countryCode\":\"DE\",\"city\":\"Frankfurt am Main\","
                + "\"lat\":50.1109,\"lon\":8.6821,\"query\":\"203.0.113.7\"}");
        check("ipapi-notnull", a != null, "");
        check("ipapi-ip", a != null && "203.0.113.7".equals(a.ip), a == null ? "" : a.ip);
        check("ipapi-country", a != null && "Germany".equals(a.country)
                && "DE".equals(a.countryCode), a == null ? "" : a.country + "/" + a.countryCode);
        check("ipapi-loc", a != null && a.hasLocation
                && Math.abs(a.lat - 50.1109) < 0.001 && Math.abs(a.lon - 8.6821) < 0.001, "");
        check("ipapi-label", a != null && a.label().contains("Germany")
                && a.label().contains("Frankfurt"), a == null ? "" : a.label());
        check("ipapi-flag", a != null && a.label().startsWith(ExitIp.flagEmoji("DE")),
                a == null ? "" : a.label());

        // ipinfo.io format (country is a code, loc is "lat,lon")
        ExitIp.Info b = ExitIp.parse("{\"ip\":\"198.51.100.23\",\"city\":\"Amsterdam\","
                + "\"region\":\"North Holland\",\"country\":\"NL\","
                + "\"loc\":\"52.3740,4.8897\",\"org\":\"AS123 Example\"}");
        check("ipinfo-ip", b != null && "198.51.100.23".equals(b.ip), "");
        check("ipinfo-code", b != null && "NL".equals(b.countryCode)
                && b.country.isEmpty(), b == null ? "" : b.country + "/" + b.countryCode);
        check("ipinfo-loc", b != null && b.hasLocation
                && Math.abs(b.lat - 52.374) < 0.001 && Math.abs(b.lon - 4.8897) < 0.001, "");
        check("ipinfo-label", b != null && b.label().contains("Amsterdam"), b == null ? "" : b.label());

        // Failures / garbage must not produce a fake location.
        check("fail-status", ExitIp.parse("{\"status\":\"fail\",\"message\":\"reserved range\"}") == null, "");
        check("garbage", ExitIp.parse("not json") == null && ExitIp.parse(null) == null
                && ExitIp.parse("{}") == null, "");
        ExitIp.Info c = ExitIp.parse("{\"query\":\"192.0.2.1\"}");
        check("ip-only", c != null && !c.hasLocation && "192.0.2.1".equals(c.ip), "");
        check("flag-invalid", ExitIp.flagEmoji("").isEmpty()
                && ExitIp.flagEmoji("D1").isEmpty() && ExitIp.flagEmoji(null).isEmpty(), "");
        check("flag-de", ExitIp.flagEmoji("de").equals(ExitIp.flagEmoji("DE"))
                && ExitIp.flagEmoji("DE").codePoints().count() == 2, "");

        System.out.println("RESULT " + passed + "/" + (passed + failed));
        if (failed > 0) System.exit(1);
    }
}
