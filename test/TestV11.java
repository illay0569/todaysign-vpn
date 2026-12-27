import cv.todaysign.vpn.GlobeView;
import cv.todaysign.vpn.Store;

public class TestV11 {
    static int passed = 0, failed = 0;
    static void check(String name, boolean ok, String detail) {
        if (ok) { passed++; System.out.println("PASS " + name); }
        else { failed++; System.out.println("FAIL " + name + " :: " + detail); }
    }

    public static void main(String[] args) {
        // --- v1 -> v1.1 migration ---
        String servers = "[{\"name\":\"DE 1\",\"source\":\"subscription\"},"
                + "{\"name\":\"Mine\",\"source\":\"manual\"},"
                + "{\"name\":\"NL 1\",\"source\":\"subscription\"}]";
        String[] m = Store.migrateV1Json(servers, "https://panel.example.com/sub/abc",
                1000, 250, 1893456000L, "sub_test1234");
        check("migration-sub-created", m[0].contains("\"id\":\"sub_test1234\"")
                && m[0].contains("\"name\":\"panel.example.com\"")
                && m[0].contains("https://panel.example.com/sub/abc")
                && m[0].contains("\"total\":1000"), m[0]);
        check("migration-servers-retagged", m[1].contains("\"source\":\"sub_test1234\"")
                && !m[1].contains("\"source\":\"subscription\"")
                && m[1].contains("\"source\":\"manual\""), m[1]);
        String[] empty = Store.migrateV1Json("[]", "", 0, 0, 0, "sub_x");
        check("migration-empty", empty[0].equals("[]"), empty[0]);
        String[] orphan = Store.migrateV1Json(
                "[{\"name\":\"A\",\"source\":\"subscription\"}]", "", 0, 0, 0, "sub_y");
        check("migration-orphan-servers", orphan[0].contains("\"name\":\"Subscription\"")
                && orphan[1].contains("sub_y"), orphan[0] + " " + orphan[1]);

        // --- globe location detection ---
        GlobeView.Loc loc = GlobeView.detect("🇩🇪 Germany Frankfurt 01");
        check("loc-flag-de", loc != null && loc.label.contains("Germany"), String.valueOf(loc));
        loc = GlobeView.detect("🇺🇸 New York Premium");
        check("loc-flag-us-city", loc != null && loc.label.contains("New York"),
                loc == null ? "null" : loc.label);
        loc = GlobeView.detect("Netherlands - Amsterdam | Reality");
        check("loc-keyword-nl", loc != null && loc.label.contains("Amsterdam"),
                loc == null ? "null" : loc.label);
        loc = GlobeView.detect("[TR] Istanbul-2");
        check("loc-code-tr", loc != null && loc.label.contains("Istanbul"),
                loc == null ? "null" : loc.label);
        loc = GlobeView.detect("Dubai VIP");
        check("loc-dubai", loc != null && loc.label.contains("Dubai"),
                loc == null ? "null" : loc.label);
        loc = GlobeView.detect("My Fast Server 01");
        check("loc-unknown", loc == null, loc == null ? "" : loc.label);
        loc = GlobeView.detect("🇫🇮 Helsinki");
        check("loc-flag-fi", loc != null && loc.label.contains("Finland"),
                loc == null ? "null" : loc.label);

        System.out.println(passed + " passed, " + failed + " failed");
        if (failed > 0) System.exit(1);
    }
}
