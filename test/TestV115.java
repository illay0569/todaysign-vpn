import cv.todaysign.vpn.ExitIp;
import cv.todaysign.vpn.LocationLogic;

public class TestV115 {
    static int passed = 0, failed = 0;
    static void check(String name, boolean ok, String detail) {
        if (ok) { passed++; System.out.println("PASS " + name); }
        else { failed++; System.out.println("FAIL " + name + " :: " + detail); }
    }
    public static void main(String[] args) {
        ExitIp.Info iran = ExitIp.parse("{\"ip\":\"203.0.113.9\",\"city\":\"Tehran\","
                + "\"country\":\"IR\",\"loc\":\"35.6892,51.3890\"}");
        ExitIp.Info exitUs = ExitIp.parse("{\"status\":\"success\",\"country\":\"United States\","
                + "\"countryCode\":\"US\",\"city\":\"Columbus\",\"lat\":39.9612,"
                + "\"lon\":-82.9988,\"query\":\"198.51.100.7\"}");

        // Disconnected -> real location (Iran), never config-name guess.
        LocationLogic.Display d = LocationLogic.decide(false, exitUs, iran);
        check("disconnected-real", d.source == LocationLogic.Source.REAL
                && "Tehran, Iran".equals(LocationLogic.title(d.info))
                || d.info == iran, LocationLogic.title(d.info));
        check("disconnected-real-info", d.info == iran, "");

        // Connected + exit scanned -> exit location.
        d = LocationLogic.decide(true, exitUs, iran);
        check("connected-exit", d.source == LocationLogic.Source.EXIT
                && d.info == exitUs
                && "Columbus, United States".equals(LocationLogic.title(d.info)),
                LocationLogic.title(d.info));

        // Connected but exit not scanned yet -> keep real, no guessing.
        d = LocationLogic.decide(true, null, iran);
        check("connecting-keeps-real", d.source == LocationLogic.Source.REAL
                && d.info == iran, "");

        // Disconnect returns to real.
        d = LocationLogic.decide(false, null, iran);
        check("disconnect-back-real", d.source == LocationLogic.Source.REAL
                && d.info == iran, "");

        // No real info yet (offline first run) -> Iran default.
        d = LocationLogic.decide(false, null, null);
        check("default-iran", d.source == LocationLogic.Source.DEFAULT
                && "Tehran, Iran".equals(LocationLogic.title(d.info))
                && Math.abs(d.info.lat - 35.69) < 0.01, LocationLogic.title(d.info));

        // Real lookup gating: never while tunnel up, cache throttle, force.
        long now = 1_000_000_000L;
        check("lookup-blocked-running",
                !LocationLogic.shouldLookupReal(true, false, 0, now, true), "");
        check("lookup-blocked-inflight",
                !LocationLogic.shouldLookupReal(false, true, 0, now, true), "");
        check("lookup-first",
                LocationLogic.shouldLookupReal(false, false, 0, now, false), "");
        check("lookup-cache",
                !LocationLogic.shouldLookupReal(false, false, now - 60_000, now, false), "");
        check("lookup-cache-expired",
                LocationLogic.shouldLookupReal(false, false,
                        now - LocationLogic.REAL_CACHE_MS - 1, now, false), "");
        check("lookup-force-disconnect",
                LocationLogic.shouldLookupReal(false, false, now - 60_000, now, true), "");

        // ipapi.co format (direct HTTPS fallback) parses.
        ExitIp.Info co = ExitIp.parse("{\"ip\":\"203.0.113.9\",\"city\":\"Tehran\","
                + "\"country_name\":\"Iran\",\"country_code\":\"IR\","
                + "\"latitude\":35.6892,\"longitude\":51.389}");
        check("ipapico-parse", co != null && co.hasLocation
                && "Iran".equals(co.country) && "IR".equals(co.countryCode)
                && "Tehran, Iran".equals(LocationLogic.title(co)),
                co == null ? "null" : LocationLogic.title(co));

        System.out.println("RESULT " + passed + "/" + (passed + failed));
        if (failed > 0) System.exit(1);
    }
}
