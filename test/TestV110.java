import cv.todaysign.vpn.GlobeView;
import java.lang.reflect.Method;

public class TestV110 {
    static int passed = 0, failed = 0;
    static void check(String name, boolean ok, String detail) {
        if (ok) { passed++; System.out.println("PASS " + name); }
        else { failed++; System.out.println("FAIL " + name + " :: " + detail); }
    }
    public static void main(String[] args) throws Exception {
        Method atan2 = GlobeView.class.getDeclaredMethod("fastAtan2", float.class, float.class);
        atan2.setAccessible(true);
        Method asin = GlobeView.class.getDeclaredMethod("fastAsin", float.class);
        asin.setAccessible(true);
        double maxAtan = 0, maxAsin = 0;
        for (double y = -1; y <= 1; y += 0.005)
            for (double x = -1; x <= 1; x += 0.005) {
                if (x == 0 && y == 0) continue;
                float f = (Float) atan2.invoke(null, (float) y, (float) x);
                maxAtan = Math.max(maxAtan, Math.abs(f - Math.atan2(y, x)));
            }
        for (double x = -1; x <= 1; x += 0.001) {
            float f = (Float) asin.invoke(null, (float) x);
            maxAsin = Math.max(maxAsin, Math.abs(f - Math.asin(x)));
        }
        System.out.printf("fastAtan2 max err %.6f rad, fastAsin max err %.6f rad%n", maxAtan, maxAsin);
        check("fastAtan2-accurate", maxAtan < 0.001, "" + maxAtan);
        check("fastAsin-accurate", maxAsin < 0.001, "" + maxAsin);
        check("detect-still-works", GlobeView.detect("🇩🇪 Frankfurt") != null
                && GlobeView.detect("🇩🇪 Frankfurt").label.contains("Germany"), "");
        System.out.println(passed + " passed, " + failed + " failed");
        if (failed > 0) System.exit(1);
    }
}
