import cv.todaysign.vpn.ConnState;

public class TestV16 {
    static int passed = 0, failed = 0;
    static void check(String name, boolean ok, String detail) {
        if (ok) { passed++; System.out.println("PASS " + name); }
        else { failed++; System.out.println("FAIL " + name + " :: " + detail); }
    }
    public static void main(String[] args) {
        // Viewed mode mapping
        check("viewed-v2ray", ConnState.V2RAY.equals(ConnState.viewedMode(false, false)), "");
        check("viewed-dns-full", ConnState.DNS_FULL.equals(ConnState.viewedMode(true, false)), "");
        check("viewed-dns-proxy", ConnState.DNS_PROXY.equals(ConnState.viewedMode(true, true)), "");

        // Running mode mapping from service statics
        check("running-none", ConnState.runningMode(false, "v2ray", false) == null, "");
        check("running-v2ray", ConnState.V2RAY.equals(ConnState.runningMode(true, "v2ray", false)), "");
        check("running-dns-full", ConnState.DNS_FULL.equals(ConnState.runningMode(true, "dns", false)), "");
        check("running-dns-proxy", ConnState.DNS_PROXY.equals(ConnState.runningMode(false, "dns", true)), "");

        // THE BUG: V2Ray connected, user switches view to DNS.
        // DNS must NOT appear connected; button must offer explicit connect (switch).
        String running = ConnState.runningMode(true, "v2ray", false);
        String viewedDns = ConnState.viewedMode(true, false);
        check("bug-dns-not-connected", !ConnState.isViewedRunning(viewedDns, running),
                "viewed=" + viewedDns + " running=" + running);
        check("bug-dns-button-switch",
                ConnState.ACTION_SWITCH.equals(ConnState.buttonAction(viewedDns, running, null)), "");
        check("bug-v2ray-still-running", ConnState.isViewedRunning(ConnState.V2RAY, running), "");
        check("bug-v2ray-button-stop",
                ConnState.ACTION_STOP.equals(ConnState.buttonAction(ConnState.V2RAY, running, null)), "");

        // Reverse: DNS full connected, view V2Ray.
        String dnsRunning = ConnState.runningMode(true, "dns", false);
        check("reverse-v2ray-not-connected", !ConnState.isViewedRunning(ConnState.V2RAY, dnsRunning), "");
        check("reverse-button-switch",
                ConnState.ACTION_SWITCH.equals(ConnState.buttonAction(ConnState.V2RAY, dnsRunning, null)), "");

        // Sub-mode: DNS proxy running, view Full Tunnel (and vice versa).
        String proxyRunning = ConnState.runningMode(false, "dns", true);
        check("submode-full-not-connected",
                !ConnState.isViewedRunning(ConnState.DNS_FULL, proxyRunning), "");
        check("submode-button-switch",
                ConnState.ACTION_SWITCH.equals(ConnState.buttonAction(ConnState.DNS_FULL, proxyRunning, null)), "");
        check("submode-proxy-stop",
                ConnState.ACTION_STOP.equals(ConnState.buttonAction(ConnState.DNS_PROXY, proxyRunning, null)), "");

        // Connecting state is per-mode too.
        check("connecting-viewed-cancel",
                ConnState.ACTION_CANCEL.equals(ConnState.buttonAction(
                        ConnState.V2RAY, null, ConnState.V2RAY)), "");
        check("connecting-other-not-cancel",
                ConnState.ACTION_SWITCH.equals(ConnState.buttonAction(
                        ConnState.DNS_FULL, null, ConnState.V2RAY)), "");
        check("connecting-other-not-running",
                !ConnState.isViewedConnecting(ConnState.DNS_FULL, ConnState.V2RAY), "");

        // Nothing active: plain connect in any viewed mode.
        check("idle-connect-v2ray",
                ConnState.ACTION_CONNECT.equals(ConnState.buttonAction(ConnState.V2RAY, null, null)), "");
        check("idle-connect-dns",
                ConnState.ACTION_CONNECT.equals(ConnState.buttonAction(ConnState.DNS_PROXY, null, null)), "");

        System.out.println("RESULT " + passed + "/" + (passed + failed));
        if (failed > 0) System.exit(1);
    }
}
