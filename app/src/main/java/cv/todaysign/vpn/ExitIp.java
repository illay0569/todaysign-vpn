package cv.todaysign.vpn;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Public IP + geolocation lookup.
 *
 * Exit IP (v1.7): requested ONLY through the local SOCKS5 proxy of the
 * active tunnel, so it exits through the VPN server.
 * Real IP (v1.15): while disconnected, Home shows the device's real
 * location, detected with a direct HTTPS request (ipinfo.io, then
 * ipapi.co). That necessarily reveals the public IP to that lookup
 * service — same as opening any website — and is only done while no
 * tunnel is running, on app open and after disconnect.
 */
public final class ExitIp {

    public static final class Info {
        public final String ip;
        public final String country;
        public final String countryCode;
        public final String city;
        public final double lat, lon;
        public final boolean hasLocation;

        Info(String ip, String country, String countryCode, String city,
             double lat, double lon, boolean hasLocation) {
            this.ip = ip; this.country = country; this.countryCode = countryCode;
            this.city = city; this.lat = lat; this.lon = lon;
            this.hasLocation = hasLocation;
        }

        /** "🇩🇪 Germany · Frankfurt" (flag/city omitted when unknown). */
        public String label() {
            StringBuilder b = new StringBuilder();
            String flag = flagEmoji(countryCode);
            if (!flag.isEmpty()) b.append(flag).append(' ');
            if (country != null && !country.isEmpty()) b.append(country);
            else if (countryCode != null && !countryCode.isEmpty()) b.append(countryCode);
            if (city != null && !city.isEmpty()) {
                if (b.length() > 0 && b.charAt(b.length() - 1) != ' ') b.append(" · ");
                b.append(city);
            }
            return b.toString().trim();
        }
    }

    private ExitIp() {}

    public static String flagEmoji(String countryCode) {
        if (countryCode == null || countryCode.length() != 2) return "";
        String cc = countryCode.toUpperCase(java.util.Locale.US);
        char a = cc.charAt(0), b = cc.charAt(1);
        if (a < 'A' || a > 'Z' || b < 'A' || b > 'Z') return "";
        return new String(Character.toChars(0x1F1E6 + (a - 'A')))
                + new String(Character.toChars(0x1F1E6 + (b - 'A')));
    }

    private static String strField(String json, String... keys) {
        for (String key : keys) {
            Matcher m = Pattern.compile(
                    "\"" + Pattern.quote(key) + "\"\\s*:\\s*\"([^\"]*)\"").matcher(json);
            if (m.find() && !m.group(1).isEmpty()) return unescape(m.group(1));
        }
        return "";
    }

    private static Double numField(String json, String... keys) {
        for (String key : keys) {
            Matcher m = Pattern.compile(
                    "\"" + Pattern.quote(key) + "\"\\s*:\\s*(-?\\d+(?:\\.\\d+)?)").matcher(json);
            if (m.find()) {
                try { return Double.parseDouble(m.group(1)); } catch (Exception ignored) {}
            }
        }
        return null;
    }

    private static String unescape(String s) {
        return s.replace("\\/", "/").replace("\\\"", "\"").replace("\\\\", "\\");
    }

    /**
     * Parse ip-api.com ({query,country,countryCode,city,lat,lon}) or
     * ipinfo.io ({ip,city,country:"DE",loc:"lat,lon"}) JSON. Null if no IP.
     */
    public static Info parse(String json) {
        if (json == null) return null;
        if (json.contains("\"status\":\"fail\"") || json.contains("\"status\": \"fail\""))
            return null;
        String ip = strField(json, "query", "ip");
        if (ip.isEmpty()) return null;
        String country = strField(json, "country_name", "country");
        String code = strField(json, "countryCode", "country_code");
        if (code.isEmpty() && country.length() == 2) { code = country; country = ""; }
        String city = strField(json, "city");
        Double lat = numField(json, "lat", "latitude");
        Double lon = numField(json, "lon", "longitude");
        if (lat == null || lon == null) {
            String loc = strField(json, "loc");
            int comma = loc.indexOf(',');
            if (comma > 0) {
                try {
                    lat = Double.parseDouble(loc.substring(0, comma).trim());
                    lon = Double.parseDouble(loc.substring(comma + 1).trim());
                } catch (Exception ignored) { lat = null; lon = null; }
            }
        }
        boolean has = lat != null && lon != null
                && lat >= -90 && lat <= 90 && lon >= -180 && lon <= 180;
        return new Info(ip, country, code.toUpperCase(java.util.Locale.US), city,
                has ? lat : 0, has ? lon : 0, has);
    }

    /**
     * Fetch exit info through the SOCKS5 proxy at 127.0.0.1:socksPort.
     * Tries ip-api.com, then ipinfo.io (one retry/fallback). Null on failure.
     */
    public static Info fetchViaSocks(int socksPort) {
        Info info = fetchOne(socksPort, "ip-api.com",
                "/json/?fields=status,country,countryCode,city,lat,lon,query");
        if (info != null) return info;
        return fetchOne(socksPort, "ipinfo.io", "/json");
    }

    /**
     * Fetch the REAL public IP + location directly (no tunnel). HTTPS only:
     * ipinfo.io first, then ipapi.co. Null on failure (offline etc.).
     * Callers must only use this while disconnected.
     */
    public static Info fetchDirect() {
        Info info = fetchDirectOne("https://ipinfo.io/json");
        if (info != null) return info;
        return fetchDirectOne("https://ipapi.co/json/");
    }

    private static Info fetchDirectOne(String url) {
        java.net.HttpURLConnection conn = null;
        try {
            conn = (java.net.HttpURLConnection) new java.net.URL(url).openConnection();
            conn.setConnectTimeout(6000);
            conn.setReadTimeout(8000);
            conn.setRequestProperty("User-Agent", "TodaySignVPN");
            conn.setRequestProperty("Accept", "application/json");
            if (conn.getResponseCode() != 200) return null;
            ByteArrayOutputStream body = new ByteArrayOutputStream();
            try (InputStream in = conn.getInputStream()) {
                byte[] buf = new byte[4096];
                int n;
                while ((n = in.read(buf)) > 0) {
                    body.write(buf, 0, n);
                    if (body.size() > 65536) break;
                }
            }
            return parse(body.toString("UTF-8"));
        } catch (Exception e) {
            return null;
        } finally {
            if (conn != null) conn.disconnect();
        }
    }

    private static Info fetchOne(int socksPort, String host, String path) {
        Socket socket = new Socket();
        try {
            socket.connect(new InetSocketAddress("127.0.0.1", socksPort), 5000);
            socket.setSoTimeout(8000);
            OutputStream out = socket.getOutputStream();
            InputStream in = socket.getInputStream();
            // SOCKS5 greeting: version 5, one method, no-auth.
            out.write(new byte[]{5, 1, 0});
            out.flush();
            byte[] greet = readFully(in, 2);
            if (greet == null || greet[0] != 5 || greet[1] != 0) return null;
            // CONNECT to host:80 by domain name (DNS resolves inside tunnel).
            byte[] hostBytes = host.getBytes(StandardCharsets.US_ASCII);
            ByteArrayOutputStream req = new ByteArrayOutputStream();
            req.write(new byte[]{5, 1, 0, 3, (byte) hostBytes.length});
            req.write(hostBytes);
            req.write(new byte[]{0, 80});
            out.write(req.toByteArray());
            out.flush();
            byte[] head = readFully(in, 4);
            if (head == null || head[0] != 5 || head[1] != 0) return null;
            int atyp = head[3] & 0xFF;
            int addrLen = atyp == 1 ? 4 : atyp == 4 ? 16 : -1;
            if (atyp == 3) {
                byte[] len = readFully(in, 1);
                if (len == null) return null;
                addrLen = len[0] & 0xFF;
            }
            if (addrLen < 0 || readFully(in, addrLen + 2) == null) return null;
            String http = "GET " + path + " HTTP/1.1\r\nHost: " + host
                    + "\r\nUser-Agent: TodaySignVPN\r\nAccept: application/json\r\n"
                    + "Connection: close\r\n\r\n";
            out.write(http.getBytes(StandardCharsets.US_ASCII));
            out.flush();
            ByteArrayOutputStream body = new ByteArrayOutputStream();
            byte[] buf = new byte[4096];
            int n;
            while ((n = in.read(buf)) > 0) {
                body.write(buf, 0, n);
                if (body.size() > 65536) break;
            }
            String response = body.toString("UTF-8");
            int split = response.indexOf("\r\n\r\n");
            if (split < 0) return null;
            if (!response.startsWith("HTTP/1.1 200") && !response.startsWith("HTTP/1.0 200"))
                return null;
            String json = response.substring(split + 4);
            // Minimal chunked-transfer decoding.
            if (response.toLowerCase(java.util.Locale.US).contains("transfer-encoding: chunked"))
                json = dechunk(json);
            return parse(json);
        } catch (Exception e) {
            return null;
        } finally {
            try { socket.close(); } catch (Exception ignored) {}
        }
    }

    private static byte[] readFully(InputStream in, int count) throws Exception {
        byte[] data = new byte[count];
        int off = 0;
        while (off < count) {
            int n = in.read(data, off, count - off);
            if (n < 0) return null;
            off += n;
        }
        return data;
    }

    private static String dechunk(String s) {
        StringBuilder out = new StringBuilder();
        int pos = 0;
        while (pos < s.length()) {
            int eol = s.indexOf("\r\n", pos);
            if (eol < 0) break;
            int size;
            try { size = Integer.parseInt(s.substring(pos, eol).trim(), 16); }
            catch (Exception e) { break; }
            if (size <= 0) break;
            int start = eol + 2;
            out.append(s, start, Math.min(s.length(), start + size));
            pos = start + size + 2;
        }
        return out.length() > 0 ? out.toString() : s;
    }
}
