# Today Sign VPN

A clean, fast Android VPN client for V2Ray / Xray subscriptions and configs — built with a calm, minimal design and full control over routing, DNS and connection behaviour.

![Platform](https://img.shields.io/badge/platform-Android-green)
![Core](https://img.shields.io/badge/core-Xray-blue)
![Version](https://img.shields.io/badge/version-1.15-orange)

## Screenshots

<p align="center">
  <img src="docs/screenshots/screen1.png" width="240" alt="Home — connected">
  <img src="docs/screenshots/screen2.png" width="240" alt="Servers">
  <img src="docs/screenshots/screen3.png" width="240" alt="Settings">
</p>

## Download

Get the latest APK from the [Releases](https://github.com/illay0569/todaysign-vpn/releases) page.

> The APK is signed with the developer's release key and distributed outside Google Play, so Android may show an "unknown app" / Play Protect prompt during installation. This is expected for sideloaded VPN apps. Updates install in place and keep your data, as long as they come from this repository.

## Features

- **Protocols:** VLESS, VMess, Trojan and Shadowsocks, including VLESS Encryption
- **Subscriptions:** import by link (HTTPS and HTTP), grouped servers, one-tap refresh
- **Import:** paste a config link or subscription URL; copy, share, duplicate, edit and delete servers; show a server as a QR code
- **Testing:** TCP ping, Ping All, fastest-server selection and real-delay measurement through the tunnel
- **Live status:** connection state, live up/down speed, exit IP and location resolved from the exit IP
- **Routing:** global / bypass modes, custom rules, FakeDNS, sniffing, Allow LAN, per-app proxy selection
- **DNS:** custom DNS servers and DNS-tunnel engines (MasterDnsVPN, CottenDNS, Soar) for heavily filtered networks
- **Connection options:** Mux, TLS fragment, custom ports, start on boot
- **Android integration:** Quick Settings tile, home-screen widget and app shortcuts
- **Logs:** built-in connection log viewer for troubleshooting

## Design

Today Sign VPN uses a quiet, light interface: a photorealistic Earth with your exit location, floating status pills and a single clear Connect button. No clutter, no ads, no accounts.

## Privacy

- No account, no sign-up, no analytics
- Your configs and subscriptions stay on your device
- The app connects only to the servers **you** add — this repository contains no server configs or subscriptions

## Building

APKs are built automatically with GitHub Actions:

- Pushing a `v*` tag builds the signed APK and attaches it to a GitHub Release
- The workflow can also be run manually from the **Actions** tab

Local build (JDK 17 + Android SDK 34):

```bash
./build-ci.sh   # requires release.keystore in the project root
```

## فارسی

**Today Sign VPN** یک کلاینت اندرویدی سبک و تمیز برای اشتراک‌ها و کانفیگ‌های V2Ray / Xray است؛ با رابط کاربری ساده و مینیمال، تست پینگ و تأخیر واقعی، مسیریابی و DNS قابل تنظیم، تونل DNS برای شبکه‌های فیلترشده، و نمایش آی‌پی و موقعیت خروجی.

- دانلود آخرین نسخه از بخش [Releases](https://github.com/illay0569/todaysign-vpn/releases)
- بدون حساب کاربری، بدون تبلیغات، بدون ردیابی؛ کانفیگ‌ها فقط روی گوشی شما می‌مانند
- این مخزن هیچ کانفیگ یا اشتراک سروری ندارد؛ سرورها را خودتان اضافه می‌کنید
- چون برنامه خارج از گوگل‌پلی منتشر می‌شود، اندروید هنگام نصب ممکن است هشدار «برنامه ناشناخته» نشان دهد؛ این برای برنامه‌های VPN خارج از پلی‌استور طبیعی است

## Credits

- [Xray-core](https://github.com/XTLS/Xray-core) and [AndroidLibXrayLite](https://github.com/2dust/AndroidLibXrayLite)
- DNS tunnel engines: MasterDnsVPN, CottenDNS, Soar
- Earth imagery: NASA Blue Marble

## License

Source is shared for transparency. Third-party components keep their own licenses.
