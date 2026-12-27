package cv.todaysign.vpn;

import android.app.Activity;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.drawable.Drawable;
import android.net.Uri;
import android.widget.ImageView;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.VpnService;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.net.URL;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.Date;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Today Sign VPN v1.9 UI (approved design #2): photorealistic Earth cropped
 * across the top of Home, off-white bottom sheet, clean light tabs.
 * Tabs: Home / Servers / Subs / Settings.
 */
public class MainActivity extends Activity {
    // v1.9 design palette: off-white paper, ink, quiet grey, black accents.
    private static final int BG = Color.parseColor("#F5F2EC");
    private static final int CARD = Color.parseColor("#FFFFFF");
    private static final int CARD_SOFT = Color.parseColor("#ECE8DF");
    private static final int TEAL = Color.parseColor("#177245"); // success/ping
    private static final int CYAN = Color.parseColor("#3E6B8C");
    private static final int GOLD = Color.parseColor("#14181D"); // black accent
    private static final int TEXT = Color.parseColor("#14181D");
    private static final int MUTED = Color.parseColor("#6E7278");
    private static final int RED = Color.parseColor("#C0392B");
    private static final int LINE = Color.parseColor("#E1DCD2");
    private static final int REQ_VPN = 1001;
    private static final int REQ_FILE = 1002;

    private Store store;
    private List<LinkParser.Server> servers = new ArrayList<>();
    private List<Store.Subscription> subs = new ArrayList<>();
    private List<DnsTunnel.Profile> profiles = new ArrayList<>();
    private Set<String> expanded = new HashSet<>();
    private boolean expandedLoaded = false;

    private final View[] pages = new View[4];
    private final TextView[] tabIcons = new TextView[4];
    private final TextView[] tabLabels = new TextView[4];
    private final View[] tabIndicators = new View[4];
    private int currentTab = 0;

    // Home
    private GlobeView globe;
    private TextView statusPill, locationText, locationSub, connectBtn, exitIpText;
    // Exit IP (v1.7): detected through the tunnel after connecting.
    private ExitIp.Info exitInfo;
    private String exitForMode;
    private boolean exitLookupRunning = false;
    private long exitLookupAt = 0;
    private int exitSeq = 0;
    // Real IP (v1.15): detected directly while disconnected; Home shows
    // this location (Iran for Ehsan) until the tunnel exit scan lands.
    private ExitIp.Info realInfo;
    private boolean realLookupRunning = false;
    private long realLookupAt = 0;
    private String lastSelectionKey = "";
    private TextView dlText, ulText, timeText, totalText;
    private String locationBase = "";
    private LinearLayout modeSeg, runModeSeg, proxyCard;
    private TextView proxyAddrText, serversTitle;
    // Servers
    private LinearLayout serverList;
    private TextView pingAllBtn, fastestBtn;
    private boolean pingAllRunning = false;
    // Subs
    private LinearLayout subList;
    // Settings
    private TextView autoUpdateToggle, sortToggle;

    private final Handler handler = new Handler(Looper.getMainLooper());
    // Mode currently connecting ("v2ray"/"dns-full"/"dns-proxy") or null.
    // Tracked per mode so the viewed mode never inherits another mode's state.
    private String connectingMode = null;
    private String pendingStartMode = null;

    private int dp(float v) { return (int) (v * getResources().getDisplayMetrics().density + 0.5f); }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        // Dark status bar over the globe, paper navigation bar (v1.9 design).
        getWindow().setStatusBarColor(Color.parseColor("#050B1C"));
        getWindow().setNavigationBarColor(BG);
        store = new Store(this);
        servers = store.loadServers();
        subs = store.loadSubscriptions();
        profiles = store.loadProfiles();
        Set<String> saved = store.expandedGroups();
        if (saved != null) { expanded = saved; expandedLoaded = true; }
        loadRealCache();
        buildUi();
        refreshModeUi();
        refreshAll();
        maybeLookupRealIp(false);
        handler.post(ticker);
        if (store.autoUpdateSubs() && !subs.isEmpty()) updateAllSubscriptions(true);
        handleQsIntent(getIntent());
        handleShortcutIntent(getIntent());
    }

    @Override protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        handleQsIntent(intent);
        handleShortcutIntent(intent);
    }

    /** Launcher long-press shortcuts (v1.8): toggle / dns / servers. */
    private void handleShortcutIntent(Intent intent) {
        if (intent == null) return;
        String action = intent.getStringExtra("shortcut_action");
        if (action == null) return;
        intent.removeExtra("shortcut_action");
        if ("servers".equals(action)) {
            showTab(1);
        } else if ("dns".equals(action)) {
            // Open in DNS Tunnel mode; never auto-connect (v1.6 rule).
            store.setConnectMode("dns");
            refreshModeUi(); refreshServers(); refreshHome();
            showTab(0);
        } else if ("toggle".equals(action)) {
            showTab(0);
            if (runningMode() != null || connectingMode != null
                    || ConnToggle.connectingMode() != null) {
                pendingStartMode = null;
                stopAnyConnection();
                toast("Disconnecting…");
                return;
            }
            // Connect with the last used mode, like the QS tile / widget.
            String mode = ConnToggle.lastMode(store);
            if (ConnState.DNS_FULL.equals(mode) || ConnState.DNS_PROXY.equals(mode)) {
                store.setConnectMode("dns");
                store.setStr("dns_run_mode",
                        ConnState.DNS_PROXY.equals(mode) ? "proxy" : "full");
            } else {
                store.setConnectMode("v2ray");
            }
            refreshModeUi(); refreshServers(); refreshHome();
            handler.postDelayed(this::toggleConnection, 400);
        }
    }

    /** Quick Settings tile asked us to connect (VPN permission was missing). */
    private void handleQsIntent(Intent intent) {
        if (intent == null || !intent.getBooleanExtra("qs_connect", false)) return;
        String mode = intent.getStringExtra("qs_mode");
        if (ConnState.DNS_FULL.equals(mode) || ConnState.DNS_PROXY.equals(mode)) {
            store.setConnectMode("dns");
            store.setStr("dns_run_mode", ConnState.DNS_PROXY.equals(mode) ? "proxy" : "full");
        } else {
            store.setConnectMode("v2ray");
        }
        refreshModeUi(); refreshServers(); refreshHome();
        if (runningMode() == null && connectingMode == null)
            handler.postDelayed(this::toggleConnection, 400);
    }

    @Override protected void onDestroy() { handler.removeCallbacks(ticker); super.onDestroy(); }

    // ---------- small UI helpers ----------
    private GradientDrawable rounded(int color, float radius) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(dp(radius));
        g.setStroke(dp(1), LINE);
        return g;
    }

    /** Off-white paper background (v1.9 design). */
    private GradientDrawable bgGradient() {
        GradientDrawable g = new GradientDrawable();
        g.setColor(BG);
        return g;
    }

    private GradientDrawable pill(int color) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(dp(99));
        return g;
    }

    private TextView text(String s, float size, int color, boolean bold) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(size);
        t.setTextColor(color);
        if (bold) t.setTypeface(Typeface.DEFAULT_BOLD);
        return t;
    }

    private LinearLayout.LayoutParams weighted() {
        return new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1);
    }

    private LinearLayout.LayoutParams matchWrap(int topMargin) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(topMargin);
        return lp;
    }

    private LinearLayout vbox() {
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(LinearLayout.VERTICAL);
        return l;
    }

    private LinearLayout hbox() {
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(LinearLayout.HORIZONTAL);
        l.setGravity(Gravity.CENTER_VERTICAL);
        return l;
    }

    private ScrollView page(LinearLayout content) {
        ScrollView s = new ScrollView(this);
        s.setBackgroundColor(Color.TRANSPARENT);
        s.setFillViewport(true);
        s.addView(content);
        return s;
    }

    /** Black pill (Ping All) or white outlined pill button. */
    private TextView pillButton(String label, boolean gold) {
        TextView b = text(label, 12, gold ? Color.WHITE : TEXT, true);
        b.setGravity(Gravity.CENTER);
        b.setPadding(dp(14), dp(8), dp(14), dp(8));
        GradientDrawable g = pill(gold ? TEXT : CARD);
        if (!gold) g.setStroke(dp(1), LINE);
        b.setBackground(g);
        return b;
    }

    private TextView actionButton(String label, boolean primary) {
        TextView b = text(label, 14, primary ? Color.WHITE : TEXT, true);
        b.setGravity(Gravity.CENTER);
        b.setPadding(dp(8), dp(14), dp(8), dp(14));
        if (primary) {
            GradientDrawable g = new GradientDrawable();
            g.setColor(TEXT);
            g.setCornerRadius(dp(14));
            b.setBackground(g);
        } else {
            b.setBackground(rounded(CARD, 14));
        }
        return b;
    }

    // ---------- layout ----------
    private void buildUi() {
        LinearLayout root = vbox();
        root.setBackground(bgGradient());

        FrameLayout content = new FrameLayout(this);
        pages[0] = buildHome(); // full-bleed globe + sheet, no scroll
        pages[1] = page(buildServers());
        pages[2] = page(buildSubs());
        pages[3] = page(buildSettings());
        for (View p : pages) content.addView(p, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        root.addView(content, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));
        View divider = new View(this);
        divider.setBackgroundColor(LINE);
        root.addView(divider, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(1)));
        root.addView(buildTabBar(), new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        setContentView(root);
        showTab(0);
    }

    private View buildTabBar() {
        LinearLayout bar = hbox();
        bar.setBackgroundColor(BG);
        bar.setPadding(dp(6), dp(4), dp(6), dp(10));
        String[] icons = {"⌂", "▦", "◈", "⚙"};
        String[] labels = {"Home", "Servers", "Subs", "Settings"};
        for (int i = 0; i < 4; i++) {
            final int idx = i;
            LinearLayout tab = vbox();
            tab.setGravity(Gravity.CENTER);
            View indicator = new View(this);
            indicator.setBackgroundColor(TEXT);
            LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(dp(26), dp(3));
            ilp.bottomMargin = dp(5);
            tab.addView(indicator, ilp);
            tabIndicators[i] = indicator;
            tabIcons[i] = text(icons[i], 20, MUTED, false);
            tabIcons[i].setGravity(Gravity.CENTER);
            tabLabels[i] = text(labels[i], 11, MUTED, false);
            tabLabels[i].setGravity(Gravity.CENTER);
            tab.addView(tabIcons[i]);
            tab.addView(tabLabels[i]);
            tab.setPadding(0, dp(2), 0, dp(2));
            tab.setOnClickListener(v -> showTab(idx));
            bar.addView(tab, weighted());
        }
        return bar;
    }

    private void showTab(int idx) {
        currentTab = idx;
        for (int i = 0; i < 4; i++) {
            pages[i].setVisibility(i == idx ? View.VISIBLE : View.GONE);
            int c = i == idx ? TEXT : MUTED;
            tabIndicators[i].setVisibility(i == idx ? View.VISIBLE : View.INVISIBLE);
            tabIcons[i].setTextColor(c);
            tabLabels[i].setTextColor(c);
            tabLabels[i].setTypeface(i == idx ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT);
        }
    }

    private LinearLayout buildHome() {
        LinearLayout home = vbox();
        home.setBackgroundColor(Color.parseColor("#050B1C"));

        // --- Globe header (top ~62%): cropped photorealistic Earth ---
        FrameLayout globeFrame = new FrameLayout(this);
        globe = new GlobeView(this);
        globeFrame.addView(globe, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT));

        LinearLayout overlay = vbox();
        overlay.setPadding(dp(22), dp(34), dp(22), dp(10));
        LinearLayout top = hbox();
        TextView brand = text("Today Sign\nVPN", 29, Color.WHITE, true);
        brand.setLineSpacing(0, 1.05f);
        top.addView(brand, weighted());
        TextView gear = text("⚙", 17, Color.WHITE, false);
        gear.setGravity(Gravity.CENTER);
        GradientDrawable gearBg = new GradientDrawable();
        gearBg.setShape(GradientDrawable.OVAL);
        gearBg.setColor(Color.argb(28, 255, 255, 255));
        gearBg.setStroke(dp(1), Color.argb(140, 255, 255, 255));
        gear.setBackground(gearBg);
        gear.setOnClickListener(v -> showTab(3));
        top.addView(gear, new LinearLayout.LayoutParams(dp(44), dp(44)));
        overlay.addView(top);

        modeSeg = hbox();
        LinearLayout.LayoutParams segLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        segLp.topMargin = dp(20);
        segLp.gravity = Gravity.CENTER_HORIZONTAL;
        overlay.addView(modeSeg, segLp);
        runModeSeg = hbox();
        LinearLayout.LayoutParams runLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        runLp.topMargin = dp(10);
        runLp.gravity = Gravity.CENTER_HORIZONTAL;
        overlay.addView(runModeSeg, runLp);
        globeFrame.addView(overlay, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP));
        home.addView(globeFrame, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));

        // --- Off-white bottom sheet ---
        LinearLayout sheet = vbox();
        GradientDrawable sheetBg = new GradientDrawable();
        sheetBg.setColor(BG);
        float rad = dp(28);
        sheetBg.setCornerRadii(new float[]{rad, rad, rad, rad, 0, 0, 0, 0});
        sheet.setBackground(sheetBg);
        sheet.setPadding(dp(24), dp(22), dp(24), dp(18));
        sheet.setElevation(dp(16));

        statusPill = text("NOT CONNECTED", 11, MUTED, true);
        statusPill.setLetterSpacing(0.22f);
        sheet.addView(statusPill);
        locationText = text("No server selected", 30, TEXT, true);
        sheet.addView(locationText, matchWrap(6));
        exitIpText = text("IP: —", 14, MUTED, false);
        exitIpText.setPadding(0, dp(4), 0, dp(2));
        exitIpText.setOnClickListener(v -> {
            ExitIp.Info shown = viewedMode().equals(runningMode()) ? exitInfo : realInfo;
            if (shown != null && shown.ip != null && !shown.ip.isEmpty()) {
                ClipboardManager cm = (ClipboardManager)
                        getSystemService(Context.CLIPBOARD_SERVICE);
                cm.setPrimaryClip(ClipData.newPlainText("ip", shown.ip));
                toast("IP copied: " + shown.ip);
            }
        });
        exitIpText.setOnLongClickListener(v -> {
            if (viewedMode().equals(runningMode())) {
                exitInfo = null; exitLookupAt = 0;
                maybeLookupExitIp(viewedMode());
                toast("Refreshing exit IP…");
            } else {
                maybeLookupRealIp(true);
                toast("Refreshing your location…");
            }
            return true;
        });
        sheet.addView(exitIpText);
        locationSub = text("Add a config or subscription in the tabs below", 12, MUTED, false);
        sheet.addView(locationSub, matchWrap(2));

        proxyCard = vbox();
        proxyCard.setPadding(dp(16), dp(14), dp(16), dp(14));
        proxyCard.setBackground(rounded(CARD, 16));
        proxyCard.addView(text("Proxy address for Telegram & other apps", 12, TEXT, true));
        proxyAddrText = text("", 14, TEXT, true);
        proxyCard.addView(proxyAddrText, matchWrap(6));
        TextView copyProxy = pillButton("Copy SOCKS5 address", true);
        copyProxy.setOnClickListener(v -> {
            ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
            cm.setPrimaryClip(ClipData.newPlainText("socks5",
                    "127.0.0.1:" + DnsTunnel.TUNNEL_SOCKS_PORT));
            toast("SOCKS5 address copied: 127.0.0.1:" + DnsTunnel.TUNNEL_SOCKS_PORT);
        });
        proxyCard.addView(copyProxy, matchWrap(10));
        sheet.addView(proxyCard, matchWrap(14));

        // Stats row with dividers: Down / Up / Time.
        LinearLayout stats = hbox();
        stats.addView(statColumn("Down", 0), weighted());
        stats.addView(statDivider());
        LinearLayout.LayoutParams upLp = weighted();
        upLp.leftMargin = dp(18);
        stats.addView(statColumn("Up", 1), upLp);
        stats.addView(statDivider());
        LinearLayout.LayoutParams timeLp = weighted();
        timeLp.leftMargin = dp(18);
        stats.addView(statColumn("Time", 2), timeLp);
        sheet.addView(stats, matchWrap(20));

        connectBtn = text("▶  Connect", 16, Color.WHITE, true);
        connectBtn.setGravity(Gravity.CENTER);
        connectBtn.setPadding(dp(8), dp(17), dp(8), dp(17));
        GradientDrawable cg = new GradientDrawable();
        cg.setColor(TEXT);
        cg.setCornerRadius(dp(16));
        connectBtn.setBackground(cg);
        connectBtn.setOnClickListener(v -> toggleConnection());
        sheet.addView(connectBtn, matchWrap(20));

        totalText = text("Session  ↓ 0 B · ↑ 0 B", 11, MUTED, false);
        totalText.setGravity(Gravity.CENTER);
        sheet.addView(totalText, matchWrap(12));
        home.addView(sheet, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        return home;
    }

    private View statDivider() {
        View d = new View(this);
        d.setBackgroundColor(LINE);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(1), dp(42));
        lp.leftMargin = dp(18);
        d.setLayoutParams(lp);
        return d;
    }

    /** kind: 0 = download, 1 = upload, 2 = session time. */
    private View statColumn(String label, int kind) {
        LinearLayout col = vbox();
        TextView val = text(kind == 2 ? "00:00:00" : "0.0 Mbps", 18, TEXT, true);
        col.addView(val);
        col.addView(text(label, 12, MUTED, false), matchWrap(3));
        if (kind == 0) dlText = val;
        else if (kind == 1) ulText = val;
        else timeText = val;
        return col;
    }

    private LinearLayout buildServers() {
        LinearLayout page = vbox();
        page.setPadding(dp(18), dp(30), dp(18), dp(24));
        LinearLayout header = hbox();
        serversTitle = text("Servers", 20, TEXT, true);
        header.addView(serversTitle, weighted());
        TextView toolsBtn = pillButton("🔎 Scanner", false);
        toolsBtn.setOnClickListener(v -> showScanner());
        header.addView(toolsBtn);
        fastestBtn = pillButton("★ Fastest", false);
        fastestBtn.setVisibility(View.GONE);
        fastestBtn.setOnClickListener(v -> selectFastest());
        header.addView(fastestBtn);
        pingAllBtn = pillButton("⚡ Ping All", true);
        LinearLayout.LayoutParams pab = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        pab.leftMargin = dp(8);
        pingAllBtn.setOnClickListener(v -> pingAll());
        // Long-press: real delay (through the proxy) for every server.
        pingAllBtn.setOnLongClickListener(v -> { realDelayAll(); return true; });
        header.addView(pingAllBtn, pab);
        page.addView(header);

        serverList = vbox();
        page.addView(serverList, matchWrap(16));

        TextView addBtn = actionButton("+ Add Config", true);
        addBtn.setOnClickListener(v -> {
            if (isDnsMode()) showProfileDialog(null); else showAddConfigDialog();
        });
        page.addView(addBtn, matchWrap(6));
        TextView importBtn = actionButton("Import from File", false);
        importBtn.setOnClickListener(v -> {
            if (isDnsMode()) showImportProfileDialog(); else importFromFile();
        });
        page.addView(importBtn, matchWrap(10));
        TextView hint = text("Tip: long-press a server for share, QR, edit and more.", 11, MUTED, false);
        hint.setGravity(Gravity.CENTER);
        page.addView(hint, matchWrap(10));
        return page;
    }

    private LinearLayout buildSubs() {
        LinearLayout page = vbox();
        page.setPadding(dp(18), dp(30), dp(18), dp(24));
        page.addView(text("Subscriptions", 20, TEXT, true));
        TextView sub = text("Manage all your subscription links in one place.", 12, MUTED, false);
        page.addView(sub, matchWrap(4));

        LinearLayout row = hbox();
        TextView addBtn = actionButton("+ Add Subscription", true);
        addBtn.setTextSize(13);
        addBtn.setOnClickListener(v -> showSubEditDialog(null));
        row.addView(addBtn, weighted());
        TextView updAll = actionButton("Update All", false);
        updAll.setTextSize(13);
        updAll.setOnClickListener(v -> updateAllSubscriptions(false));
        LinearLayout.LayoutParams uap = weighted();
        uap.leftMargin = dp(10);
        row.addView(updAll, uap);
        page.addView(row, matchWrap(16));

        subList = vbox();
        page.addView(subList, matchWrap(14));
        return page;
    }

    private LinearLayout buildSettings() {
        LinearLayout page = vbox();
        page.setPadding(dp(18), dp(30), dp(18), dp(24));
        page.addView(text("Settings", 20, TEXT, true));
        TextView sub = text("Options apply on the next connection.", 12, MUTED, false);
        page.addView(sub, matchWrap(4));

        page.addView(sectionTitle("Tools"));
        actionRow(page, "DNS Resolver & Clean IP Scanner",
                "Find working resolvers and clean IPs, tap to apply", v -> showScanner());
        actionRow(page, "DNS Tunnel profiles",
                profiles.size() + " profile(s) · MasterDNS / CottenDNS / Soar",
                v -> { store.setConnectMode("dns"); refreshModeUi(); refreshServers(); refreshHome(); showTab(1); });

        // Routing
        page.addView(sectionTitle("Routing"));
        choiceRow(page, "Routing mode", "Which traffic goes through the proxy",
                new String[]{"global", "bypass_lan", "bypass_iran", "custom"},
                new String[]{"Global (all via proxy)", "Bypass LAN", "Bypass Iran", "Custom direct rules"},
                store.getStr("routing_mode", "global"),
                v -> store.setStr("routing_mode", v));
        inputRow(page, "Custom direct domains", "One per line, e.g. example.com or geosite:cn",
                store.getStr("custom_direct_domains", ""), true,
                v -> store.setStr("custom_direct_domains", v));
        inputRow(page, "Custom direct IPs", "One per line, e.g. 10.0.0.0/8 or geoip:ir",
                store.getStr("custom_direct_ips", ""), true,
                v -> store.setStr("custom_direct_ips", v));

        // DNS
        page.addView(sectionTitle("DNS"));
        inputRow(page, "Remote DNS", "DNS server used through the proxy",
                store.getStr("remote_dns", "1.1.1.1"), false,
                v -> store.setStr("remote_dns", v.isEmpty() ? "1.1.1.1" : v));
        inputRow(page, "Domestic DNS", "DNS server for direct (bypassed) domains",
                store.getStr("domestic_dns", "8.8.8.8"), false,
                v -> store.setStr("domestic_dns", v.isEmpty() ? "8.8.8.8" : v));
        toggleRow(page, "Sniffing", "Detect destination domain from traffic (http/tls/quic)",
                store.getBool("sniffing", true), v -> store.setBool("sniffing", v));
        toggleRow(page, "FakeDNS", "Answer DNS with fake IPs for faster routing (advanced)",
                store.getBool("fakedns", false), v -> store.setBool("fakedns", v));

        // Local proxy
        page.addView(sectionTitle("Local Proxy"));
        inputRow(page, "SOCKS port", "Local SOCKS5 proxy port",
                String.valueOf(store.getInt("socks_port", 10808)), false,
                v -> store.setInt("socks_port", parsePort(v, 10808)));
        inputRow(page, "HTTP port", "Local HTTP proxy port",
                String.valueOf(store.getInt("http_port", 10809)), false,
                v -> store.setInt("http_port", parsePort(v, 10809)));
        toggleRow(page, "Allow LAN connections", "Share local proxy with other devices on Wi-Fi",
                store.getBool("allow_lan", false), v -> store.setBool("allow_lan", v));

        // Per-app proxy
        page.addView(sectionTitle("Per-App Proxy"));
        choiceRow(page, "Per-app mode", "Choose which apps use the VPN",
                new String[]{"off", "only", "bypass"},
                new String[]{"Off (all apps)", "Only selected apps", "Bypass selected apps"},
                store.perAppMode(), v -> store.setStr("per_app_mode", v));
        actionRow(page, "Select apps", store.perAppPackages().size() + " app(s) selected",
                v -> showAppPicker());

        // Advanced
        page.addView(sectionTitle("Advanced"));
        toggleRow(page, "Mux", "Multiplex connections over one stream (not for Reality/XTLS Vision)",
                store.getBool("mux", false), v -> store.setBool("mux", v));
        inputRow(page, "Mux concurrency", "Number of mux sub-connections",
                String.valueOf(store.getInt("mux_concurrency", 8)), false,
                v -> store.setInt("mux_concurrency", parsePort(v, 8)));
        toggleRow(page, "TLS Fragment", "Fragment TLS ClientHello (anti-filtering, advanced)",
                store.getBool("fragment", false), v -> store.setBool("fragment", v));
        inputRow(page, "Fragment packets", "e.g. tlshello or 1-3",
                store.getStr("fragment_packets", "tlshello"), false,
                v -> store.setStr("fragment_packets", v.isEmpty() ? "tlshello" : v));
        inputRow(page, "Fragment length", "e.g. 100-200",
                store.getStr("fragment_length", "100-200"), false,
                v -> store.setStr("fragment_length", v.isEmpty() ? "100-200" : v));
        inputRow(page, "Fragment interval", "Milliseconds, e.g. 10-20",
                store.getStr("fragment_interval", "10-20"), false,
                v -> store.setStr("fragment_interval", v.isEmpty() ? "10-20" : v));
        choiceRow(page, "Log level", "Core log verbosity",
                new String[]{"none", "error", "warning", "info", "debug"},
                new String[]{"None", "Error", "Warning", "Info", "Debug"},
                store.getStr("log_level", "warning"),
                v -> store.setStr("log_level", v));
        actionRow(page, "View logs", "Recent app and core log lines", v -> showLogs());

        // General
        page.addView(sectionTitle("General"));
        autoUpdateToggle = toggleRow(page, "Auto-update subscriptions",
                "Refresh all subscriptions when the app opens",
                store.autoUpdateSubs(), v -> store.setAutoUpdateSubs(v));
        sortToggle = toggleRow(page, "Sort servers by ping",
                "Fastest servers first inside each group",
                store.sortByPing(), v -> { store.setSortByPing(v); refreshServers(); });
        toggleRow(page, "Start on boot", "Reconnect automatically after phone restart",
                store.startOnBoot(), v -> store.setBool("start_on_boot", v));
        toggleRow(page, "Speed in notification", "Show live ↓/↑ speed in the notification",
                store.speedInNotification(), v -> store.setBool("speed_notification", v));

        LinearLayout info = vbox();
        info.setPadding(dp(16), dp(14), dp(16), dp(14));
        info.setBackground(rounded(CARD, 18));
        info.addView(infoRow("App version", "1.15"));
        info.addView(infoRow("Location", "Real IP when off · exit IP when connected"));
        info.addView(infoRow("DNS tunnel engines", "MasterDNS · CottenDNS · Soar"));
        info.addView(infoRow("Xray core", coreVersion()));
        info.addView(infoRow("Package", "cv.todaysign.vpn"));
        page.addView(info, matchWrap(14));

        TextView about = text("Today Sign VPN\nFast · Secure · Private\n"
                + "DNS tunnel engines: MasterDnsVPN by Amin Mahmoudi (MIT License), "
                + "CottenDNS (MIT License), Lantern Soar (Apache License 2.0).\n"
                + "Earth imagery: NASA Blue Marble (public domain).", 12, MUTED, false);
        about.setGravity(Gravity.CENTER);
        page.addView(about, matchWrap(26));
        return page;
    }

    private String coreVersion() {
        try {
            String v = libv2ray.Libv2ray.checkVersionX();
            return (v == null || v.isEmpty()) ? "Unknown" : v;
        } catch (Throwable t) {
            return "Unknown";
        }
    }

    private interface ToggleListener { void onChange(boolean value); }

    private TextView toggleRow(LinearLayout page, String title, String subtitle,
                               boolean initial, ToggleListener listener) {
        LinearLayout card = hbox();
        card.setPadding(dp(16), dp(14), dp(16), dp(14));
        card.setBackground(rounded(CARD, 18));
        LinearLayout left = vbox();
        left.addView(text(title, 14, TEXT, true));
        left.addView(text(subtitle, 11, MUTED, false));
        card.addView(left, weighted());
        TextView toggle = text(initial ? "● ON" : "○ OFF", 12,
                initial ? Color.WHITE : MUTED, true);
        toggle.setPadding(dp(12), dp(7), dp(12), dp(7));
        toggle.setBackground(pill(initial ? TEXT : CARD_SOFT));
        final boolean[] state = {initial};
        toggle.setOnClickListener(v -> {
            state[0] = !state[0];
            toggle.setText(state[0] ? "● ON" : "○ OFF");
            toggle.setTextColor(state[0] ? Color.WHITE : MUTED);
            toggle.setBackground(pill(state[0] ? TEXT : CARD_SOFT));
            listener.onChange(state[0]);
        });
        card.addView(toggle);
        page.addView(card, matchWrap(14));
        return toggle;
    }

    private View infoRow(String label, String value) {
        LinearLayout row = hbox();
        row.setPadding(0, dp(5), 0, dp(5));
        row.addView(text(label, 13, MUTED, false), weighted());
        row.addView(text(value, 13, TEXT, true));
        return row;
    }

    // ---------- refresh ----------
    private void refreshAll() {
        refreshServers();
        refreshSubs();
        refreshHome();
    }

    private LinkParser.Server selectedServer() {
        if (servers.isEmpty()) return null;
        return servers.get(Math.min(store.selected(), servers.size() - 1));
    }

    private String protocolDetail(LinkParser.Server s) {
        String detail = s.protocol;
        String json = s.outboundJson == null ? "" : s.outboundJson.toLowerCase(Locale.US);
        if (json.contains("reality")) detail += " Reality";
        else if (json.contains("\"tls\"") || json.contains("security\":\"tls")) detail += " TLS";
        return detail;
    }

    private void refreshHome() {
        // v1.15: location comes from IP only, never from the config name.
        // Connected + exit scanned -> exit location; otherwise the real
        // public-IP location (Iran), globe centered there.
        boolean viewedRunning = viewedMode().equals(runningMode());
        ExitIp.Info exit = viewedRunning && viewedMode().equals(exitForMode)
                ? exitInfo : null;
        LocationLogic.Display display =
                LocationLogic.decide(viewedRunning, exit, realInfo);
        ExitIp.Info home = realInfo != null && realInfo.hasLocation
                ? realInfo : LocationLogic.DEFAULT_HOME;
        globe.setHomeLocation(home.lat, home.lon);
        globe.rotateTo(new GlobeView.Loc(display.info.lat, display.info.lon,
                display.info.label()));
        locationText.setText(LocationLogic.title(display.info));
        if (isDnsMode()) {
            DnsTunnel.Profile p = selectedProfile();
            locationBase = p == null ? "Add a profile in the DNS Profiles tab"
                    : p.engineLabel() + " · " + p.domain
                    + " · " + (isProxyOnly() ? "Proxy Only" : "Full Tunnel");
        } else {
            LinkParser.Server sel = selectedServer();
            locationBase = sel == null
                    ? "Add a config or subscription in the tabs below"
                    : sel.name + (sel.ping >= 0 ? " · " + sel.ping + " ms" : "")
                    + " · " + protocolDetail(sel);
        }
        if (display.source == LocationLogic.Source.DEFAULT)
            locationBase = "Detecting your location… · " + locationBase;
        locationSub.setText(locationBase);
        refreshModeUi();
    }

    /** "Germany · Frankfurt" -> "Frankfurt, Germany" (approved design). */
    private static String cityCountry(String label) {
        int i = label.indexOf(" · ");
        return i > 0 ? label.substring(i + 3) + ", " + label.substring(0, i) : label;
    }

    private String groupName(String source) {
        if (source == null || "manual".equals(source)) return "Manual Configs";
        for (Store.Subscription sub : subs) if (sub.id.equals(source)) return sub.name;
        return "Subscription";
    }

    private String groupSubtitle(String source, int count) {
        for (Store.Subscription sub : subs) {
            if (sub.id.equals(source)) {
                StringBuilder b = new StringBuilder();
                if (sub.total > 0)
                    b.append(String.format(Locale.US, "%.1f GB left",
                            Math.max(0, sub.total - sub.used) / 1073741824.0));
                if (sub.expire > 0) {
                    long days = (sub.expire * 1000 - System.currentTimeMillis()) / 86400000L;
                    if (b.length() > 0) b.append(" · ");
                    b.append(days >= 0 ? days + " days" : "Expired");
                }
                if (b.length() == 0) b.append(count).append(" servers");
                return b.toString();
            }
        }
        return count + (count == 1 ? " server" : " servers");
    }

    private void refreshServers() {
        if (serverList == null) return;
        if (isDnsMode()) { refreshProfiles(); return; }
        serverList.removeAllViews();
        if (servers.isEmpty()) {
            TextView empty = text("No servers yet.\nAdd a config here, or a subscription in the Subs tab.",
                    13, MUTED, false);
            empty.setGravity(Gravity.CENTER);
            empty.setPadding(dp(16), dp(26), dp(16), dp(26));
            empty.setBackground(rounded(CARD, 18));
            serverList.addView(empty);
            fastestBtn.setVisibility(View.GONE);
            return;
        }
        int selected = Math.min(store.selected(), servers.size() - 1);
        long bestPing = Long.MAX_VALUE;
        for (LinkParser.Server sv : servers) if (sv.ping >= 0) bestPing = Math.min(bestPing, sv.ping);
        fastestBtn.setVisibility(bestPing == Long.MAX_VALUE ? View.GONE : View.VISIBLE);

        // Default expansion (first run): only the selected server's group open.
        if (!expandedLoaded) {
            expanded.add(servers.get(selected).source);
            expandedLoaded = true;
            store.saveExpandedGroups(expanded);
        }

        List<String> groupOrder = new ArrayList<>();
        for (Store.Subscription sub : subs) groupOrder.add(sub.id);
        groupOrder.add("manual");
        for (LinkParser.Server sv : servers)
            if (!groupOrder.contains(sv.source)) groupOrder.add(sv.source);

        for (String group : groupOrder) {
            List<Integer> idxs = new ArrayList<>();
            for (int i = 0; i < servers.size(); i++)
                if (group.equals(servers.get(i).source)) idxs.add(i);
            if (idxs.isEmpty()) continue;
            if (store.sortByPing()) {
                Collections.sort(idxs, new Comparator<Integer>() {
                    @Override public int compare(Integer a, Integer b) {
                        long pa = servers.get(a).ping, pb = servers.get(b).ping;
                        if (pa < 0) pa = Long.MAX_VALUE;
                        if (pb < 0) pb = Long.MAX_VALUE;
                        return Long.compare(pa, pb);
                    }
                });
            }
            serverList.addView(groupCard(group, idxs, selected, bestPing));
        }
    }

    private View groupCard(final String group, List<Integer> idxs, int selected, long bestPing) {
        boolean open = expanded.contains(group);
        LinearLayout card = vbox();
        card.setPadding(dp(16), dp(14), dp(16), dp(open ? 8 : 14));
        card.setBackground(rounded(CARD, 18));

        LinearLayout header = hbox();
        LinearLayout left = vbox();
        left.addView(text("◈ " + groupName(group), 14, TEXT, true));
        String subtitle = groupSubtitle(group, idxs.size());
        if (!open) subtitle += " · collapsed";
        left.addView(text(subtitle, 11, MUTED, false));
        header.addView(left, weighted());
        header.addView(text(open ? "⌄" : "›", 18, MUTED, false));
        header.setOnClickListener(v -> {
            if (expanded.contains(group)) expanded.remove(group);
            else expanded.add(group);
            store.saveExpandedGroups(expanded);
            refreshServers();
        });
        card.addView(header);

        if (open) {
            View divider = new View(this);
            divider.setBackgroundColor(LINE);
            LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, dp(1));
            dlp.topMargin = dp(12);
            card.addView(divider, dlp);
            for (int idx : idxs) card.addView(serverRow(idx, selected, bestPing));
        }
        LinearLayout.LayoutParams lp = matchWrap(0);
        lp.bottomMargin = dp(10);
        card.setLayoutParams(lp);
        return card;
    }

    private View serverRow(final int idx, int selected, long bestPing) {
        LinkParser.Server s = servers.get(idx);
        LinearLayout row = hbox();
        row.setPadding(dp(10), dp(10), dp(6), dp(10));
        if (idx == selected) {
            GradientDrawable bg = rounded(CARD_SOFT, 14);
            bg.setStroke(dp(1), TEXT);
            row.setBackground(bg);
        }
        LinearLayout left = vbox();
        String name = s.name + (s.ping >= 0 && s.ping == bestPing ? "  ★" : "");
        left.addView(text(name, 13, TEXT, idx == selected));
        left.addView(text(protocolDetail(s) + " · " + s.host + ":" + s.port, 11, MUTED, false));
        row.addView(left, weighted());

        String label; int color;
        if (s.ping == -2) { label = "…"; color = MUTED; }
        else if (s.ping == -3) { label = "timeout"; color = RED; }
        else if (s.ping >= 0) { label = s.ping + "ms"; color = TEAL; }
        else { label = "Ping"; color = TEXT; }
        TextView ping = text(label, 12, color, true);
        ping.setGravity(Gravity.CENTER);
        GradientDrawable pg = pill(CARD_SOFT);
        ping.setBackground(pg);
        ping.setPadding(dp(12), dp(6), dp(12), dp(6));
        ping.setOnClickListener(v -> pingServer(idx));
        row.addView(ping);

        row.setOnClickListener(v -> {
            store.setSelected(idx);
            refreshServers();
            refreshHome();
        });
        row.setOnLongClickListener(v -> { showServerMenu(idx); return true; });
        LinearLayout.LayoutParams lp = matchWrap(2);
        lp.bottomMargin = dp(2);
        row.setLayoutParams(lp);
        return row;
    }

    private void refreshSubs() {
        if (subList == null) return;
        subList.removeAllViews();
        if (subs.isEmpty()) {
            TextView empty = text("No subscriptions yet.\nTap + Add Subscription to add your first link.",
                    13, MUTED, false);
            empty.setGravity(Gravity.CENTER);
            empty.setPadding(dp(16), dp(26), dp(16), dp(26));
            empty.setBackground(rounded(CARD, 18));
            subList.addView(empty);
            return;
        }
        for (Store.Subscription sub : subs) {
            LinearLayout card = vbox();
            card.setPadding(dp(16), dp(14), dp(16), dp(14));
            card.setBackground(rounded(CARD, 18));
            card.addView(text(sub.name, 15, TEXT, true));
            TextView url = text(sub.url.isEmpty() ? "(no link)" : sub.url, 11, MUTED, false);
            url.setSingleLine(true);
            url.setEllipsize(android.text.TextUtils.TruncateAt.MIDDLE);
            card.addView(url, matchWrap(3));
            card.addView(text(subInfoLine(sub), 12, MUTED, false), matchWrap(6));

            LinearLayout row = hbox();
            TextView upd = pillButton("⟳ Update", false);
            upd.setOnClickListener(v -> fetchSubscription(sub, null, false));
            row.addView(upd);
            TextView edit = pillButton("Edit", false);
            edit.setTextColor(TEXT);
            edit.setOnClickListener(v -> showSubEditDialog(sub));
            row.addView(edit, leftMargin());
            TextView copy = pillButton("Copy URL", false);
            copy.setTextColor(TEXT);
            copy.setOnClickListener(v -> {
                ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
                cm.setPrimaryClip(ClipData.newPlainText("subscription", sub.url));
                toast("Subscription link copied");
            });
            row.addView(copy, leftMargin());
            TextView del = pillButton("Delete", false);
            del.setTextColor(RED);
            del.setOnClickListener(v -> confirmDeleteSubscription(sub));
            row.addView(del, leftMargin());
            card.addView(row, matchWrap(12));

            LinearLayout.LayoutParams lp = matchWrap(0);
            lp.bottomMargin = dp(10);
            subList.addView(card, lp);
        }
    }

    private LinearLayout.LayoutParams leftMargin() {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.leftMargin = dp(8);
        return lp;
    }

    private int serverCountOf(String subId) {
        int n = 0;
        for (LinkParser.Server s : servers) if (subId.equals(s.source)) n++;
        return n;
    }

    private String subInfoLine(Store.Subscription sub) {
        StringBuilder b = new StringBuilder();
        b.append(serverCountOf(sub.id)).append(" server(s)");
        if (sub.updatedAt > 0)
            b.append(" · Updated ").append(new SimpleDateFormat("MMM d, HH:mm", Locale.US)
                    .format(new Date(sub.updatedAt)));
        else b.append(" · Never updated");
        if (sub.total > 0)
            b.append(String.format(Locale.US, " · %.1f GB left",
                    Math.max(0, sub.total - sub.used) / 1073741824.0));
        if (sub.expire > 0) {
            long days = (sub.expire * 1000 - System.currentTimeMillis()) / 86400000L;
            b.append(days >= 0 ? " · " + days + " days left" : " · Expired");
        }
        return b.toString();
    }

    // ---------- ping ----------
    private long tcpPing(LinkParser.Server s) {
        long t0 = System.currentTimeMillis();
        try (Socket sock = new Socket()) {
            sock.connect(new InetSocketAddress(s.host, s.port), 3000);
            return System.currentTimeMillis() - t0;
        } catch (Exception e) {
            return -3;
        }
    }

    private void pingServer(int idx) {
        if (idx < 0 || idx >= servers.size()) return;
        LinkParser.Server s = servers.get(idx);
        if (s.ping == -2) return;
        s.ping = -2;
        refreshServers();
        new Thread(() -> {
            long r = tcpPing(s);
            handler.post(() -> {
                s.ping = r;
                refreshServers();
                refreshHome();
                if (r < 0) toast("Ping timeout: " + s.name);
            });
        }).start();
    }

    private void pingAll() {
        if (pingAllRunning) return;
        if (servers.isEmpty()) { toast("Add a server first"); return; }
        pingAllRunning = true;
        final int total = servers.size();
        final AtomicInteger done = new AtomicInteger(0);
        for (LinkParser.Server s : servers) s.ping = -2;
        pingAllBtn.setText("Pinging… 0/" + total);
        pingAllBtn.setAlpha(0.6f);
        refreshServers();
        ExecutorService pool = Executors.newFixedThreadPool(8);
        for (LinkParser.Server s : servers) {
            pool.execute(() -> {
                long r = tcpPing(s);
                handler.post(() -> {
                    s.ping = r;
                    int d = done.incrementAndGet();
                    if (d < total) {
                        pingAllBtn.setText("Pinging… " + d + "/" + total);
                    } else {
                        pingAllRunning = false;
                        pingAllBtn.setText("⚡ Ping All");
                        pingAllBtn.setAlpha(1f);
                        int ok = 0; long best = Long.MAX_VALUE; String bestName = "";
                        for (LinkParser.Server sv : servers)
                            if (sv.ping >= 0) { ok++; if (sv.ping < best) { best = sv.ping; bestName = sv.name; } }
                        toast(ok > 0 ? "Ping done: " + ok + "/" + total + " reachable · fastest "
                                + bestName + " (" + best + "ms)"
                                : "Ping done: no server reachable");
                    }
                    refreshServers();
                    refreshHome();
                });
            });
        }
        pool.shutdown();
    }

    private void selectFastest() {
        int bestIdx = -1; long best = Long.MAX_VALUE;
        for (int i = 0; i < servers.size(); i++)
            if (servers.get(i).ping >= 0 && servers.get(i).ping < best) {
                best = servers.get(i).ping; bestIdx = i;
            }
        if (bestIdx < 0) { toast("Ping the servers first"); return; }
        store.setSelected(bestIdx);
        expanded.add(servers.get(bestIdx).source);
        store.saveExpandedGroups(expanded);
        refreshServers();
        refreshHome();
        toast("Selected fastest: " + servers.get(bestIdx).name + " (" + best + "ms)");
    }

    // ---------- config import ----------
    private void showAddConfigDialog() {
        EditText input = new EditText(this);
        input.setHint("Paste vless:// vmess:// trojan:// ss:// links (one per line)");
        input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        input.setMinLines(4);
        new AppDialog.Builder(this)
                .setTitle("Add Config")
                .setView(input)
                .setPositiveButton("Add", (d, w) -> importLinks(input.getText().toString()))
                .setNeutralButton("From Clipboard", (d, w) -> {
                    ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
                    ClipData clip = cm.getPrimaryClip();
                    if (clip != null && clip.getItemCount() > 0)
                        importLinks(String.valueOf(clip.getItemAt(0).coerceToText(this)));
                    else toast("Clipboard is empty");
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void importLinks(String textIn) {
        if (textIn != null && textIn.contains("dnsl://") && importTunnelLinks(textIn)) return;
        List<LinkParser.Server> parsed = LinkParser.parseMany(
                LinkParser.decodeSubscriptionBody(textIn));
        if (parsed.isEmpty()) {
            toast("No valid config links found");
            return;
        }
        for (LinkParser.Server s : parsed) s.source = "manual";
        servers.addAll(parsed);
        store.saveServers(servers);
        expanded.add("manual");
        store.saveExpandedGroups(expanded);
        refreshServers();
        refreshHome();
        toast("Added " + parsed.size() + " server(s)");
    }

    // ---------- subscriptions ----------
    private void showSubEditDialog(Store.Subscription existing) {
        LinearLayout root = vbox();
        root.setPadding(dp(8), dp(8), dp(8), 0);
        EditText nameInput = new EditText(this);
        nameInput.setHint("Name (optional, e.g. My Provider)");
        if (existing != null) nameInput.setText(existing.name);
        root.addView(nameInput);
        EditText urlInput = new EditText(this);
        urlInput.setHint("https:// or http://example.com/subscription");
        urlInput.setInputType(InputType.TYPE_TEXT_VARIATION_URI);
        if (existing != null) urlInput.setText(existing.url);
        root.addView(urlInput);
        new AppDialog.Builder(this)
                .setTitle(existing == null ? "Add Subscription" : "Edit Subscription")
                .setView(root)
                .setPositiveButton(existing == null ? "Add & Update" : "Save", (d, w) -> {
                    String url = LinkParser.normalizeSubUrl(urlInput.getText().toString());
                    if (url.isEmpty()) { toast("Enter a subscription link"); return; }
                    String name = nameInput.getText().toString().trim();
                    if (name.isEmpty()) name = Store.nameFromUrl(url);
                    if (existing == null) {
                        Store.Subscription sub = new Store.Subscription(
                                "sub_" + UUID.randomUUID().toString().substring(0, 8), name, url);
                        subs.add(sub);
                        store.saveSubscriptions(subs);
                        refreshSubs();
                        fetchSubscription(sub, null, false);
                    } else {
                        boolean urlChanged = !url.equals(existing.url);
                        existing.name = name;
                        existing.url = url;
                        store.saveSubscriptions(subs);
                        refreshAll();
                        if (urlChanged) fetchSubscription(existing, null, false);
                    }
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void confirmDeleteSubscription(Store.Subscription sub) {
        new AppDialog.Builder(this)
                .setTitle("Delete " + sub.name + "?")
                .setMessage("The subscription and its " + serverCountOf(sub.id)
                        + " server(s) will be removed.")
                .setPositiveButton("Delete", (d, w) -> {
                    String selKey = selectedKey();
                    subs.remove(sub);
                    servers.removeIf(s -> sub.id.equals(s.source));
                    expanded.remove(sub.id);
                    store.saveExpandedGroups(expanded);
                    store.saveSubscriptions(subs);
                    store.saveServers(servers);
                    restoreSelection(selKey);
                    refreshAll();
                    toast("Subscription deleted");
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private String selectedKey() {
        LinkParser.Server s = selectedServer();
        return s == null ? "" : s.source + "|" + s.raw;
    }

    private void restoreSelection(String key) {
        for (int i = 0; i < servers.size(); i++) {
            LinkParser.Server s = servers.get(i);
            if ((s.source + "|" + s.raw).equals(key)) { store.setSelected(i); return; }
        }
        store.setSelected(Math.max(0, Math.min(store.selected(), servers.size() - 1)));
    }

    private interface FetchDone { void onDone(boolean ok); }

    private void updateAllSubscriptions(final boolean quiet) {
        if (subs.isEmpty()) { if (!quiet) toast("No subscriptions yet"); return; }
        if (!quiet) toast("Updating " + subs.size() + " subscription(s)…");
        List<Store.Subscription> copy = new ArrayList<>(subs);
        AtomicInteger idx = new AtomicInteger(0);
        AtomicInteger okCount = new AtomicInteger(0);
        FetchDone[] chain = new FetchDone[1];
        chain[0] = ok -> {
            if (ok) okCount.incrementAndGet();
            int i = idx.incrementAndGet();
            if (i < copy.size()) fetchSubscription(copy.get(i), chain[0], quiet);
            else if (!quiet)
                toast("Update All done: " + okCount.get() + "/" + copy.size() + " succeeded");
        };
        fetchSubscription(copy.get(0), chain[0], quiet);
    }

    private void fetchSubscription(Store.Subscription sub, FetchDone done, boolean quiet) {
        if (sub.url == null || sub.url.trim().isEmpty()) {
            if (!quiet) toast("No link for " + sub.name);
            if (done != null) done.onDone(false);
            return;
        }
        if (done == null && !quiet) toast("Updating " + sub.name + "…");
        new Thread(() -> {
            try {
                String current = LinkParser.normalizeSubUrl(sub.url);
                HttpURLConnection conn = null;
                for (int hop = 0; hop < 6; hop++) {
                    conn = (HttpURLConnection) new URL(current).openConnection();
                    conn.setInstanceFollowRedirects(false);
                    conn.setConnectTimeout(15000);
                    conn.setReadTimeout(20000);
                    conn.setRequestProperty("User-Agent", "v2rayNG/1.8.5");
                    conn.setRequestProperty("Accept", "text/plain, */*");
                    int code = conn.getResponseCode();
                    if (code >= 300 && code < 400 && conn.getHeaderField("Location") != null) {
                        current = new URL(new URL(current), conn.getHeaderField("Location")).toString();
                        continue;
                    }
                    if (code != 200) throw new Exception("Server returned HTTP " + code);
                    break;
                }
                String userinfo = conn.getHeaderField("subscription-userinfo");
                StringBuilder body = new StringBuilder();
                try (BufferedReader br = new BufferedReader(
                        new InputStreamReader(conn.getInputStream(), "UTF-8"))) {
                    String line;
                    while ((line = br.readLine()) != null) body.append(line).append("\n");
                }
                List<LinkParser.Server> parsed = LinkParser.parseMany(
                        LinkParser.decodeSubscriptionBody(body.toString()));
                if (parsed.isEmpty() && !current.contains("format=")) {
                    // Some panels serve an HTML info page first; ask for raw.
                    String rawUrl = current + (current.contains("?") ? "&" : "?") + "format=raw";
                    HttpURLConnection c2 = (HttpURLConnection) new URL(rawUrl).openConnection();
                    c2.setConnectTimeout(15000);
                    c2.setReadTimeout(20000);
                    c2.setRequestProperty("User-Agent", "v2rayNG/1.8.5");
                    c2.setRequestProperty("Accept", "text/plain, */*");
                    if (c2.getResponseCode() == 200) {
                        String ui2 = c2.getHeaderField("subscription-userinfo");
                        if (ui2 != null) userinfo = ui2;
                        StringBuilder b2 = new StringBuilder();
                        try (BufferedReader br = new BufferedReader(
                                new InputStreamReader(c2.getInputStream(), "UTF-8"))) {
                            String line;
                            while ((line = br.readLine()) != null) b2.append(line).append("\n");
                        }
                        parsed = LinkParser.parseMany(
                                LinkParser.decodeSubscriptionBody(b2.toString()));
                    }
                }
                if (parsed.isEmpty()) throw new Exception("No servers found in subscription");
                long total = 0, used = 0, expire = 0;
                if (userinfo != null) {
                    for (String part : userinfo.split(";")) {
                        String[] kv = part.trim().split("=");
                        if (kv.length != 2) continue;
                        long v;
                        try { v = Long.parseLong(kv[1].trim()); } catch (Exception e) { continue; }
                        switch (kv[0].trim()) {
                            case "upload": case "download": used += v; break;
                            case "total": total = v; break;
                            case "expire": expire = v; break;
                        }
                    }
                }
                final long fTotal = total, fUsed = used, fExpire = expire;
                final List<LinkParser.Server> fParsed = parsed;
                handler.post(() -> {
                    String selKey = selectedKey();
                    servers.removeIf(s -> sub.id.equals(s.source));
                    for (LinkParser.Server s : fParsed) s.source = sub.id;
                    servers.addAll(fParsed);
                    store.saveServers(servers);
                    sub.total = fTotal; sub.used = fUsed; sub.expire = fExpire;
                    sub.updatedAt = System.currentTimeMillis();
                    store.saveSubscriptions(subs);
                    restoreSelection(selKey);
                    refreshAll();
                    if (!quiet) toast(sub.name + " updated: " + fParsed.size() + " server(s)");
                    if (done != null) done.onDone(true);
                });
            } catch (Exception e) {
                handler.post(() -> {
                    if (!quiet) toast(sub.name + " failed: " + e.getMessage());
                    if (done != null) done.onDone(false);
                });
            }
        }).start();
    }

    // ---------- connection ----------
    private String viewedMode() {
        return ConnState.viewedMode(isDnsMode(), isProxyOnly());
    }

    private String runningMode() {
        return ConnState.runningMode(VpnSvc.running, VpnSvc.currentMode, ProxySvc.running);
    }

    private void toggleConnection() {
        String viewed = viewedMode();
        String action = ConnState.buttonAction(viewed, runningMode(), connectingMode);
        if (ConnState.ACTION_STOP.equals(action) || ConnState.ACTION_CANCEL.equals(action)) {
            pendingStartMode = null;
            stopAnyConnection();
            return;
        }
        if (ConnState.ACTION_SWITCH.equals(action)) {
            // Another mode is active: stop it first, then connect the viewed
            // mode. This only happens on an explicit Connect press.
            pendingStartMode = viewed;
            stopAnyConnection();
            toast("Stopping " + ConnState.label(runningMode() != null
                    ? runningMode() : connectingMode) + "…");
            handler.postDelayed(() -> {
                if (viewed.equals(pendingStartMode) && viewed.equals(viewedMode())) {
                    pendingStartMode = null;
                    startConnection();
                }
            }, 1000);
            return;
        }
        startConnection();
    }

    private void startConnection() {
        if (isDnsMode()) {
            DnsTunnel.Profile p = selectedProfile();
            if (p == null) {
                toast("Add a DNS profile first");
                showTab(1);
                return;
            }
            String invalid = p.validate();
            if (invalid != null) { toast(invalid); return; }
            if (isProxyOnly()) {
                Intent intent = new Intent(this, ProxySvc.class);
                intent.setAction(ProxySvc.ACTION_START);
                try { intent.putExtra("profile", p.toJson().toString()); }
                catch (Exception e) { toast(e.getMessage()); return; }
                intent.putExtra("name", p.name.isEmpty() ? p.domain : p.name);
                if (Build.VERSION.SDK_INT >= 26) startForegroundService(intent);
                else startService(intent);
                connectingMode = ConnState.DNS_PROXY;
                refreshHome();
                return;
            }
        } else if (selectedServer() == null) {
            toast("Add a server first");
            showTab(1);
            return;
        }
        if (Build.VERSION.SDK_INT >= 33) {
            requestPermissions(new String[]{"android.permission.POST_NOTIFICATIONS"}, 7);
        }
        Intent prepare = VpnService.prepare(this);
        if (prepare != null) {
            connectingMode = viewedMode();
            startActivityForResult(prepare, REQ_VPN);
        } else {
            startVpnService();
        }
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == REQ_VPN) {
            if (resultCode == RESULT_OK) startVpnService();
            else { connectingMode = null; toast("VPN permission denied"); }
        } else if (requestCode == REQ_FILE && resultCode == RESULT_OK && data != null
                && data.getData() != null) {
            readImportedFile(data.getData());
        }
    }

    private void startVpnService() {
        Intent intent = new Intent(this, VpnSvc.class);
        intent.setAction(VpnSvc.ACTION_START);
        if (isDnsMode()) {
            DnsTunnel.Profile p = selectedProfile();
            if (p == null) return;
            intent.putExtra("mode", "dns");
            try { intent.putExtra("profile", p.toJson().toString()); }
            catch (Exception e) { toast(e.getMessage()); return; }
            intent.putExtra("name", p.name.isEmpty() ? p.domain : p.name);
        } else {
            LinkParser.Server s = selectedServer();
            if (s == null) return;
            intent.putExtra("mode", "v2ray");
            intent.putExtra("outbound", s.outboundJson);
            intent.putExtra("name", s.name);
        }
        if (Build.VERSION.SDK_INT >= 26) startForegroundService(intent);
        else startService(intent);
        connectingMode = viewedMode();
        refreshHome();
    }

    private final Runnable ticker = new Runnable() {
        @Override public void run() {
            String viewed = viewedMode();
            String running = runningMode();
            // Service-side connecting state (e.g. started from the QS tile).
            if (connectingMode == null) {
                if (ProxySvc.connecting) connectingMode = ConnState.DNS_PROXY;
                else if (VpnSvc.connecting)
                    connectingMode = "dns".equals(VpnSvc.currentMode)
                            ? ConnState.DNS_FULL : ConnState.V2RAY;
            }
            if (running != null && running.equals(connectingMode)) connectingMode = null;
            boolean viewedRunning = ConnState.isViewedRunning(viewed, running);
            boolean viewedConnecting = ConnState.isViewedConnecting(viewed, connectingMode);
            if (globe != null) globe.setConnected(viewedRunning);
            // Server/profile changed while connected -> re-detect exit IP.
            String selKey = selectionKey();
            if (!selKey.equals(lastSelectionKey)) {
                boolean first = lastSelectionKey.isEmpty();
                lastSelectionKey = selKey;
                if (!first && running != null && exitInfo != null) {
                    exitInfo = null; exitForMode = null; exitLookupAt = 0; exitSeq++;
                }
            }
            if (viewedRunning) {
                maybeLookupExitIp(viewed);
            } else if (running == null && exitInfo != null) {
                // Fully disconnected: clear exit IP everywhere.
                exitInfo = null; exitForMode = null; exitSeq++;
                store.setStr("exit_ip", ""); store.setStr("exit_country", "");
                QsTile.requestUpdate(MainActivity.this); HomeWidget.requestUpdate(MainActivity.this);
                refreshHome();
                maybeLookupRealIp(true); // back to real location
            }
            if (running == null) maybeLookupRealIp(false);
            updateExitIpText(viewed, running);

            if (viewedRunning) {
                boolean proxy = ConnState.DNS_PROXY.equals(viewed);
                statusPill.setText(proxy ? "PROXY RUNNING" : "CONNECTED TO");
                statusPill.setTextColor(MUTED);
                connectBtn.setText(proxy ? "■  Stop Proxy" : "■  Disconnect");
                long start = proxy ? ProxySvc.startTime : VpnSvc.startTime;
                long secs = Math.max(0, (System.currentTimeMillis() - start) / 1000);
                String time = String.format(Locale.US, "%02d:%02d:%02d",
                        secs / 3600, (secs % 3600) / 60, secs % 60);
                timeText.setText(time);
                locationSub.setText(locationBase);
                updateTraffic();
                if (proxy) refreshProxyAddr();
            } else {
                // Errors only surface for the mode that was connecting.
                if (connectingMode != null && !VpnSvc.lastError.isEmpty()
                        && !ConnState.DNS_PROXY.equals(connectingMode)) {
                    toast("Connection failed: " + VpnSvc.lastError);
                    VpnSvc.lastError = "";
                    connectingMode = null;
                }
                if (connectingMode != null && !ProxySvc.lastError.isEmpty()
                        && ConnState.DNS_PROXY.equals(connectingMode)) {
                    toast("Proxy failed: " + ProxySvc.lastError);
                    ProxySvc.lastError = "";
                    connectingMode = null;
                }
                viewedConnecting = ConnState.isViewedConnecting(viewed, connectingMode);
                String other = running != null ? running : connectingMode;
                if (viewedConnecting) {
                    statusPill.setText("CONNECTING…");
                } else if (other != null) {
                    // Another mode is active; this viewed mode is NOT connected.
                    statusPill.setText("NOT CONNECTED · "
                            + ConnState.label(other).toUpperCase(Locale.US) + " ACTIVE");
                } else {
                    statusPill.setText("NOT CONNECTED");
                }
                statusPill.setTextColor(MUTED);
                connectBtn.setText(viewedConnecting ? "Cancel"
                        : (ConnState.DNS_PROXY.equals(viewed) ? "▶  Start Proxy" : "▶  Connect"));
                dlText.setText("0.0 Mbps");
                ulText.setText("0.0 Mbps");
                timeText.setText("00:00:00");
                locationSub.setText(locationBase);
                totalText.setText("Session  ↓ 0 B · ↑ 0 B");
                if (ConnState.DNS_PROXY.equals(viewed)) refreshProxyAddr();
            }
            handler.postDelayed(this, 1000);
        }
    };

    private String selectionKey() {
        if (isDnsMode()) {
            DnsTunnel.Profile p = selectedProfile();
            return "dns:" + (p == null ? "" : p.id);
        }
        LinkParser.Server sel = selectedServer();
        return "v2ray:" + (sel == null ? "" : sel.raw);
    }

    /** Show exit IP line for the viewed mode only (per-mode state, v1.6). */
    private void updateExitIpText(String viewed, String running) {
        if (exitIpText == null) return;
        if (viewed != null && viewed.equals(running)) {
            if (exitInfo != null && viewed.equals(exitForMode)) {
                String ping = "";
                if (!isDnsMode()) {
                    LinkParser.Server sel = selectedServer();
                    if (sel != null && sel.ping >= 0) ping = " · " + sel.ping + " ms";
                }
                exitIpText.setText(exitInfo.ip + ping + "  ⧉");
                exitIpText.setTextColor(MUTED);
            } else if (exitLookupRunning) {
                exitIpText.setText("IP: detecting…");
                exitIpText.setTextColor(MUTED);
            } else {
                exitIpText.setText("IP: unavailable · long-press to retry");
                exitIpText.setTextColor(MUTED);
            }
        } else if (realInfo != null && realInfo.ip != null && !realInfo.ip.isEmpty()) {
            exitIpText.setText(realInfo.ip + "  ⧉");
            exitIpText.setTextColor(MUTED);
        } else {
            exitIpText.setText(realLookupRunning ? "IP: detecting…" : "IP: —");
            exitIpText.setTextColor(MUTED);
        }
    }

    private void loadRealCache() {
        try {
            String ip = store.getStr("real_ip", "");
            if (ip.isEmpty()) return;
            double lat = Double.parseDouble(store.getStr("real_lat", "0"));
            double lon = Double.parseDouble(store.getStr("real_lon", "0"));
            realInfo = new ExitIp.Info(ip, store.getStr("real_country", ""),
                    store.getStr("real_code", ""), store.getStr("real_city", ""),
                    lat, lon, lat != 0 || lon != 0);
            realLookupAt = Long.parseLong(store.getStr("real_at", "0"));
        } catch (Exception ignored) { realInfo = null; }
    }

    /**
     * Detect the REAL public IP + location directly (HTTPS, no tunnel).
     * Only while nothing is running; cached 10 min, forced on disconnect.
     * Privacy: the lookup service sees the public IP, like any website.
     */
    private void maybeLookupRealIp(boolean force) {
        long now = System.currentTimeMillis();
        if (!LocationLogic.shouldLookupReal(runningMode() != null,
                realLookupRunning, realLookupAt, now, force)) return;
        realLookupAt = now;
        realLookupRunning = true;
        new Thread(() -> {
            ExitIp.Info info = ExitIp.fetchDirect();
            handler.post(() -> {
                realLookupRunning = false;
                if (info != null && info.hasLocation) {
                    realInfo = info;
                    store.setStr("real_ip", info.ip);
                    store.setStr("real_country", info.country);
                    store.setStr("real_code", info.countryCode);
                    store.setStr("real_city", info.city);
                    store.setStr("real_lat", String.valueOf(info.lat));
                    store.setStr("real_lon", String.valueOf(info.lon));
                    store.setStr("real_at", String.valueOf(System.currentTimeMillis()));
                    AppLog.add("Real IP " + info.ip + " · " + info.label()
                            + " (direct lookup while disconnected)");
                } else {
                    AppLog.add("Real IP lookup failed (offline?); keeping "
                            + (realInfo != null ? "last known location" : "Iran default"));
                }
                if (runningMode() == null) refreshHome();
                updateExitIpText(viewedMode(), runningMode());
            });
        }, "real-ip").start();
    }

    /**
     * Detect public exit IP + location THROUGH the tunnel's local SOCKS
     * proxy (never direct, so the real IP cannot leak). Throttled retries.
     */
    private void maybeLookupExitIp(String mode) {
        if (exitLookupRunning) return;
        if (exitInfo != null && mode.equals(exitForMode)) return;
        long now = System.currentTimeMillis();
        if (now - exitLookupAt < 15000) return;
        exitLookupAt = now;
        exitLookupRunning = true;
        final int seq = ++exitSeq;
        final int port = ConnState.V2RAY.equals(mode)
                ? store.getInt("socks_port", 10808)
                : DnsTunnel.TUNNEL_SOCKS_PORT;
        new Thread(() -> {
            ExitIp.Info info = ExitIp.fetchViaSocks(port);
            handler.post(() -> {
                exitLookupRunning = false;
                if (seq != exitSeq) return; // superseded / disconnected
                if (!mode.equals(runningMode())) return;
                if (info != null) {
                    exitInfo = info;
                    exitForMode = mode;
                    store.setStr("exit_ip", info.ip);
                    store.setStr("exit_country", info.label());
                    AppLog.add("Exit IP " + info.ip + " · " + info.label());
                    QsTile.requestUpdate(this); HomeWidget.requestUpdate(this);
                    refreshHome();
                } else {
                    AppLog.add("Exit IP lookup failed via SOCKS :" + port);
                }
                updateExitIpText(viewedMode(), runningMode());
            });
        }, "exit-ip").start();
    }

    private void refreshProxyAddr() {
        if (proxyAddrText == null) return;
        proxyAddrText.setText(ProxySvc.running
                ? "SOCKS5  127.0.0.1:" + DnsTunnel.TUNNEL_SOCKS_PORT
                  + "\nHTTP  127.0.0.1:" + ProxySvc.HTTP_PORT
                : "Proxy address appears here after connecting\nSOCKS5 127.0.0.1:"
                  + DnsTunnel.TUNNEL_SOCKS_PORT + " · HTTP 127.0.0.1:" + ProxySvc.HTTP_PORT);
    }

    private static String formatMbps(long bytesPerSec) {
        double mbps = bytesPerSec * 8.0 / 1000000.0;
        if (mbps >= 0.05) return String.format(Locale.US, "%.1f Mbps", mbps);
        if (bytesPerSec >= 1024)
            return String.format(Locale.US, "%.0f Kbps", bytesPerSec * 8.0 / 1000.0);
        return "0.0 Mbps";
    }

    private void updateTraffic() {
        dlText.setText(formatMbps(VpnSvc.downSpeed));
        ulText.setText(formatMbps(VpnSvc.upSpeed));
        totalText.setText("Session  ↓ " + VpnSvc.formatBytes(VpnSvc.sessionDown)
                + " · ↑ " + VpnSvc.formatBytes(VpnSvc.sessionUp));
    }

    private void toast(String msg) {
        Toast.makeText(this, msg, Toast.LENGTH_LONG).show();
    }

    // ---------- v1.3 settings rows ----------
    private int parsePort(String v, int def) {
        try {
            int n = Integer.parseInt(v.trim());
            return (n >= 1 && n <= 65535) ? n : def;
        } catch (Exception e) { return def; }
    }

    private TextView sectionTitle(String title) {
        TextView t = text(title.toUpperCase(Locale.US), 11, MUTED, true);
        t.setLetterSpacing(0.18f);
        LinearLayout.LayoutParams lp = matchWrap(22);
        lp.leftMargin = dp(4);
        t.setLayoutParams(lp);
        return t;
    }

    private interface ValueListener { void onValue(String value); }

    private void choiceRow(LinearLayout page, String title, String subtitle,
                           String[] values, String[] labels, String current,
                           ValueListener listener) {
        LinearLayout card = hbox();
        card.setPadding(dp(16), dp(14), dp(16), dp(14));
        card.setBackground(rounded(CARD, 18));
        LinearLayout left = vbox();
        left.addView(text(title, 14, TEXT, true));
        left.addView(text(subtitle, 11, MUTED, false));
        card.addView(left, weighted());
        int cur = 0;
        for (int i = 0; i < values.length; i++) if (values[i].equals(current)) cur = i;
        TextView value = text(labels[cur], 12, TEXT, true);
        value.setGravity(Gravity.END);
        card.addView(value);
        final int[] sel = {cur};
        card.setOnClickListener(v -> new AppDialog.Builder(this)
                .setTitle(title)
                .setSingleChoiceItems(labels, sel[0], (d, which) -> {
                    sel[0] = which;
                    value.setText(labels[which]);
                    listener.onValue(values[which]);
                    d.dismiss();
                })
                .setNegativeButton("Cancel", null)
                .show());
        page.addView(card, matchWrap(10));
    }

    private void inputRow(LinearLayout page, String title, String subtitle,
                          String current, boolean multiline, ValueListener listener) {
        LinearLayout card = hbox();
        card.setPadding(dp(16), dp(14), dp(16), dp(14));
        card.setBackground(rounded(CARD, 18));
        LinearLayout left = vbox();
        left.addView(text(title, 14, TEXT, true));
        left.addView(text(subtitle, 11, MUTED, false));
        card.addView(left, weighted());
        TextView value = text(current == null || current.isEmpty() ? "—" : current, 12, TEXT, true);
        value.setGravity(Gravity.END);
        value.setMaxLines(2);
        value.setEllipsize(android.text.TextUtils.TruncateAt.END);
        card.addView(value);
        card.setOnClickListener(v -> {
            EditText input = new EditText(this);
            input.setText(current == null ? "" : current);
            if (multiline) {
                input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE);
                input.setMinLines(4);
            }
            new AppDialog.Builder(this)
                    .setTitle(title)
                    .setMessage(subtitle)
                    .setView(input)
                    .setPositiveButton("Save", (d, w) -> {
                        String val = input.getText().toString().trim();
                        value.setText(val.isEmpty() ? "—" : val);
                        listener.onValue(val);
                    })
                    .setNegativeButton("Cancel", null)
                    .show();
        });
        page.addView(card, matchWrap(10));
    }

    private void actionRow(LinearLayout page, String title, String subtitle,
                           View.OnClickListener listener) {
        LinearLayout card = hbox();
        card.setPadding(dp(16), dp(14), dp(16), dp(14));
        card.setBackground(rounded(CARD, 18));
        LinearLayout left = vbox();
        left.addView(text(title, 14, TEXT, true));
        left.addView(text(subtitle, 11, MUTED, false));
        card.addView(left, weighted());
        card.addView(text("›", 18, MUTED, false));
        card.setOnClickListener(listener);
        page.addView(card, matchWrap(10));
    }

    // ---------- v1.4 DNS tunnel UX ----------
    private boolean isDnsMode() { return "dns".equals(store.connectMode()); }
    private boolean isProxyOnly() { return "proxy".equals(store.getStr("dns_run_mode", "full")); }
    private boolean anyRunning() { return VpnSvc.running || ProxySvc.running; }

    private DnsTunnel.Profile selectedProfile() {
        if (profiles.isEmpty()) return null;
        String id = store.selectedProfileId();
        for (DnsTunnel.Profile p : profiles) if (p.id.equals(id)) return p;
        return profiles.get(0);
    }

    /**
     * Switching the viewed mode only changes what is shown. It never stops or
     * starts a connection (v1.6 bug fix): if V2Ray is connected and the user
     * views DNS, DNS shows disconnected until Connect is pressed explicitly.
     */
    private void setConnectMode(String mode) {
        if (mode.equals(store.connectMode())) return;
        pendingStartMode = null;
        store.setConnectMode(mode);
        refreshModeUi();
        refreshServers();
        refreshHome();
    }

    private void setDnsRunMode(String runMode) {
        String cur = store.getStr("dns_run_mode", "full");
        if (runMode.equals(cur)) return;
        pendingStartMode = null;
        store.setStr("dns_run_mode", runMode);
        refreshModeUi();
        refreshHome();
    }

    private void stopAnyConnection() {
        Intent stop = new Intent(this, VpnSvc.class);
        stop.setAction(VpnSvc.ACTION_STOP);
        startService(stop);
        Intent pstop = new Intent(this, ProxySvc.class);
        pstop.setAction(ProxySvc.ACTION_STOP);
        startService(pstop);
        connectingMode = null;
        QsTile.requestUpdate(this); HomeWidget.requestUpdate(this);
    }

    private TextView segmentPill(String label, boolean active, View.OnClickListener l) {
        TextView b = text(label, 14, active ? Color.WHITE : TEXT, true);
        b.setGravity(Gravity.CENTER);
        b.setPadding(dp(22), dp(11), dp(22), dp(11));
        if (active) {
            GradientDrawable g = new GradientDrawable();
            g.setColor(TEXT);
            g.setCornerRadius(dp(99));
            b.setBackground(g);
        } else {
            b.setBackgroundColor(Color.TRANSPARENT);
        }
        b.setOnClickListener(l);
        return b;
    }

    private void refreshModeUi() {
        if (modeSeg == null) return;
        GradientDrawable segBg = pill(Color.parseColor("#F5F2EC"));
        modeSeg.setBackground(segBg);
        modeSeg.setElevation(dp(8));
        modeSeg.setPadding(dp(5), dp(5), dp(5), dp(5));
        GradientDrawable runBg = pill(Color.argb(235, 245, 242, 236));
        runModeSeg.setBackground(runBg);
        runModeSeg.setElevation(dp(8));
        runModeSeg.setPadding(dp(5), dp(5), dp(5), dp(5));
        modeSeg.removeAllViews();
        boolean dns = isDnsMode();
        modeSeg.addView(segmentPill("V2Ray", !dns, v -> setConnectMode("v2ray")));
        modeSeg.addView(segmentPill("DNS Tunnel", dns, v -> setConnectMode("dns")));

        runModeSeg.removeAllViews();
        runModeSeg.setVisibility(dns ? View.VISIBLE : View.GONE);
        if (dns) {
            boolean proxy = isProxyOnly();
            runModeSeg.addView(segmentPill("Full Tunnel", !proxy,
                    v -> setDnsRunMode("full")));
            runModeSeg.addView(segmentPill("Proxy Only", proxy,
                    v -> setDnsRunMode("proxy")));
        }
        proxyCard.setVisibility(dns && isProxyOnly() ? View.VISIBLE : View.GONE);
        if (dns && isProxyOnly()) refreshProxyAddr();
        if (serversTitle != null) serversTitle.setText(dns ? "DNS Profiles" : "Servers");
        if (pingAllBtn != null) pingAllBtn.setVisibility(dns ? View.GONE : View.VISIBLE);
        if (fastestBtn != null && dns) fastestBtn.setVisibility(View.GONE);
    }

    private void refreshProfiles() {
        serverList.removeAllViews();
        if (profiles.isEmpty()) {
            TextView empty = text("No DNS tunnel profiles yet.\n"
                    + "Add a profile with your tunnel domain and server key,\n"
                    + "or paste a dnsl:// link. Need resolvers? Use the Scanner in Settings.",
                    13, MUTED, false);
            empty.setGravity(Gravity.CENTER);
            empty.setPadding(dp(16), dp(26), dp(16), dp(26));
            empty.setBackground(rounded(CARD, 18));
            serverList.addView(empty);
            return;
        }
        DnsTunnel.Profile sel = selectedProfile();
        for (DnsTunnel.Profile p : profiles) {
            boolean selected = sel != null && p.id.equals(sel.id);
            LinearLayout card = vbox();
            card.setPadding(dp(16), dp(14), dp(16), dp(14));
            GradientDrawable bg = rounded(CARD, 18);
            if (selected) bg.setStroke(dp(1), TEXT);
            card.setBackground(bg);
            LinearLayout head = hbox();
            head.addView(text((selected ? "● " : "○ ") + (p.name.isEmpty() ? p.domain : p.name),
                    14, TEXT, true), weighted());
            TextView badge = pillButton(p.engineLabel(), p.engineBundled());
            head.addView(badge);
            card.addView(head);
            card.addView(text(p.domain + " · " + p.resolverList().size() + " resolver(s)",
                    11, MUTED, false),
                    matchWrap(4));
            LinearLayout row = hbox();
            TextView test = pillButton("Test", false);
            test.setOnClickListener(v -> testProfile(p));
            row.addView(test);
            TextView edit = pillButton("Edit", false); edit.setTextColor(TEXT);
            edit.setOnClickListener(v -> showProfileDialog(p));
            row.addView(edit, leftMargin());
            TextView share = pillButton("Copy link", false); share.setTextColor(TEXT);
            share.setOnClickListener(v -> {
                ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
                cm.setPrimaryClip(ClipData.newPlainText("dnsl", p.toLink()));
                toast("Profile link copied");
            });
            row.addView(share, leftMargin());
            TextView del = pillButton("Delete", false); del.setTextColor(RED);
            del.setOnClickListener(v -> new AppDialog.Builder(this)
                    .setTitle("Delete profile?")
                    .setMessage(p.name.isEmpty() ? p.domain : p.name)
                    .setPositiveButton("Delete", (d, w) -> {
                        profiles.remove(p);
                        store.saveProfiles(profiles);
                        refreshServers(); refreshHome();
                    })
                    .setNegativeButton("Cancel", null).show());
            row.addView(del, leftMargin());
            card.addView(row, matchWrap(12));
            card.setOnClickListener(v -> {
                store.setSelectedProfileId(p.id);
                refreshServers(); refreshHome();
            });
            LinearLayout.LayoutParams lp = matchWrap(0);
            lp.bottomMargin = dp(10);
            serverList.addView(card, lp);
        }
    }

    private EditText dialogField(LinearLayout root, String hint, String value, boolean multiline) {
        EditText e = new EditText(this);
        e.setHint(hint);
        if (value != null) e.setText(value);
        if (multiline) {
            e.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE);
            e.setMinLines(3);
        }
        root.addView(e);
        return e;
    }

    private void showProfileDialog(DnsTunnel.Profile existing) {
        DnsTunnel.Profile draft = existing != null ? existing : new DnsTunnel.Profile();
        ScrollView scroll = new ScrollView(this);
        LinearLayout root = vbox();
        root.setPadding(dp(8), dp(8), dp(8), 0);
        scroll.addView(root);

        TextView engineLabel = text("Engine", 12, TEXT, true);
        root.addView(engineLabel);
        String[] engineNames = {"MasterDNS", "CottenDNS", "Soar (Lantern)"};
        String[] engineIds = {DnsTunnel.ENGINE_MASTER, DnsTunnel.ENGINE_COTTEN, DnsTunnel.ENGINE_SOAR};
        final int[] engineSel = {0};
        for (int i = 0; i < engineIds.length; i++)
            if (engineIds[i].equals(draft.engine)) engineSel[0] = i;
        TextView engineBtn = actionButton(engineNames[engineSel[0]], false);
        root.addView(engineBtn, matchWrap(6));

        EditText nameIn = dialogField(root, "Profile name", draft.name, false);
        EditText domainIn = dialogField(root, "Tunnel domain (e.g. t.example.com)", draft.domain, false);
        EditText keyIn = dialogField(root, "Encryption / server key", draft.key, false);
        TextView methodLabel = text("Encryption method (must match server)", 12, TEXT, true);
        root.addView(methodLabel, matchWrap(10));
        final int[] methodSel = {Math.max(0, Math.min(5, draft.method))};
        TextView methodBtn = actionButton(DnsTunnel.methodLabels()[methodSel[0]], false);
        root.addView(methodBtn, matchWrap(6));
        EditText countryIn = dialogField(root, "Resolver discovery country (Soar, e.g. IR)", draft.country, false);
        EditText resolversIn = dialogField(root, "DNS resolvers, one per line", draft.resolvers, true);
        TextView note = text("", 11, MUTED, false);
        root.addView(note, matchWrap(8));

        Runnable applyEngineUi = () -> {
            String eng = engineIds[engineSel[0]];
            boolean soar = DnsTunnel.ENGINE_SOAR.equals(eng);
            domainIn.setHint(soar ? "Zone (e.g. t.example.com)" : "Tunnel domain (e.g. t.example.com)");
            keyIn.setHint(soar ? "Server public key" : "Encryption key (matches server)");
            methodLabel.setVisibility(soar ? View.GONE : View.VISIBLE);
            methodBtn.setVisibility(soar ? View.GONE : View.VISIBLE);
            countryIn.setVisibility(soar ? View.VISIBLE : View.GONE);
            note.setText(engineNames[engineSel[0]]
                    + " engine is bundled — ready to connect with your server key.");
        };
        applyEngineUi.run();
        engineBtn.setOnClickListener(v -> new AppDialog.Builder(this)
                .setTitle("Engine")
                .setSingleChoiceItems(engineNames, engineSel[0], (d, which) -> {
                    engineSel[0] = which;
                    engineBtn.setText(engineNames[which]);
                    applyEngineUi.run();
                    d.dismiss();
                }).setNegativeButton("Cancel", null).show());
        methodBtn.setOnClickListener(v -> new AppDialog.Builder(this)
                .setTitle("Encryption method")
                .setSingleChoiceItems(DnsTunnel.methodLabels(), methodSel[0], (d, which) -> {
                    methodSel[0] = which;
                    methodBtn.setText(DnsTunnel.methodLabels()[which]);
                    d.dismiss();
                }).setNegativeButton("Cancel", null).show());

        new AppDialog.Builder(this)
                .setTitle(existing != null ? "Edit DNS Profile" : "Add DNS Profile")
                .setView(scroll)
                .setPositiveButton("Save", (d, w) -> {
                    draft.engine = engineIds[engineSel[0]];
                    draft.name = nameIn.getText().toString().trim();
                    draft.domain = domainIn.getText().toString().trim();
                    draft.key = keyIn.getText().toString().trim();
                    draft.method = methodSel[0];
                    draft.country = countryIn.getText().toString().trim();
                    draft.resolvers = resolversIn.getText().toString().trim();
                    if (draft.name.isEmpty()) draft.name = draft.domain;
                    String invalid = draft.validate();
                    if (invalid != null) { toast(invalid); return; }
                    if (existing == null) profiles.add(draft);
                    store.saveProfiles(profiles);
                    store.setSelectedProfileId(draft.id);
                    refreshServers(); refreshHome();
                    toast("Profile saved");
                })
                .setNeutralButton("Paste dnsl:// link", (d, w) -> showImportProfileDialog())
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void showImportProfileDialog() {
        EditText input = new EditText(this);
        input.setHint("dnsl://masterdns?domain=…&key=…&resolvers=8.8.8.8,1.1.1.1");
        input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        input.setMinLines(3);
        new AppDialog.Builder(this)
                .setTitle("Import DNS Profile")
                .setView(input)
                .setPositiveButton("Import", (d, w) -> importTunnelLinks(input.getText().toString()))
                .setNeutralButton("From Clipboard", (d, w) -> {
                    ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
                    ClipData clip = cm.getPrimaryClip();
                    if (clip != null && clip.getItemCount() > 0)
                        importTunnelLinks(String.valueOf(clip.getItemAt(0).coerceToText(this)));
                    else toast("Clipboard is empty");
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private boolean importTunnelLinks(String textIn) {
        if (textIn == null) return false;
        int added = 0;
        for (String line : textIn.split("\\s+")) {
            DnsTunnel.Profile p = DnsTunnel.parseLink(line.trim());
            if (p != null && p.validate() == null) {
                profiles.add(p);
                store.setSelectedProfileId(p.id);
                added++;
            }
        }
        if (added == 0) return false;
        store.saveProfiles(profiles);
        store.setConnectMode("dns");
        refreshModeUi(); refreshServers(); refreshHome();
        toast("Imported " + added + " DNS profile(s)");
        return true;
    }

    private void testProfile(DnsTunnel.Profile p) {
        String invalid = p.validate();
        if (invalid != null) { toast(invalid); return; }
        if (anyRunning()) { toast("Disconnect first, then test"); return; }
        toast("Testing " + p.domain + " … (can take up to a minute)");
        new Thread(() -> {
            TunnelEngine engine = new TunnelEngine();
            String result;
            try {
                engine.start(this, p, DnsTunnel.TUNNEL_SOCKS_PORT + 7, null, 60);
                result = "✓ Tunnel is up: local SOCKS5 answered for " + p.domain
                        + " via " + p.resolverList().size() + " resolver(s).";
            } catch (Exception e) {
                result = "✗ Test failed: " + e.getMessage();
            } finally {
                engine.stop();
            }
            final String msg = result;
            handler.post(() -> new AppDialog.Builder(this)
                    .setTitle("Connection test")
                    .setMessage(msg)
                    .setPositiveButton("OK", null).show());
        }).start();
    }

    // ---------- scanner ----------
    private volatile boolean scanCancelled = false;

    private void showScanner() {
        ScrollView scroll = new ScrollView(this);
        LinearLayout root = vbox();
        root.setPadding(dp(8), dp(8), dp(8), 0);
        scroll.addView(root);
        String[] types = {"DNS Resolver Scan", "Clean IP Scan"};
        final int[] typeSel = {0};
        TextView typeBtn = actionButton(types[0], false);
        root.addView(typeBtn);
        EditText input = dialogField(root,
                "Resolvers, one per line (empty = built-in list)", "", true);
        EditText sniIn = dialogField(root, "SNI for TLS probe (clean IP only)", "", false);
        sniIn.setVisibility(View.GONE);
        TextView progress = text("Choose a scan, then tap Start.", 12, MUTED, false);
        root.addView(progress, matchWrap(8));
        LinearLayout resultsBox = vbox();
        root.addView(resultsBox, matchWrap(6));
        final List<Scanner.Result> results = new ArrayList<>();

        typeBtn.setOnClickListener(v -> new AppDialog.Builder(this)
                .setTitle("Scan type")
                .setSingleChoiceItems(types, typeSel[0], (d, which) -> {
                    typeSel[0] = which;
                    typeBtn.setText(types[which]);
                    boolean ip = which == 1;
                    input.setHint(ip ? "IPs or CIDR, e.g. 104.16.0.0/24 (max 1024)"
                            : "Resolvers, one per line (empty = built-in list)");
                    sniIn.setVisibility(ip ? View.VISIBLE : View.GONE);
                    d.dismiss();
                }).setNegativeButton("Cancel", null).show());

        AppDialog dialog = new AppDialog.Builder(this)
                .setTitle("Scanner")
                .setView(scroll)
                .setPositiveButton("Start", null)
                .setNeutralButton("Copy results", null)
                .setNegativeButton("Close", (d, w) -> scanCancelled = true)
                .create();
        dialog.setOnShowListener(d -> {
            dialog.getButton(AppDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
                scanCancelled = false;
                results.clear();
                resultsBox.removeAllViews();
                boolean ipScan = typeSel[0] == 1;
                List<String> targets;
                if (ipScan) {
                    targets = Scanner.expandTargets(input.getText().toString(), 1024);
                    if (targets.isEmpty()) { toast("Enter IPs or a CIDR range"); return; }
                } else {
                    String raw = input.getText().toString().trim();
                    targets = raw.isEmpty()
                            ? new ArrayList<>(java.util.Arrays.asList(Scanner.DEFAULT_RESOLVERS))
                            : Scanner.expandTargets(raw, 256);
                }
                String sni = sniIn.getText().toString().trim();
                progress.setText("Scanning 0/" + targets.size() + " …");
                ExecutorService pool = Executors.newFixedThreadPool(16);
                AtomicInteger done = new AtomicInteger();
                for (String target : targets) {
                    pool.execute(() -> {
                        if (scanCancelled) return;
                        Scanner.Result r = ipScan
                                ? Scanner.probeIp(target, 443, sni, 3000)
                                : Scanner.probeResolver(target, "example.com", 2500);
                        synchronized (results) { results.add(r); }
                        int n = done.incrementAndGet();
                        handler.post(() -> {
                            progress.setText(scanCancelled ? "Cancelled"
                                    : "Scanning " + n + "/" + targets.size() + " …");
                            if (n == targets.size() && !scanCancelled) {
                                progress.setText("Done: " + countOk(results) + " working of "
                                        + targets.size() + (ipScan ? "" : " — tap a result to use it as resolver"));
                                renderScanResults(resultsBox, results, ipScan);
                            }
                        });
                    });
                }
                pool.shutdown();
            });
            dialog.getButton(AppDialog.BUTTON_NEUTRAL).setOnClickListener(v -> {
                if (results.isEmpty()) { toast("No results yet"); return; }
                StringBuilder b = new StringBuilder();
                synchronized (results) {
                    List<Scanner.Result> sorted = sortedResults(results);
                    for (Scanner.Result r : sorted)
                        b.append(r.target).append("  ")
                         .append(r.ok() ? r.latencyMs + "ms" : "timeout")
                         .append("  ").append(r.note).append("\n");
                }
                ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
                cm.setPrimaryClip(ClipData.newPlainText("scan", b.toString()));
                toast("Results copied");
            });
        });
        dialog.show();
    }

    private int countOk(List<Scanner.Result> results) {
        int n = 0;
        synchronized (results) { for (Scanner.Result r : results) if (r.ok()) n++; }
        return n;
    }

    private List<Scanner.Result> sortedResults(List<Scanner.Result> results) {
        List<Scanner.Result> sorted;
        synchronized (results) { sorted = new ArrayList<>(results); }
        Collections.sort(sorted, (a, b) -> {
            long la = a.ok() ? a.latencyMs : Long.MAX_VALUE;
            long lb = b.ok() ? b.latencyMs : Long.MAX_VALUE;
            return Long.compare(la, lb);
        });
        return sorted;
    }

    private void renderScanResults(LinearLayout box, List<Scanner.Result> results, boolean ipScan) {
        box.removeAllViews();
        for (Scanner.Result r : sortedResults(results)) {
            LinearLayout row = hbox();
            row.setPadding(dp(10), dp(8), dp(10), dp(8));
            row.setBackground(rounded(CARD_SOFT, 12));
            row.addView(text(r.target, 13, TEXT, true), weighted());
            row.addView(text(r.ok() ? r.latencyMs + "ms" : "timeout", 12,
                    r.ok() ? TEAL : RED, true));
            LinearLayout.LayoutParams lp = matchWrap(4);
            box.addView(row, lp);
            TextView note = text(r.note, 10, MUTED, false);
            note.setPadding(dp(10), 0, dp(10), dp(2));
            box.addView(note);
            if (!ipScan && r.ok()) {
                row.setOnClickListener(v -> {
                    DnsTunnel.Profile p = selectedProfile();
                    if (p == null) { toast("Add a DNS profile first"); return; }
                    if (!p.resolverList().contains(r.target)) {
                        p.resolvers = (p.resolvers.trim().isEmpty() ? "" : p.resolvers.trim() + "\n")
                                + r.target;
                        store.saveProfiles(profiles);
                        refreshServers();
                    }
                    toast(r.target + " added to profile " + p.name);
                });
            }
        }
    }

    // ---------- per-app picker ----------
    private void showAppPicker() {
        toast("Loading apps…");
        new Thread(() -> {
            PackageManager pm = getPackageManager();
            List<ApplicationInfo> apps = new ArrayList<>();
            for (ApplicationInfo ai : pm.getInstalledApplications(0)) {
                if (ai.packageName.equals(getPackageName())) continue;
                if (pm.getLaunchIntentForPackage(ai.packageName) == null) continue;
                apps.add(ai);
            }
            Collections.sort(apps, (a, b) -> String.CASE_INSENSITIVE_ORDER.compare(
                    String.valueOf(pm.getApplicationLabel(a)),
                    String.valueOf(pm.getApplicationLabel(b))));
            handler.post(() -> showAppPickerDialog(pm, apps));
        }).start();
    }

    private void showAppPickerDialog(PackageManager pm, List<ApplicationInfo> apps) {
        Set<String> selected = new HashSet<>(store.perAppPackages());
        LinearLayout root = vbox();
        EditText search = new EditText(this);
        search.setHint("Search apps");
        root.addView(search);
        ScrollView scroll = new ScrollView(this);
        LinearLayout list = vbox();
        scroll.addView(list);
        root.addView(scroll, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(420)));

        Runnable render = () -> {
            list.removeAllViews();
            String q = search.getText().toString().trim().toLowerCase(Locale.US);
            for (ApplicationInfo ai : apps) {
                String label = String.valueOf(pm.getApplicationLabel(ai));
                if (!q.isEmpty() && !label.toLowerCase(Locale.US).contains(q)
                        && !ai.packageName.toLowerCase(Locale.US).contains(q)) continue;
                LinearLayout row = hbox();
                row.setPadding(dp(8), dp(8), dp(8), dp(8));
                try {
                    Drawable icon = pm.getApplicationIcon(ai);
                    ImageView iv = new ImageView(this);
                    iv.setImageDrawable(icon);
                    row.addView(iv, new LinearLayout.LayoutParams(dp(34), dp(34)));
                } catch (Exception ignored) {}
                LinearLayout texts = vbox();
                texts.setPadding(dp(10), 0, 0, 0);
                texts.addView(text(label, 13, TEXT, false));
                texts.addView(text(ai.packageName, 10, MUTED, false));
                row.addView(texts, weighted());
                boolean on = selected.contains(ai.packageName);
                TextView check = text(on ? "☑" : "☐", 20, on ? TEXT : MUTED, false);
                row.addView(check);
                row.setOnClickListener(v -> {
                    if (selected.contains(ai.packageName)) selected.remove(ai.packageName);
                    else selected.add(ai.packageName);
                    boolean now = selected.contains(ai.packageName);
                    check.setText(now ? "☑" : "☐");
                    check.setTextColor(now ? TEXT : MUTED);
                });
                list.addView(row);
            }
        };
        render.run();
        search.addTextChangedListener(new android.text.TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) {}
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) { render.run(); }
            @Override public void afterTextChanged(android.text.Editable s) {}
        });

        new AppDialog.Builder(this)
                .setTitle("Select apps (" + selected.size() + " selected)")
                .setView(root)
                .setPositiveButton("Save", (d, w) -> {
                    store.savePerAppPackages(selected);
                    toast(selected.size() + " app(s) selected");
                    rebuildSettingsTab();
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    /** Rebuild settings page so counts/values refresh. */
    private void rebuildSettingsTab() {
        FrameLayout parent = (FrameLayout) pages[3].getParent();
        int index = parent.indexOfChild(pages[3]);
        parent.removeView(pages[3]);
        pages[3] = page(buildSettings());
        pages[3].setVisibility(currentTab == 3 ? View.VISIBLE : View.GONE);
        parent.addView(pages[3], index, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
    }

    // ---------- logs ----------
    private void showLogs() {
        TextView tv = text(AppLog.dump(), 11, TEXT, false);
        tv.setTypeface(Typeface.MONOSPACE);
        tv.setPadding(dp(12), dp(12), dp(12), dp(12));
        tv.setTextIsSelectable(true);
        ScrollView scroll = new ScrollView(this);
        scroll.addView(tv);
        scroll.post(() -> scroll.fullScroll(View.FOCUS_DOWN));
        new AppDialog.Builder(this)
                .setTitle("Logs")
                .setView(scroll)
                .setPositiveButton("Copy", (d, w) -> {
                    ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
                    cm.setPrimaryClip(ClipData.newPlainText("logs", AppLog.dump()));
                    toast("Logs copied");
                })
                .setNeutralButton("Clear", (d, w) -> AppLog.clear())
                .setNegativeButton("Close", null)
                .show();
    }

    // ---------- server actions ----------
    private void showServerMenu(final int idx) {
        if (idx < 0 || idx >= servers.size()) return;
        LinkParser.Server s = servers.get(idx);
        String[] items = {"Select", "Real delay test", "Copy link", "Share link",
                "Show QR code", "Edit", "Duplicate", "Delete"};
        new AppDialog.Builder(this)
                .setTitle(s.name)
                .setItems(items, (d, which) -> {
                    switch (which) {
                        case 0:
                            store.setSelected(idx); refreshServers(); refreshHome(); break;
                        case 1: realDelayTest(idx); break;
                        case 2: {
                            ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
                            cm.setPrimaryClip(ClipData.newPlainText("config", s.raw));
                            toast("Config link copied");
                            break;
                        }
                        case 3: {
                            Intent send = new Intent(Intent.ACTION_SEND);
                            send.setType("text/plain");
                            send.putExtra(Intent.EXTRA_TEXT, s.raw);
                            startActivity(Intent.createChooser(send, "Share config"));
                            break;
                        }
                        case 4: showQr(s); break;
                        case 5: editServer(idx); break;
                        case 6: {
                            LinkParser.Server copy = new LinkParser.Server(
                                    s.name + " (copy)", s.protocol, s.host, s.port,
                                    s.outboundJson, s.raw);
                            copy.source = "manual";
                            copy.encryption = s.encryption;
                            servers.add(idx + 1, copy);
                            store.saveServers(servers);
                            expanded.add("manual");
                            store.saveExpandedGroups(expanded);
                            refreshServers();
                            toast("Duplicated to Manual Configs");
                            break;
                        }
                        case 7: {
                            servers.remove(idx);
                            store.saveServers(servers);
                            if (store.selected() >= servers.size())
                                store.setSelected(Math.max(0, servers.size() - 1));
                            refreshServers(); refreshHome();
                            toast("Server deleted");
                            break;
                        }
                    }
                })
                .show();
    }

    private static volatile boolean coreEnvReady = false;

    private void ensureCoreEnv() throws Exception {
        if (coreEnvReady) return;
        java.io.File dir = getFilesDir();
        for (String name : new String[]{"geoip.dat", "geosite.dat"}) {
            java.io.File dest = new java.io.File(dir, name);
            if (!dest.exists() || dest.length() == 0) {
                try (InputStream in = getAssets().open(name);
                     java.io.FileOutputStream out = new java.io.FileOutputStream(dest)) {
                    byte[] buf = new byte[65536]; int r;
                    while ((r = in.read(buf)) > 0) out.write(buf, 0, r);
                }
            }
        }
        libv2ray.Libv2ray.initCoreEnv(dir.getAbsolutePath(), "");
        coreEnvReady = true;
    }

    /**
     * Real delay for one server WITHOUT needing the VPN connected: a
     * temporary core instance measures an HTTPS request through that
     * server's outbound (like v2rayNG). Test URLs are tried in order;
     * failure keeps the reason instead of failing silently.
     * Returns delay ms; throws with the last error when all URLs fail.
     */
    private long measureRealDelay(LinkParser.Server s, boolean useRunningCore) throws Exception {
        String config = null;
        Exception last = null;
        for (String url : ConfigBuilder.DELAY_TEST_URLS) {
            try {
                if (useRunningCore) return VpnSvc.instance.measureDelay(url);
                if (config == null) {
                    ensureCoreEnv();
                    config = ConfigBuilder.probeConfig(s.outboundJson, store.options());
                }
                long d = libv2ray.Libv2ray.measureOutboundDelay(config, url);
                if (d >= 0) return d;
                last = new Exception("no answer from " + url);
            } catch (Exception e) {
                last = e;
                AppLog.add("Real delay " + s.name + " via " + url + " failed: "
                        + (e.getMessage() != null ? e.getMessage() : e.toString()));
            }
        }
        throw last != null ? last : new Exception("real delay test failed");
    }

    private boolean isConnectedServer(int idx) {
        return VpnSvc.running && VpnSvc.instance != null && !servers.isEmpty()
                && idx == Math.min(store.selected(), servers.size() - 1);
    }

    private void realDelayTest(final int idx) {
        if (idx < 0 || idx >= servers.size()) return;
        LinkParser.Server s = servers.get(idx);
        if (s.ping == -2) { toast("Already testing " + s.name + "…"); return; }
        s.ping = -2;
        refreshServers();
        toast("Testing real delay: " + s.name + "…");
        boolean useRunning = isConnectedServer(idx);
        new Thread(() -> {
            long delay = -1;
            String error = "";
            try {
                delay = measureRealDelay(s, useRunning);
            } catch (Exception e) {
                error = e.getMessage() != null ? e.getMessage() : e.toString();
            }
            final long fDelay = delay;
            final String fError = error;
            handler.post(() -> {
                if (fDelay >= 0) {
                    s.ping = fDelay;
                    store.saveServers(servers);
                    refreshServers(); refreshHome();
                    toast("Real delay " + s.name + ": " + fDelay + " ms");
                    AppLog.add("Real delay " + s.name + ": " + fDelay + " ms");
                } else {
                    s.ping = -3;
                    store.saveServers(servers);
                    refreshServers(); refreshHome();
                    String shown = LinkParser.describeCoreError(fError);
                    if (shown.equals(fError)) shown = ConfigBuilder.describeDelayError(fError);
                    toast("Real delay failed " + s.name + ": " + shown);
                    AppLog.add("Real delay failed " + s.name + ": " + fError);
                }
            });
        }).start();
    }

    /** Real delay for all servers (long-press Ping All), 4 at a time. */
    private void realDelayAll() {
        if (pingAllRunning) return;
        if (servers.isEmpty()) { toast("Add a server first"); return; }
        pingAllRunning = true;
        final int total = servers.size();
        final AtomicInteger done = new AtomicInteger(0);
        for (LinkParser.Server s : servers) s.ping = -2;
        pingAllBtn.setText("Real delay… 0/" + total);
        pingAllBtn.setAlpha(0.6f);
        refreshServers();
        toast("Real delay test for all servers…");
        ExecutorService pool = Executors.newFixedThreadPool(4);
        for (int i = 0; i < servers.size(); i++) {
            final int idx = i;
            final LinkParser.Server s = servers.get(i);
            final boolean useRunning = isConnectedServer(idx);
            pool.execute(() -> {
                long r;
                try {
                    r = measureRealDelay(s, useRunning);
                } catch (Exception e) {
                    r = -3;
                    AppLog.add("Real delay failed " + s.name + ": "
                            + (e.getMessage() != null ? e.getMessage() : e.toString()));
                }
                final long fr = r;
                handler.post(() -> {
                    s.ping = fr;
                    int d = done.incrementAndGet();
                    if (d < total) {
                        pingAllBtn.setText("Real delay… " + d + "/" + total);
                    } else {
                        pingAllRunning = false;
                        pingAllBtn.setText("⚡ Ping All");
                        pingAllBtn.setAlpha(1f);
                        store.saveServers(servers);
                        int ok = 0; long best = Long.MAX_VALUE; String bestName = "";
                        for (LinkParser.Server sv : servers)
                            if (sv.ping >= 0) { ok++; if (sv.ping < best) { best = sv.ping; bestName = sv.name; } }
                        toast(ok > 0 ? "Real delay done: " + ok + "/" + total
                                        + " working · fastest " + bestName + " (" + best + "ms)"
                                : "Real delay done: no server answered (see Settings ← View logs)");
                        AppLog.add("Real delay all: " + ok + "/" + total + " working");
                    }
                    refreshServers();
                    refreshHome();
                });
            });
        }
        pool.shutdown();
    }

    private void showQr(LinkParser.Server s) {
        try {
            com.google.zxing.qrcode.QRCodeWriter writer = new com.google.zxing.qrcode.QRCodeWriter();
            com.google.zxing.common.BitMatrix matrix = writer.encode(s.raw,
                    com.google.zxing.BarcodeFormat.QR_CODE, 640, 640);
            Bitmap bmp = Bitmap.createBitmap(640, 640, Bitmap.Config.RGB_565);
            for (int x = 0; x < 640; x++)
                for (int y = 0; y < 640; y++)
                    bmp.setPixel(x, y, matrix.get(x, y) ? Color.BLACK : Color.WHITE);
            ImageView iv = new ImageView(this);
            iv.setImageBitmap(bmp);
            iv.setPadding(dp(16), dp(16), dp(16), dp(16));
            new AppDialog.Builder(this)
                    .setTitle(s.name)
                    .setView(iv)
                    .setPositiveButton("Copy link", (d, w) -> {
                        ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
                        cm.setPrimaryClip(ClipData.newPlainText("config", s.raw));
                        toast("Config link copied");
                    })
                    .setNegativeButton("Close", null)
                    .show();
        } catch (Exception e) {
            toast("QR failed: " + e.getMessage());
        }
    }

    private void editServer(final int idx) {
        LinkParser.Server s = servers.get(idx);
        LinearLayout root = vbox();
        root.setPadding(dp(8), dp(8), dp(8), 0);
        EditText nameInput = new EditText(this);
        nameInput.setHint("Name");
        nameInput.setText(s.name);
        root.addView(nameInput);
        EditText linkInput = new EditText(this);
        linkInput.setHint("Config link");
        linkInput.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        linkInput.setText(s.raw);
        root.addView(linkInput);
        new AppDialog.Builder(this)
                .setTitle("Edit server")
                .setView(root)
                .setPositiveButton("Save", (d, w) -> {
                    String link = linkInput.getText().toString().trim();
                    try {
                        LinkParser.Server parsed = LinkParser.parse(link);
                        if (parsed == null) { toast("Invalid config link"); return; }
                        String name = nameInput.getText().toString().trim();
                        if (!name.isEmpty()) parsed.name = name;
                        parsed.source = s.source;
                        parsed.ping = s.ping;
                        servers.set(idx, parsed);
                        store.saveServers(servers);
                        refreshServers(); refreshHome();
                        toast("Server updated");
                    } catch (Exception e) {
                        toast("Invalid config link: " + e.getMessage());
                    }
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    // ---------- import from file ----------
    private void importFromFile() {
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("text/*");
        try {
            startActivityForResult(intent, REQ_FILE);
        } catch (Exception e) {
            toast("No file picker available");
        }
    }

    private void readImportedFile(Uri uri) {
        new Thread(() -> {
            try {
                StringBuilder body = new StringBuilder();
                try (InputStream in = getContentResolver().openInputStream(uri);
                     BufferedReader br = new BufferedReader(new InputStreamReader(in, "UTF-8"))) {
                    String line;
                    while ((line = br.readLine()) != null) body.append(line).append("\n");
                }
                String content = body.toString().trim();
                handler.post(() -> {
                    if (content.startsWith("http://") || content.startsWith("https://")) {
                        // File contains a subscription link: add it as a subscription.
                        Store.Subscription sub = new Store.Subscription(
                                "sub_" + UUID.randomUUID().toString().substring(0, 8),
                                Store.nameFromUrl(content), content);
                        subs.add(sub);
                        store.saveSubscriptions(subs);
                        refreshSubs();
                        fetchSubscription(sub, null, false);
                        toast("Subscription added from file");
                    } else {
                        importLinks(content);
                    }
                });
            } catch (Exception e) {
                handler.post(() -> toast("Import failed: " + e.getMessage()));
            }
        }).start();
    }
}
