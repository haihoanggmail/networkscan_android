# Sửa đo sóng Wi-Fi (so với networkscan_code_3)

Chưa build/chạy test (không có Android SDK). Cần chạy `./gradlew :app:testDebugUnitTest` và thử trên máy thật.

## Nguyên nhân app không đo được sóng
1. `NetworkUtils.detectLocalNetwork` và `WifiScannerRepository.readSnapshot` lấy `activeNetwork` (mạng mặc định).
   Khi dữ liệu di động được ưu tiên, bật VPN, hoặc Wi-Fi không có Internet thì mạng mặc định KHÔNG phải Wi-Fi:
   `isWifi = false`, BSSID bị ẩn, nên `connected = false` và màn Wi-Fi không hiện dBm.
   Cùng lỗi này làm IP/gateway/dải quét LAN bị lấy từ mạng di động hoặc VPN.
2. RSSI chỉ được đọc theo chu kỳ, không cập nhật ngay khi người dùng di chuyển.
3. SSID/BSSID bị ẩn trên Android 12+ vì callback không dùng `FLAG_INCLUDE_LOCATION_INFO`.

## Đã sửa
- `NetworkUtils.findLanNetwork`: chọn mạng Wi-Fi (rồi Ethernet) có IPv4, bỏ qua VPN; `detectLocalNetwork` dùng hàm này.
- `WifiScannerRepository.readSnapshot`: lấy SSID/BSSID/RSSI/tần số từ nhiều nguồn (live callback, NetworkCapabilities của mạng Wi-Fi, `connectionInfo`);
  `connected` dựa trên việc có liên kết Wi-Fi thật và RSSI hợp lệ (-126..-1), không còn phụ thuộc mạng mặc định.
  Nếu BSSID bị ẩn thì ghép AP đang kết nối theo SSID (+ tần số); nếu RSSI trống thì lấy mức của AP khớp trong danh sách quét.
- `WifiScannerRepository.startLiveMonitor`: `NetworkCallback` (có `FLAG_INCLUDE_LOCATION_INFO` từ Android 12) cập nhật RSSI trực tiếp, giới hạn 1,5 giây/lần.
  `MainViewModel` đăng ký và hủy đăng ký (`onCleared`).
- `ChannelAdvisor.analyze`: kênh hiện tại không nằm trong danh sách đề xuất (kênh DFS 52–144, kênh 2.4 GHz 2–5) không còn bị báo "tối ưu";
  băng 6 GHz không đưa lời khuyên sai.
- Test mới: `WifiSignalTests.kt` (5 ca).

## Chưa làm (cần chủ sản phẩm quyết định)
- `applicationId` vẫn là `com.aistudio.hachihiscanner.kxmpzq`; đổi trước khi phát hành lần đầu.

## build.bat (1 click tao APK)
Chay `build.bat` (debug, cai truc tiep duoc) hoac `build.bat release`. Can JDK 17+ va Android SDK (Android Studio). Ket qua: `output\HachihiNetworkScanner-<ver>-<mode>.apk`. Tu tao `debug.keystore` va `local.properties` neu thieu.

## Quet Wi-Fi xung quanh (v2)
- Giu lai danh sach AP lan quet gan nhat (120 giay) khi Android tra ve rong.
- Loai AP trung BSSID, ghi nhan startScan bi tu choi (throttle) va hien huong dan trong the "chua quet thay".
- BSSID dang MAC ao/rieng hien "MAC ao/rieng" thay vi "Khong ro" (giong ban may tinh).

## Do song (v3)
- RSSI hop le (khac -127) nay tu chung minh dang ket noi Wi-Fi, khong con phu thuoc SSID/BSSID/transport.
- Khi khong do duoc, the trang thai hien dong chan doan ky thuat (api, rssi tung nguon, quyen) de dev xac dinh nguyen nhan.

## Wi-Fi Meter kieu chuyen nghiep (v4)
- Cap nhat tin hieu moi 1 giay khi dang mo tab Wi-Fi (dung lai khi roi tab hoac bam Tam dung).
- Moi AP co phan loai khoang cach: Rat gan/Gan/Trung binh/Xa + uoc luong met (mo hinh free-space).
- Dong chan doan ky thuat luon hien duoi the trang thai.

## Quyen (v5)
- Chi can quyen Vi tri chinh xac la du de do/quet Wi-Fi; "Thiet bi Wi-Fi lan can" (Android 13+) khong con bat buoc, tranh the vang xin quyen khong tat.

## Ban hop nhat (v6)
- Giao dien bang kieu may tinh (code ky su stu) + them cot Khoang cach.
- Giu bai test ClipboardHelper (ky su da xoa trong code_4/5).

## Giao dien (v7)
- The trang thai: so dBm lon + % chat luong, thanh gauge ngay duoi; dong chan doan chi hien khi khong do duoc.
