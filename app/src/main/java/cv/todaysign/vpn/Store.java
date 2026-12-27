package cv.todaysign.vpn;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONObject;

import java.net.URL;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

public class Store {
    private final SharedPreferences prefs;

    public static class Subscription {
        public String id, name, url;
        public long total, used, expire, updatedAt;

        public Subscription(String id, String name, String url) {
            this.id = id; this.name = name; this.url = url;
        }
    }

    public Store(Context ctx) {
        prefs = ctx.getSharedPreferences("todaysign_vpn", Context.MODE_PRIVATE);
        migrateV1();
    }

    /** v1 had a single subscription (sub_url + servers with source="subscription").
     *  Convert it into the first entry of the subscriptions list, keeping its servers. */
    private void migrateV1() {
        if (prefs.contains("subscriptions")) return;
        String subId = "sub_" + UUID.randomUUID().toString().substring(0, 8);
        String[] migrated = migrateV1Json(prefs.getString("servers", "[]"),
                prefs.getString("sub_url", ""), prefs.getLong("sub_total", 0),
                prefs.getLong("sub_used", 0), prefs.getLong("sub_expire", 0), subId);
        prefs.edit().putString("subscriptions", migrated[0])
                .putString("servers", migrated[1]).apply();
    }

    /** Pure migration: returns {subscriptionsJson, serversJson}. */
    public static String[] migrateV1Json(String serversJson, String oldUrl,
                                         long total, long used, long expire, String subId) {
        boolean hasSubServers = false;
        JSONArray arr;
        try {
            arr = new JSONArray(serversJson == null ? "[]" : serversJson);
            for (int i = 0; i < arr.length(); i++) {
                if ("subscription".equals(arr.getJSONObject(i).optString("source"))) {
                    hasSubServers = true;
                    break;
                }
            }
        } catch (Exception e) {
            arr = new JSONArray();
        }
        if ((oldUrl == null || oldUrl.isEmpty()) && !hasSubServers)
            return new String[]{"[]", arr.toString()};
        try {
            JSONObject o = new JSONObject();
            o.put("id", subId);
            o.put("name", (oldUrl == null || oldUrl.isEmpty())
                    ? "Subscription" : nameFromUrl(oldUrl));
            o.put("url", oldUrl == null ? "" : oldUrl);
            o.put("total", total); o.put("used", used);
            o.put("expire", expire); o.put("updatedAt", 0);
            JSONArray subs = new JSONArray();
            subs.put(o);
            for (int i = 0; i < arr.length(); i++) {
                JSONObject sv = arr.getJSONObject(i);
                if ("subscription".equals(sv.optString("source"))) sv.put("source", subId);
            }
            return new String[]{subs.toString(), arr.toString()};
        } catch (Exception e) {
            return new String[]{"[]", arr.toString()};
        }
    }

    public static String nameFromUrl(String url) {
        try {
            String host = new URL(url.trim()).getHost();
            if (host != null && !host.isEmpty()) return host;
        } catch (Exception ignored) {}
        return "Subscription";
    }

    public List<Subscription> loadSubscriptions() {
        List<Subscription> out = new ArrayList<>();
        try {
            JSONArray arr = new JSONArray(prefs.getString("subscriptions", "[]"));
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.getJSONObject(i);
                Subscription s = new Subscription(o.optString("id"), o.optString("name"),
                        o.optString("url"));
                s.total = o.optLong("total"); s.used = o.optLong("used");
                s.expire = o.optLong("expire"); s.updatedAt = o.optLong("updatedAt");
                out.add(s);
            }
        } catch (Exception ignored) {}
        return out;
    }

    public void saveSubscriptions(List<Subscription> subs) {
        try {
            JSONArray arr = new JSONArray();
            for (Subscription s : subs) {
                JSONObject o = new JSONObject();
                o.put("id", s.id); o.put("name", s.name); o.put("url", s.url);
                o.put("total", s.total); o.put("used", s.used);
                o.put("expire", s.expire); o.put("updatedAt", s.updatedAt);
                arr.put(o);
            }
            prefs.edit().putString("subscriptions", arr.toString()).apply();
        } catch (Exception ignored) {}
    }

    public List<LinkParser.Server> loadServers() {
        List<LinkParser.Server> out = new ArrayList<>();
        try {
            JSONArray arr = new JSONArray(prefs.getString("servers", "[]"));
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.getJSONObject(i);
                LinkParser.Server s = new LinkParser.Server(
                        o.optString("name"), o.optString("protocol"), o.optString("host"),
                        o.optInt("port"), o.optString("outbound"), o.optString("raw"));
                s.source = o.optString("source", "manual");
                s.encryption = o.has("encryption")
                        ? LinkParser.normalizeEncryption(o.optString("encryption"))
                        : LinkParser.encryptionFromOutbound(s.outboundJson);
                out.add(s);
            }
        } catch (Exception ignored) {}
        return out;
    }

    public void saveServers(List<LinkParser.Server> servers) {
        try {
            JSONArray arr = new JSONArray();
            for (LinkParser.Server s : servers) {
                JSONObject o = new JSONObject();
                o.put("name", s.name); o.put("protocol", s.protocol); o.put("host", s.host);
                o.put("port", s.port); o.put("outbound", s.outboundJson);
                o.put("raw", s.raw); o.put("source", s.source);
                o.put("encryption", LinkParser.normalizeEncryption(s.encryption));
                arr.put(o);
            }
            prefs.edit().putString("servers", arr.toString()).apply();
        } catch (Exception ignored) {}
    }

    public int selected() { return prefs.getInt("selected", 0); }
    public void setSelected(int i) { prefs.edit().putInt("selected", i).apply(); }

    // ---- v1.2 UI settings ----
    public boolean autoUpdateSubs() { return prefs.getBoolean("auto_update_subs", false); }
    public void setAutoUpdateSubs(boolean v) { prefs.edit().putBoolean("auto_update_subs", v).apply(); }
    public boolean sortByPing() { return prefs.getBoolean("sort_by_ping", false); }
    public void setSortByPing(boolean v) { prefs.edit().putBoolean("sort_by_ping", v).apply(); }

    /** Expanded server groups; null when never saved (caller picks a default). */
    public java.util.Set<String> expandedGroups() {
        if (!prefs.contains("expanded_groups")) return null;
        java.util.Set<String> out = new java.util.HashSet<>();
        String raw = prefs.getString("expanded_groups", "");
        if (raw != null && !raw.isEmpty())
            for (String g : raw.split("\n")) if (!g.isEmpty()) out.add(g);
        return out;
    }

    public void saveExpandedGroups(java.util.Set<String> groups) {
        StringBuilder b = new StringBuilder();
        for (String g : groups) { if (b.length() > 0) b.append("\n"); b.append(g); }
        prefs.edit().putString("expanded_groups", b.toString()).apply();
    }

    // ---- v1.3 settings (v2rayNG-style options) ----
    public String getStr(String k, String def) { return prefs.getString(k, def); }
    public void setStr(String k, String v) { prefs.edit().putString(k, v).apply(); }
    public boolean getBool(String k, boolean def) { return prefs.getBoolean(k, def); }
    public void setBool(String k, boolean v) { prefs.edit().putBoolean(k, v).apply(); }
    public int getInt(String k, int def) { return prefs.getInt(k, def); }
    public void setInt(String k, int v) { prefs.edit().putInt(k, v).apply(); }

    public ConfigBuilder.Options options() {
        ConfigBuilder.Options o = new ConfigBuilder.Options();
        o.routingMode = getStr("routing_mode", o.routingMode);
        o.customDirectDomains = getStr("custom_direct_domains", "");
        o.customDirectIps = getStr("custom_direct_ips", "");
        o.remoteDns = getStr("remote_dns", o.remoteDns);
        o.domesticDns = getStr("domestic_dns", o.domesticDns);
        o.sniffing = getBool("sniffing", true);
        o.fakeDns = getBool("fakedns", false);
        o.socksPort = getInt("socks_port", 10808);
        o.httpPort = getInt("http_port", 10809);
        o.allowLan = getBool("allow_lan", false);
        o.mux = getBool("mux", false);
        o.muxConcurrency = getInt("mux_concurrency", 8);
        o.fragment = getBool("fragment", false);
        o.fragmentPackets = getStr("fragment_packets", "tlshello");
        o.fragmentLength = getStr("fragment_length", "100-200");
        o.fragmentInterval = getStr("fragment_interval", "10-20");
        o.logLevel = getStr("log_level", "warning");
        return o;
    }

    /** Per-app proxy: mode off|only|bypass + selected package names. */
    public String perAppMode() { return getStr("per_app_mode", "off"); }
    public java.util.Set<String> perAppPackages() {
        java.util.Set<String> out = new java.util.HashSet<>();
        String raw = getStr("per_app_packages", "");
        if (!raw.isEmpty()) for (String p : raw.split("\n")) if (!p.isEmpty()) out.add(p);
        return out;
    }
    public void savePerAppPackages(java.util.Set<String> pkgs) {
        StringBuilder b = new StringBuilder();
        for (String p : pkgs) { if (b.length() > 0) b.append("\n"); b.append(p); }
        setStr("per_app_packages", b.toString());
    }

    public boolean startOnBoot() { return getBool("start_on_boot", false); }
    public boolean speedInNotification() { return getBool("speed_notification", true); }
    public boolean wasConnected() { return getBool("was_connected", false); }
    public void setWasConnected(boolean v) { setBool("was_connected", v); }
    public void saveLastConnection(String outbound, String name) {
        prefs.edit().putString("last_outbound", outbound).putString("last_name", name).apply();
    }
    public String lastOutbound() { return getStr("last_outbound", ""); }

    // ---- v1.4 DNS tunnel ----
    public String connectMode() { return getStr("connect_mode", "v2ray"); } // v2ray | dns
    public void setConnectMode(String m) { setStr("connect_mode", m); }
    public String selectedProfileId() { return getStr("selected_profile", ""); }
    public void setSelectedProfileId(String id) { setStr("selected_profile", id); }
    public java.util.List<DnsTunnel.Profile> loadProfiles() {
        java.util.List<DnsTunnel.Profile> out = new java.util.ArrayList<>();
        try {
            org.json.JSONArray arr = new org.json.JSONArray(getStr("dns_profiles", "[]"));
            for (int i = 0; i < arr.length(); i++)
                out.add(DnsTunnel.Profile.fromJson(arr.getJSONObject(i)));
        } catch (Exception ignored) {}
        return out;
    }
    public void saveProfiles(java.util.List<DnsTunnel.Profile> profiles) {
        try {
            org.json.JSONArray arr = new org.json.JSONArray();
            for (DnsTunnel.Profile pr : profiles) arr.put(pr.toJson());
            setStr("dns_profiles", arr.toString());
        } catch (Exception ignored) {}
    }
    public String lastName() { return getStr("last_name", ""); }
}
