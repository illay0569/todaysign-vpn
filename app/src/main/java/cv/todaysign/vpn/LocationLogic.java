package cv.todaysign.vpn;

/**
 * Which location Home shows (v1.15, Ehsan's request):
 *  - disconnected / connecting: the device's REAL public-IP location
 *    (detected directly, no tunnel) — for him that is Iran;
 *  - connected with a detected exit IP: the EXIT location (through tunnel);
 *  - connected but exit not detected yet: keep showing the real location
 *    until the exit scan lands (never guess from the config name).
 * Config/server names never determine the Home location or globe position.
 * If the real-IP lookup has never succeeded (offline first run), fall back
 * to Tehran, Iran as the default home until a lookup succeeds.
 */
public final class LocationLogic {

    public enum Source { REAL, EXIT, DEFAULT }

    public static final class Display {
        public final ExitIp.Info info;
        public final Source source;
        Display(ExitIp.Info info, Source source) {
            this.info = info; this.source = source;
        }
    }

    /** Default home before any successful real-IP lookup: Tehran, Iran. */
    public static final ExitIp.Info DEFAULT_HOME = new ExitIp.Info(
            "", "Iran", "IR", "Tehran", 35.69, 51.39, true);

    /** Real-IP cache lifetime; refreshed on open/disconnect when older. */
    public static final long REAL_CACHE_MS = 10 * 60 * 1000L;

    private LocationLogic() {}

    /**
     * @param viewedRunning viewed mode is the connected one
     * @param exit          exit-IP info for the viewed mode (or null)
     * @param real          real public-IP info (or null if never detected)
     */
    public static Display decide(boolean viewedRunning, ExitIp.Info exit,
                                 ExitIp.Info real) {
        if (viewedRunning && exit != null && exit.hasLocation)
            return new Display(exit, Source.EXIT);
        if (real != null && real.hasLocation)
            return new Display(real, Source.REAL);
        return new Display(DEFAULT_HOME, Source.DEFAULT);
    }

    /**
     * Real-IP lookup runs only when NO tunnel is up (a direct request would
     * otherwise exit through the VPN and report the exit, not the real IP),
     * and is throttled by the cache unless forced (disconnect).
     */
    public static boolean shouldLookupReal(boolean anyRunning, boolean lookupRunning,
                                           long lastLookupAt, long now, boolean force) {
        if (anyRunning || lookupRunning) return false;
        if (force) return now - lastLookupAt >= 5000;
        return now - lastLookupAt >= REAL_CACHE_MS;
    }

    /** "Tehran, Iran" style title; falls back to the flag label. */
    public static String title(ExitIp.Info info) {
        if (info == null) return "";
        if (info.city != null && !info.city.isEmpty()
                && info.country != null && !info.country.isEmpty())
            return info.city + ", " + info.country;
        return info.label();
    }
}
