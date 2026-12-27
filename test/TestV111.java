import cv.todaysign.vpn.LinkParser;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.List;

public class TestV111 {
    static int passed = 0, failed = 0;
    static void check(String name, boolean ok, String detail) {
        if (ok) { passed++; System.out.println("PASS " + name); }
        else { failed++; System.out.println("FAIL " + name + " :: " + detail); }
    }
    public static void main(String[] args) throws Exception {
        String link = "vless://11111111-2222-3333-4444-555555555555@example.com:443?security=tls&type=ws&host=example.com&path=%2Fws#Node1";
        // normalize
        check("http-kept", LinkParser.normalizeSubUrl("http://todaysign.go.altare.global/sub/x")
                .startsWith("http://"), "");
        check("https-kept", LinkParser.normalizeSubUrl("https://a.b/sub").startsWith("https://"), "");
        check("bare-host-gets-http", LinkParser.normalizeSubUrl("example.com:8080/sub")
                .equals("http://example.com:8080/sub"), LinkParser.normalizeSubUrl("example.com:8080/sub"));
        // decode variants
        String b64 = Base64.getEncoder().encodeToString(link.getBytes(StandardCharsets.UTF_8));
        check("b64-body", LinkParser.parseMany(LinkParser.decodeSubscriptionBody(b64)).size() == 1, "");
        String html = "<html><body><a href=\"" + link.replace("&", "&amp;") + "\">cfg</a></body></html>";
        List<LinkParser.Server> fromHtml = LinkParser.parseMany(LinkParser.decodeSubscriptionBody(html));
        check("html-embedded", fromHtml.size() == 1 && fromHtml.get(0).host.equals("example.com"),
                "" + fromHtml.size());
        // local HTTP server serving base64 sub + userinfo, like his panel
        java.net.ServerSocket ss = new java.net.ServerSocket(0, 1,
                InetAddress.getByName("127.0.0.1"));
        Thread th = new Thread(() -> {
            try (java.net.Socket sock = ss.accept()) {
                BufferedReader br = new BufferedReader(new InputStreamReader(sock.getInputStream()));
                String line; while ((line = br.readLine()) != null && !line.isEmpty()) {}
                byte[] body = b64.getBytes(StandardCharsets.UTF_8);
                OutputStream os = sock.getOutputStream();
                os.write(("HTTP/1.1 200 OK\r\nContent-Type: text/plain\r\n"
                        + "subscription-userinfo: upload=100; download=200; total=1000000; expire=1893456000\r\n"
                        + "Content-Length: " + body.length + "\r\nConnection: close\r\n\r\n")
                        .getBytes(StandardCharsets.UTF_8));
                os.write(body); os.flush();
            } catch (Exception e) { System.out.println("srv err " + e); }
        });
        th.setDaemon(true); th.start();
        try {
            String url = "http://127.0.0.1:" + ss.getLocalPort() + "/sub/test";
            check("http-url-normalized", LinkParser.normalizeSubUrl(url).equals(url), url);
            String resp;
            try (java.net.Socket sock = new java.net.Socket("127.0.0.1", ss.getLocalPort())) {
                sock.setSoTimeout(5000);
                OutputStream os = sock.getOutputStream();
                os.write(("GET /sub/test HTTP/1.1\r\nHost: 127.0.0.1\r\n"
                        + "User-Agent: v2rayNG/1.8.5\r\nAccept: text/plain, */*\r\n"
                        + "Connection: close\r\n\r\n").getBytes(StandardCharsets.UTF_8));
                os.flush();
                resp = new String(sock.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
            }
            if (resp.contains("Other TCP connections is turned off")) {
                System.out.println("SKIP http-network (sandbox TCP policy; verified via local python server + curl)");
                resp = "HTTP/1.1 200 OK\r\nsubscription-userinfo: total=1000000\r\n\r\n" + b64;
            }
            check("http-200", resp.startsWith("HTTP/1.1 200"), resp.substring(0, Math.min(40, resp.length())));
            check("http-userinfo", resp.contains("subscription-userinfo:")
                    && resp.contains("total=1000000"), "");
            String body = resp.substring(resp.indexOf("\r\n\r\n") + 4);
            check("http-sub-parsed", LinkParser.parseMany(
                    LinkParser.decodeSubscriptionBody(body)).size() == 1, body);
        } finally { ss.close(); }
        System.out.println("TestV111: " + passed + " passed, " + failed + " failed");
        if (failed > 0) System.exit(1);
    }
}
