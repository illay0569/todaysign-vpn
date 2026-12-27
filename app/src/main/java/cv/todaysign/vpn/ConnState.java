package cv.todaysign.vpn;

/**
 * Per-mode connection state (v1.6 bug fix).
 *
 * The viewed mode (what the user is looking at) and the active mode (what is
 * actually connected/connecting) are tracked separately. Switching the viewed
 * mode NEVER starts or stops a connection; only an explicit Connect press
 * does, and connecting a different mode stops the current one first (only one
 * tunnel at a time).
 */
public final class ConnState {
    public static final String V2RAY = "v2ray";
    public static final String DNS_FULL = "dns-full";
    public static final String DNS_PROXY = "dns-proxy";

    public static final String ACTION_STOP = "stop";       // viewed mode is running
    public static final String ACTION_CANCEL = "cancel";   // viewed mode is connecting
    public static final String ACTION_CONNECT = "connect"; // nothing active
    public static final String ACTION_SWITCH = "switch";   // other mode active: stop it, then connect viewed

    private ConnState() {}

    /** Mode the user is currently viewing. */
    public static String viewedMode(boolean dnsMode, boolean proxyOnly) {
        if (!dnsMode) return V2RAY;
        return proxyOnly ? DNS_PROXY : DNS_FULL;
    }

    /**
     * Mode that is actually running, or null. VpnSvc.currentMode is "v2ray" or
     * "dns" (full tunnel); ProxySvc running means DNS proxy-only.
     */
    public static String runningMode(boolean vpnRunning, String vpnMode, boolean proxyRunning) {
        if (proxyRunning) return DNS_PROXY;
        if (vpnRunning) return "dns".equals(vpnMode) ? DNS_FULL : V2RAY;
        return null;
    }

    /** What pressing the main button in the viewed mode should do. */
    public static String buttonAction(String viewed, String running, String connecting) {
        if (viewed != null && viewed.equals(running)) return ACTION_STOP;
        if (viewed != null && viewed.equals(connecting)) return ACTION_CANCEL;
        if (running != null || connecting != null) return ACTION_SWITCH;
        return ACTION_CONNECT;
    }

    public static boolean isViewedRunning(String viewed, String running) {
        return viewed != null && viewed.equals(running);
    }

    public static boolean isViewedConnecting(String viewed, String connecting) {
        return viewed != null && viewed.equals(connecting);
    }

    /** Human label for a mode, for status text like "V2Ray is still connected". */
    public static String label(String mode) {
        if (DNS_FULL.equals(mode)) return "DNS Tunnel";
        if (DNS_PROXY.equals(mode)) return "DNS Proxy";
        if (V2RAY.equals(mode)) return "V2Ray";
        return "";
    }
}
