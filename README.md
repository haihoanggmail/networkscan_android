# Hachihi Network Scanner Enterprise (Android)

Android Kotlin & Jetpack Compose rewrite of **Hachihi Network Scanner Enterprise v5.0.17**.

## Features
- **Overview & Security Score:** Live LAN posture, clickable KPI cards, health ring, quick scan/speedtest/export, and alert management.
- **LAN Scanner (Fast / Deep) & Subnet Calculator:** CIDR/dash/prefix scanning with concurrent ICMP + TCP probing, port probing, HTTP title/realm capture, SSL/TLS inspection, SNMP (`v1`/`v2c`) extended queries & MAC recovery, mDNS/SSDP/NBNS/SADP discovery, RFC-4180 OUI lookup (`oui_custom > oui_ieee > assets/oui.csv`), Wake-on-LAN, 3-packet quick ping, clipboard copy, and built-in CIDR Subnet Calculator.
- **Multi-Tier Network Topology:** Traceroute-like LAN hop resolution (`Internet -> Primary Router -> Sub-Router -> Devices`) supporting deep NAT chains, manual Primary Router selector, wrapped node labels, and full-bounds PNG export.
- **IP Cameras (CCTV):** Hikvision SADP (`239.255.255.250:37020`), Dahua, and RTSP/ONVIF device discovery.
- **Security Audit & Rogue Baseline:** Risk severity scoring + severity filter chips (`Telnet`, `SMB`, `RDP`, `FTP`, `VNC`, DBs, HTTP), approved device baselines, locally administered MAC badges, and gateway MAC-change checks.
- **Scan History & Snapshot Compare:** Persistent snapshots with 3-pass MAC/Hostname/IP matching, `IpChanged` detection, explicit match basis, and XSS-safe HTML export.
- **Realtime Monitor & WAN Scanner:** Continuous IP heartbeat monitor with Foreground Service + WorkManager background gateway checks, RTT min/avg/max stats, WAN port scan, multi-record DNS lookup, and 3-tier GeoIP.
- **Wi-Fi Pro & Cloudflare Speed Test:** Live RSSI dBm meter, 2.4/5 GHz channel advisor, download/upload Mbps, jitter, and bufferbloat grade (`A+`..`F`).
- **Encrypted Alerts & Updaters:** Keystore AES-256-GCM vault for Slack (`chat.postMessage` + 3-step CSV upload), Telegram (`sendMessage` + `sendDocument`), and HTTPS JSON Webhook; automated OUI database updater and GitHub Release version checker.
- **Bilingual UI (VI | EN):** Instant in-app language switching via `AppCompatDelegate` synced across every screen and report.

## Build APK với GitHub Actions & Local

### 1. Tự động build file `.apk` trên GitHub Actions
Repository đã cấu hình sẵn workflow tại `.github/workflows/build-apk.yml`:
1. Push mã nguồn lên nhánh `main` hoặc `master` (hoặc vào tab **Actions → Build Android APK → Run workflow**).
2. Workflow tự động chạy unit test (`:app:testDebugUnitTest`), build `:app:assembleDebug` và `:app:assembleRelease`, tạo `SHA256SUMS.txt` và tải lên mục **Artifacts → `hachihi-scanner-apks`**.
3. Khi đẩy tag phiên bản (ví dụ `git tag v5.0.17 && git push origin v5.0.17`), GitHub Actions tự động tạo **GitHub Release** đính kèm sẵn cả `HachihiNetworkScanner-5.0.17-release.apk`, `HachihiNetworkScanner-5.0.17-debug.apk` và `SHA256SUMS.txt`.

### 2. Build local (JDK 17 + Android SDK)
```bash
./gradlew :app:testDebugUnitTest
./gradlew :app:assembleDebug :app:assembleRelease
```
File APK xuất ra tại:
- `app/build/outputs/apk/debug/app-debug.apk`
- `app/build/outputs/apk/release/app-release.apk`

## Android Platform Notes
- **ARP / Neighbor Cache & MAC Privacy (Android 10+):** Non-system apps cannot read `/proc/net/arp` on modern Android; the app uses SADP, SNMP, NBNS, and best-effort neighbor lookup in strict priority order without fabricating MAC addresses.
- **Saved Wi-Fi Credentials:** Non-rooted Android does not expose saved Wi-Fi passwords (`PSK`); the Saved Wi-Fi section audits active Wi-Fi security and saves local VLAN/location admin notes.
