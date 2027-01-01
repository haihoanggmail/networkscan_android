# HACHIHI Network Scanner (Android): yêu cầu sửa và bổ sung cho đội dev

Phiên bản code được rà soát: `networkscan_code.zip` (Kotlin + Jetpack Compose, `versionName 3.0.1`, package `com.aistudio.hachihiscanner.kxmpzq`).
Tài liệu tham chiếu: "Đặc tả chuyển HACHIHI Network Scanner sang Android" và mã nguồn Windows `HachihiNetworkScanner_v5` (thư mục `Engine/`, `Protocols/`, `Core/`, `UI/`), mã Go `hachihi-go`.
Chủ sản phẩm: Hải Hoàng, 09-1800-1944.

> **Phạm vi rà soát.** Đọc code tĩnh toàn bộ (~8.400 dòng). Chưa build và chưa chạy trên máy thật, vì không có Android SDK. Mọi nhận định về hành vi trên thiết bị cần được xác nhận khi dev chạy thử. Các đoạn mã trong tài liệu là minh họa hướng làm, không phải bản vá đã kiểm chứng.

---

## 0. Tóm tắt

Nền tảng tốt: 13 màn hình, Compose, phân tích rủi ro đúng công thức, so sánh 3 pha, tách dải IP, xuất CSV chống injection, đo tốc độ, WAN scan, Wake-on-LAN, có unit test cho phần lõi.

Thiếu hoặc sai so với đặc tả, theo thứ tự ưu tiên:

| # | Hạng mục | Mức | Tệp chính |
|---|---|---|---|
| 1 | Không lấy MAC qua NBNS | P0 | `protocol/DiscoveryProtocols.kt`, `engine/LanScanEngine.kt` |
| 2 | Slack chưa có | P0 | `engine/AlertService.kt`, `ui/screens/SystemScreens.kt` |
| 3 | Token lưu chữ thường, `allowBackup=true` | P0 | `engine/StorageRepository.kt`, `AndroidManifest.xml` |
| 4 | Sơ đồ mạng không có chuỗi router chính/phụ | P0 | `ui/screens/TopologyScreen.kt`, `core/NetworkUtils.kt` |
| 5 | Không chạy nền, không `MulticastLock` | P0 | (mới) `service/`, `engine/LanScanEngine.kt` |
| 6 | Đa ngôn ngữ gần như chưa dùng được | P0 | `ui/I18n.kt`, toàn bộ `ui/screens/*` |
| 7 | Chưa có cập nhật ứng dụng và cập nhật OUI | P0 | (mới) `engine/AppUpdater.kt`, `engine/OuiUpdater.kt` |
| 8 | Màn "Về HACHIHI" thiếu nút Góp ý | P0 | `ui/screens/SystemScreens.kt` |
| 9 | Quét chậm, nặng máy (fork `ping` mỗi IP) | P1 | `protocol/PingHelper.kt`, `engine/LanScanEngine.kt` |
| 10 | So sánh ghép nhầm thiết bị cùng hãng | P1 | `engine/SnapshotComparer.kt` |
| 11 | Cấu hình bảo mật và phát hành | P1 | `AndroidManifest.xml`, `app/build.gradle.kts` |
| 12 | Thông báo cục bộ, nhãn "MAC không đọc được" | P1 | nhiều tệp |

Mỗi mục dưới đây có: hiện trạng (kèm tệp và dòng), yêu cầu, gợi ý cách làm, tiêu chí nghiệm thu.

---

## 1. [P0] Lấy MAC qua NBNS (và các kênh khác)

### Hiện trạng
- `NetworkUtils.readArpTableBestEffort()` đọc `/proc/net/arp` rồi `ip neigh`. Từ Android 10 (API 29) hai nguồn này bị chặn với ứng dụng thường, nên hầu hết thiết bị sẽ có MAC "Không rõ".
- `NbnsDiscovery.parseNbnsResponse()` chỉ trả về **tên máy** (`String?`). Gói trả lời NBNS node status (UDP 137) còn chứa **MAC 6 byte** ở cuối phần `STATISTICS`, hiện đang bị bỏ.
- Trong `LanScanEngine`, MAC lấy theo thứ tự: SADP, rồi ARP. Không có nguồn nào khác.
- Hậu quả: nhận diện hãng (OUI) hỏng, và so sánh các lần quét mất khóa ưu tiên theo MAC.

### Yêu cầu
1. Sửa `NbnsDiscovery` trả về `NbnsInfo(name: String, mac: String?)`. Giữ `bulkDiscover` trả `Map<String, NbnsInfo>`.
2. Thêm trường `macSource` vào `DeviceInfo` với các giá trị: `arp`, `nbns`, `sadp`, `snmp`, `none`. Thứ tự ưu tiên: `sadp` > `snmp` > `nbns` > `arp`.
3. Thêm nguồn MAC từ SNMP (OID `ifPhysAddress` 1.3.6.1.2.1.2.2.1.6 hoặc `dot1dBaseBridgeAddress` 1.3.6.1.2.1.17.1.1.0) cho các thiết bị có cổng 161 mở. Không bắt buộc gọi cho mọi máy (tốn thời gian); chỉ gọi ở chế độ Sâu.
4. Khi không có MAC, UI không hiện chữ "Không rõ" trơn. Hiện nhãn "Android không cho đọc MAC" kèm nút (?) giải thích ngắn.
5. Phát hiện MAC ngẫu nhiên (`NetworkUtils.isRandomMac`, đã có): hiện huy hiệu "MAC riêng của Wi-Fi" và **không** tra OUI cho các MAC này.

### Gợi ý
Gói NBNS node status trả lời: sau tên đầu tiên có 1 byte số lượng tên, mỗi tên 18 byte (15 byte tên + 1 byte hậu tố + 2 byte cờ), sau danh sách tên là 6 byte `Unit ID` = MAC. Cần kiểm tra bound khi đọc để không crash với gói lạ. Máy Windows và Samba trả MAC thật; nhiều thiết bị khác trả `00:00:00:00:00:00` hoặc không trả lời: coi là không có.

### Nghiệm thu
- Với một máy Windows trong LAN bật NetBIOS, app hiện đúng MAC, `macSource = nbns`, hãng đúng theo OUI.
- Thiết bị không trả lời NBNS/SADP/SNMP hiện nhãn "không đọc được MAC" chứ không phải "Không rõ".
- Test đơn vị cho `parseNbnsResponse` với: gói hợp lệ, gói cụt, gói có MAC toàn 0, gói rác.

---

## 2. [P0] Gửi cảnh báo qua Slack (và hoàn thiện Telegram, Webhook)

### Hiện trạng
- `AppSettingsData` đã có `slackBotToken`, `slackChannelId` và `StorageRepository` có lưu, nhưng **không có màn hình nhập và không có hàm gửi**. `AlertService` chỉ có `sendTelegram` (`sendMessage`, không gửi file) và `sendWebhook`.
- Ô "Webhook (Slack / Discord / Teams)" đang gộp, dễ gây nhầm với Slack Bot.

### Yêu cầu
1. Màn Cài đặt thêm mục **Slack**: bật/tắt, Bot Token (ô mật khẩu, có nút hiện/ẩn), Channel ID, nút "Gửi thử".
2. `AlertService.sendSlack(token, channel, text)` gọi `chat.postMessage` (JSON, header `Authorization: Bearer ...`). Kiểm tra `ok` trong JSON trả về, không chỉ mã HTTP 200 (Slack trả 200 kèm `{"ok":false,"error":"..."}`).
3. `AlertService.sendSlackFile(token, channel, fileName, bytes, comment)` theo luồng mới: `files.getUploadURLExternal` (lấy `upload_url` và `file_id`), POST nội dung lên `upload_url`, rồi `files.completeUploadExternal` với `channel_id`. API `files.upload` cũ đã ngừng; dev kiểm tra tài liệu Slack hiện hành trước khi code.
4. Telegram: thêm `sendDocument` (multipart) để gửi file CSV.
5. "Gửi báo cáo tổng hợp quản trị" gửi tin tóm tắt **kèm** file CSV danh sách thiết bị (cột theo mục 8 của tài liệu đặc tả: `STT,TrangThai,IP,MAC,Hang,LoaiThietBi,HDH,CongMo,WebTitle,Hostname,PingMs,GhiChu`), bọc ô và chống CSV injection (`ReportExporter` đã làm, tái sử dụng).
6. Thông báo lỗi hiện rõ nguyên nhân (`invalid_auth`, `channel_not_found`, `not_in_channel`, không có mạng) nhưng **không bao giờ chứa token**.
7. Tách rõ ô Webhook thành "Webhook (JSON POST)". Đổi nhãn bỏ chữ "Slack".

### Nghiệm thu
- Gửi thử Slack/Telegram/Webhook mỗi kênh một kết quả riêng, một kênh lỗi không chặn kênh khác.
- File CSV lên được Slack, mở bằng Excel không lỗi tiếng Việt (UTF-8 có BOM).
- Quét log (`adb logcat`) toàn bộ phiên sử dụng không thấy token, webhook URL hay chat id. Kết quả quét `grep -ri "xoxb-\|bot[0-9]"` trên log phải rỗng.
- Test với máy chủ giả (MockWebServer) cho cả ba kênh, gồm trường hợp `ok:false`.

---

## 3. [P0] Lưu token an toàn và cấu hình sao lưu

### Hiện trạng
- `StorageRepository` ghi `telegramBotToken`, `slackBotToken`, `webhookUrl` thẳng vào file JSON trong `filesDir/hachihi_data`, dạng chữ thường.
- `AndroidManifest.xml`: `android:allowBackup="true"` nên file này có thể lên bản sao lưu đám mây.

### Yêu cầu
1. Mã hóa các giá trị bí mật bằng Android Keystore (AES-GCM) hoặc `EncryptedSharedPreferences`/Tink. Dữ liệu cũ dạng chữ thường: tự chuyển sang dạng mã hóa ở lần mở đầu và xóa bản cũ.
2. Đặt `android:allowBackup="false"` (hoặc `dataExtractionRules`/`fullBackupContent` loại trừ kho bí mật).
3. Ô nhập token dùng `PasswordVisualTransformation` với nút hiện/ẩn. Khi hiển thị lại sau khi lưu, chỉ hiện 4 ký tự cuối.
4. Không đặt token, URL webhook hay khóa ký trong mã nguồn, `BuildConfig`, `strings.xml`.
5. Logger chung: ghi nhận sự kiện theo mẫu `[SLACK] gửi thành công channel=Cxxxx`, không ghi giá trị bí mật.

### Nghiệm thu
- Mở file dữ liệu bằng `adb run-as ... cat` không thấy token ở dạng đọc được.
- `adb backup`/Auto Backup không chứa token.
- Test: lưu, đọc lại đúng giá trị; nâng cấp từ dữ liệu cũ vẫn còn cấu hình.

---

## 4. [P0] Sơ đồ mạng: chuỗi Internet, router chính, router phụ, thiết bị

### Hiện trạng
`buildTopologyNodes(devices, gatewayIp, ...)` chỉ dựng hình sao: Internet, một node GW, mọi thiết bị khác treo thẳng dưới GW. Nếu `gatewayIp` không có trong danh sách thì lấy `devices.first()` làm gateway (sai).

Đây chính là lỗi người dùng đã báo ở bản Windows: khi máy cắm vào **router phụ**, gateway hệ điều hành là router phụ, nhưng thực tế Internet đi vào router chính trước (double NAT). Sơ đồ phải vẽ: Internet, ROUTER CHÍNH (ngoài cùng), Router Phụ, thiết bị.

### Yêu cầu
Port thuật toán đã hoàn thành ở bản Windows v17 (`NetworkUtils.TraceLocalHops`, `RefreshUpstreamAsync`, `TopologyPanel.ResolveRouterChain`, test `tests/TopologyChainTest.cs`):

1. **Dò chuỗi hop LAN.** Chạy ping có TTL tăng dần đến `1.1.1.1` (dự phòng `8.8.8.8`), tối đa 6 hop, timeout 900 ms mỗi hop. Trên Android dùng `/system/bin/ping -c 1 -t <ttl> -W 1 <ip>` và đọc dòng `From <ip> ... Time to live exceeded` để lấy IP hop trung gian.
2. Gom các hop IP riêng liên tiếp (10.0.0.0/8, 172.16.0.0/12, 192.168.0.0/16). Dừng khi gặp hop công cộng, hop im lặng hoặc hop lặp. Không coi `100.64.0.0/10` (CGNAT) là LAN.
3. **`ResolveRouterChain(osGw, hops)`**: nếu danh sách hop rỗng, hoặc `hops[0] != osGw` (ví dụ đang bật VPN) thì chuỗi chỉ gồm `[osGw]`. Ngược lại chuỗi là các hop **đảo ngược**: phần tử đầu là router ngoài cùng (ROUTER CHÍNH).
4. Dựng cây: Internet, `chain[0]` (tiêu đề "ROUTER CHÍNH"), các `chain[i]` với i>=1 là "Router Phụ" nối từ nút trước. Layer = chỉ số + 1.
5. Gắn thiết bị theo **dải mạng (tiền tố /24)** của router: thiết bị 192.168.50.x dưới router 192.168.50.1, 192.168.1.x dưới 192.168.1.1; nếu không có dải khớp thì treo dưới router chính. Router phụ phát hiện qua heuristics cũ (thiết bị `SubRouter`) chỉ được thêm khi dải của nó chưa có trong chuỗi, và loại trừ các IP đã nằm trong chuỗi.
6. Dò chạy **nền**, tối đa một lần mỗi 90 giây, không chặn UI. Khi kết quả đổi, dựng lại sơ đồ một lần. Nếu không dò được thì quay về cách vẽ cũ (gateway là router chính) và hiện chú thích nhỏ "Chưa dò được router phía ngoài".
7. Bỏ `devices.first()` làm gateway dự phòng: nếu gateway không có trong danh sách quét, tạo node router từ `gatewayIp` với hãng "Không rõ".
8. Tên node dài (ví dụ `Router Phụ (RT-AX88U-...)`) phải xuống dòng hoặc cắt có dấu `…` và hiện đầy đủ khi chạm. Bản Windows hiện đang bị cắt, đừng lặp lại.
9. Hỗ trợ ít nhất 5 tầng. Bố cục không chồng node. Giữ các tính năng hiện có: kéo, thu phóng, xuất PNG (sửa `exportTopologyPng` để vẽ cả các cạnh nhiều tầng).

### Nghiệm thu
Kịch bản chuẩn: máy ở 192.168.50.185 cắm vào ASUS 192.168.50.1; phía trên là MikroTik 192.168.1.1; có thêm 192.168.1.43 và 192.168.1.23.
- Cạnh: Internet → 192.168.1.1 → 192.168.50.1.
- 192.168.50.185, 192.168.50.39 là con của 192.168.50.1; 192.168.1.43, 192.168.1.23 là con của 192.168.1.1.
- Mỗi router xuất hiện **đúng một node**.
- Không dò được (không có hop): gateway là router chính, cách vẽ cũ.
- `hops[0] != gateway`: bỏ qua chuỗi.
- Có test JVM cho `resolveRouterChain` và `buildTopologyNodes` (tách hàm thuần, không phụ thuộc Compose).

Lưu ý: kết quả phụ thuộc router có trả lời gói `TTL exceeded` hay không. Một số router/tường lửa chặn; khi đó sẽ rơi về cách vẽ cũ. Cân nhắc thêm tùy chọn "Chọn router chính thủ công" trong màn Sơ đồ.

---

## 5. [P0] Chạy nền, MulticastLock, quyền thông báo

### Hiện trạng
- Không có Foreground Service, không có `WorkManager`, không có `MulticastLock` (grep không thấy). Quét chạy trong `viewModelScope`.
- Khi tắt màn hình hoặc chuyển ứng dụng, quét và giám sát bị hệ thống làm chậm hoặc dừng. Gói mDNS/SSDP multicast trên nhiều máy không nhận được nếu thiếu lock.
- Manifest không khai báo `FOREGROUND_SERVICE`, `POST_NOTIFICATIONS`.

### Yêu cầu
1. Tạo `ScanForegroundService` (kiểu dịch vụ `dataSync`; kiểm tra yêu cầu loại dịch vụ của Android 14+ khi nâng `targetSdk`). Khi quét thủ công hoặc giám sát IP đang chạy, hiện thông báo thường trực có tiến độ và nút Dừng. Engine phát tiến độ qua `Flow`; ViewModel và Service dùng chung một nguồn.
2. Giữ `WifiManager.MulticastLock` chỉ trong lúc khám phá multicast và nhả ngay sau đó.
3. Xin quyền `POST_NOTIFICATIONS` (Android 13+) bằng màn hình giải thích trước khi hệ thống hỏi. Từ chối thì vẫn quét được (không có thông báo).
4. Giám sát định kỳ (nếu bật) dùng `WorkManager` (tối thiểu 15 phút); giám sát liên tục chỉ khi người dùng bật và có Foreground Service.
5. Dừng quét phải hủy sạch coroutine, đóng socket, kết thúc các tiến trình `ping` con.
6. Hiển thị thông báo cục bộ cho: thiết bị mới, thiết bị biến mất, cổng nguy hiểm, mất kết nối ở Giám sát IP, Wi-Fi yếu, tốc độ thấp (đã có logic ở bản Windows `AlertService`: chống lặp và giới hạn tần suất).

### Nghiệm thu
- Bắt đầu quét Sâu, tắt màn hình 2 phút: quét vẫn hoàn tất, thông báo hiện.
- Bấm Dừng ở thông báo: dừng ngay (dưới 2 giây), không còn tiến trình `ping` mồ côi (`ps | grep ping`).
- Có test thiết bị: mDNS tìm thấy Chromecast/Apple TV trong cùng mạng.

---

## 6. [P0] Đa ngôn ngữ Việt/Anh đầy đủ

### Hiện trạng
- `ui/I18n.kt` chỉ có **38** cặp dịch và chỉ dùng cho tên tab (`MainActivity`). Trong `ui/screens/*` còn hơn 80 chuỗi tiếng Việt viết cứng (`Text("...")`), `I18n.tr` không được gọi trong các màn hình. Chọn English gần như không đổi gì.
- Chọn ngôn ngữ chỉ có trong Cài đặt, bên cạnh yêu cầu "nút chuyển nhanh ở thanh trên cùng bên phải".

### Yêu cầu
1. Chuyển toàn bộ chuỗi sang tài nguyên Android: `res/values/strings.xml` (Tiếng Việt, mặc định) và `res/values-en/strings.xml` (English). Không còn chuỗi viết cứng trong Composable (dùng `stringResource`). Chuỗi có tham số dùng `%1$s`, `%1$d`, không nối chuỗi.
2. Đổi ngôn ngữ tức thì, không khởi động lại, bằng `AppCompatDelegate.setApplicationLocales` (hoặc `LocaleManager` trên Android 13+). Lưu lựa chọn.
3. Thêm nút **VI | EN** ở thanh trên cùng bên phải (TopAppBar), chạm là đổi ngay. Giữ lựa chọn trong Cài đặt đồng bộ với nút này.
4. Báo cáo HTML/CSV và nội dung gửi Slack/Telegram theo ngôn ngữ đang chọn.
5. Dữ liệu có sẵn: bản Windows có bảng ~1.290 cặp Việt/Anh trong `UI/I18n.En.cs` (mảng `EnPairs`, khóa là câu tiếng Việt). Viết script chuyển bảng này thành `strings.xml` để không dịch lại từ đầu, kiểm tra các chuỗi có `{0}` chuyển thành `%1$s`.
6. Tên riêng (HACHIHI, Wi-Fi Pro, Cloudflare...) không dịch.

### Nghiệm thu
- Script kiểm tra: không còn ký tự tiếng Việt có dấu trong các tệp `.kt` ngoài chú thích, và hai file `strings.xml` có cùng tập khóa.
- Chạy toàn bộ 13 màn hình ở chế độ English: không còn chữ Việt (chụp ảnh từng màn hình để đối chiếu).
- Đổi ngôn ngữ khi đang quét: không mất kết quả đang hiển thị.

---

## 7. [P0] Cập nhật ứng dụng và cập nhật bảng OUI

### Hiện trạng
- `DeviceClassifier` chỉ nạp `assets/oui.csv` (có sẵn trong gói). Không có tải thêm, không có kiểm tra phiên bản mới. Cài đặt chỉ hiển thị số nhà sản xuất.

### Yêu cầu: cập nhật OUI
Port logic bản Windows (`Core/OuiUpdater.cs`):
1. Thứ tự ưu tiên tra cứu: `oui_custom.csv` (tải từ GitHub, lưu vào bộ nhớ riêng của app) > `oui.csv` tải từ IEEE > `assets/oui.csv` (nhúng sẵn) > bảng nhỏ dự phòng.
2. Nút **Cập nhật OUI** gọi hai nguồn: (a) IEEE (`https://standards-oui.ieee.org/oui/oui.csv`; cũng có MA-M, MA-S), (b) `https://raw.githubusercontent.com/haihoanggmail/scanip/main/oui.csv`. Một nguồn lỗi không chặn nguồn kia; nếu file GitHub không đổi (so băm SHA-256) thì báo "đã là bản mới nhất". Chỉ tải qua HTTPS. Không tải khi đang dùng mạng di động trừ khi người dùng đồng ý.
3. Định dạng: `Registry,Assignment,Organization Name,Organization Address`, ví dụ `MA-L,286FB9,"Nokia Shanghai Bell Co., Ltd.","..."`. Parser phải đọc đúng dấu nháy kép và dấu phẩy trong tên. Khóa 6 hex (MA-L), 7 hex (MA-M), 9 hex (MA-S); tra từ khóa dài đến ngắn (đã có trong `DeviceClassifier`).
4. Đếm số mục **đã loại trùng** để hiển thị (bản Windows hiện báo ví dụ 58.092).
5. Tải xong phải nạp lại bảng trong bộ nhớ mà không phải khởi động lại; việc nạp chạy nền (mục tiêu dưới 1 giây).
6. Thêm `WorkManager` định kỳ (ví dụ 7 ngày, chỉ khi có Wi-Fi) tùy chọn bật/tắt.

### Yêu cầu: cập nhật ứng dụng
1. Nếu phát hành trên Google Play: dùng Play In-App Updates.
2. Nếu phát hành APK ngoài Play: nút **Kiểm tra cập nhật** đọc `https://api.github.com/repos/haihoanggmail/scanip/releases/latest`, so sánh `tag_name` với `versionName`. Chọn asset `.apk` (ưu tiên tên chứa `NetworkScanner`). Chỉ cho phép host `github.com` và `*.githubusercontent.com` qua HTTPS. Lấy SHA-256 từ `digest` của asset hoặc file `SHA256SUMS.txt`; **xác minh SHA-256 và chữ ký APK trùng với bản đang cài** trước khi mở trình cài đặt hệ thống. Cần quyền `REQUEST_INSTALL_PACKAGES`, chỉ nằm trong flavor không phát hành lên Play.
3. Chỉ thông báo có bản mới, **không tự cài**. Tự kiểm tra tối đa 12 giờ một lần, có công tắc tắt.

### Nghiệm thu
- Với máy chủ giả: bản mới hơn thì báo; bản cũ hơn hoặc bằng thì không; APK sai băm hoặc sai chữ ký bị từ chối.
- Cập nhật OUI: tải hai nguồn, một nguồn lỗi, nguồn còn lại vẫn áp dụng; số mục sau cập nhật không giảm; tải lại lần hai báo "đã là bản mới nhất".

---

## 8. [P0] Màn "Về HACHIHI": thêm nút Góp ý

### Hiện trạng
`AboutScreen` chỉ có hai nút: `Hachihi.vn` và `Hỗ trợ`. Liên hệ chưa liệt kê đầy đủ.

### Yêu cầu
1. Thêm nút thứ ba **"Góp ý"** (biểu tượng `Feedback`/`RateReview`, màu xanh lá) mở `https://forms.gle/oxzHNchN4s2ucKKh6` bằng trình duyệt ngoài. Ba nút nằm cùng hàng trên tablet/ngang; trên điện thoại dọc cho phép xuống hàng.
2. Hiển thị dòng liên hệ đầy đủ: `hachihi.vn`, Hotline `0938 136 236`, Support `09-1800-1944`, `support.hachihi.vn`.
3. Hằng số URL đặt trong `AppInfo` (`FEEDBACK_URL`).
4. Có chuỗi dịch EN: "Feedback".

### Nghiệm thu
Chạm nút mở đúng Google Form; ở EN hiện "Feedback".

---

## 9. [P1] Hiệu năng quét và độ tin cậy ping

### Hiện trạng
- `PingHelper.ping()` tạo **một tiến trình `/system/bin/ping` cho mỗi IP**, tối đa 48 cùng lúc (96 nếu danh sách lớn hơn 512 IP). Tốn CPU/pin.
- Một host không phản hồi chạy tuần tự ba bước: `ping` (khoảng 1 giây vì `-W` làm tròn lên 1), `isReachable(450)`, rồi 4 cổng TCP × 250 ms: khoảng 2,5 giây mỗi IP chết. /24 khoảng 13 giây (chấp nhận), nhưng /16 (65.536 IP) gần như vô hạn.
- `-W` của `ping` tính theo giây nên `timeoutMs` nhỏ vô nghĩa.

### Yêu cầu
1. Giai đoạn "tìm host sống": chạy **song song** các phép thử (ICMP qua `ping` và TCP connect tới 80/443/445/22/139) và trả về ngay khi có phép thử đầu tiên thành công; hủy phần còn lại.
2. Nhóm `ping` nhiều IP bằng một tiến trình (ví dụ `ping -c 1 -W 1` chạy theo lô) hoặc giảm số tiến trình đồng thời; kiểm tra nhiệt độ/pin khi quét /24 chế độ Sâu.
3. Giới hạn: dải lớn hơn /22 (1.022 IP) phải có xác nhận rõ ràng, hiển thị thời gian ước tính; cấm dải không phải mạng riêng ở màn Quét LAN (chỉ Check Port WAN mới được nhập host ngoài).
4. Hiển thị tiến trình theo hai pha, có nút Dừng hoạt động ngay trong mọi pha.
5. Đo và ghi nhận: quét /24 chế độ Nhanh dưới 30 giây, chế độ Sâu dưới 3 phút, trên máy tầm trung.

### Nghiệm thu
Báo cáo benchmark trên ít nhất 3 máy (kèm model, Android, số thiết bị trong LAN, thời gian, mức pin giảm sau 10 phút quét).

---

## 10. [P1] So sánh các lần quét: tránh ghép nhầm

### Hiện trạng
Phần mô tả đúng 3 pha (MAC duy nhất, tên máy, IP), nhưng hàm `sameHostOrIpOrBrand` còn coi hai thiết bị **cùng hãng** là một thiết bị (`ba.equals(bb)`), và hostname trùng thì ghép luôn không cần đối chiếu thêm. Hai máy ASUS khác nhau có thể bị ghép, từ đó bỏ sót thiết bị mới hoặc thiết bị biến mất.

### Yêu cầu
Làm giống `Engine/SnapshotComparer.cs` ở bản Windows:
1. Ghép theo thứ tự: MAC chuẩn hóa duy nhất, tên máy duy nhất có đối chiếu, IP có đối chiếu (cùng IP **và** ít nhất một thuộc tính khác phù hợp, hoặc hai bên đều không có định danh mạnh).
2. **Không** ghép chỉ vì cùng hãng.
3. Lớp kết quả: Mới, Biến mất ("không còn phát hiện", **không** khẳng định đã rời mạng), Đổi IP, Đổi thông tin, Không đổi, Không kết luận được (thiếu hoặc trùng định danh).
4. Cảnh báo khi hai lần quét khác dải mạng hoặc dữ liệu không đầy đủ; nhận xét tự động (`Observations`).
5. Trên Android MAC thường vắng mặt, nên ghi cơ sở ghép (`MatchBasis`) vào kết quả và hiển thị cho người dùng.
6. Xuất báo cáo so sánh HTML: escape toàn bộ dữ liệu lấy từ mạng (tên máy, tiêu đề web, banner).

### Nghiệm thu
Bộ test dùng dữ liệu mẫu giống bản Windows (`tests/RunTests.cs`): các cặp (hai ASUS không MAC khác tên), (cùng tên khác IP), (đổi MAC cùng IP), (trùng hostname hai máy) cho kết quả giống bản Windows.

---

## 11. [P1] Bảo mật cấu hình, ký bản phát hành

| Việc | Hiện trạng | Yêu cầu |
|---|---|---|
| Cleartext | `usesCleartextTraffic="true"` toàn app | Dùng `networkSecurityConfig`: cho phép cleartext cho thao tác dò thiết bị LAN; mặc định cấm cho các dịch vụ ngoài (Slack, Telegram, GitHub, Cloudflare) |
| TrustManager | `SocketProbe`, `SslCertificateInspector` dùng `trustAll` | Giữ **chỉ** cho lúc dò thiết bị trong LAN, tách thành client riêng, không dùng chung với client gọi API ngoài. Cân nhắc ghim chứng chỉ cho GitHub và Slack |
| Ký bản release | Ký bằng khóa debug, `debug.keystore` không có trong zip | Dùng khóa phát hành riêng, giữ ngoài kho mã, cấu hình qua biến môi trường/CI |
| Package | `com.aistudio.hachihiscanner.kxmpzq` | Đổi thành `vn.hachihi.networkscanner` (xác nhận trước khi phát hành vì không đổi được sau khi lên Play) |
| `metadata.json` | Khai báo `MAJOR_CAPABILITY_SERVER_SIDE_GEMINI_API` | Xóa, không liên quan sản phẩm |
| Phiên bản | `3.0.1`, `versionCode 301` | Thống nhất đánh số với bản Windows (hiện v5/v17), ghi vào `AppInfo` |
| Quyền | Có `ACCESS_COARSE_LOCATION`, `FINE_LOCATION`, `NEARBY_WIFI_DEVICES` | Giữ, nhưng chỉ xin khi vào màn Wi-Fi, có màn giải thích; thêm `FOREGROUND_SERVICE`, `POST_NOTIFICATIONS`, và `REQUEST_INSTALL_PACKAGES` chỉ cho flavor APK ngoài Play |
| Quyền mạng cục bộ | Chưa xử lý | Khi nâng `targetSdk`, kiểm tra tài liệu Android mới nhất về quyền truy cập mạng cục bộ (có thể bắt buộc từ phiên bản mới) |
| Log | Không có `Log.*` (tốt) | Giữ nguyên tắc: không ghi bí mật |
| Báo cáo HTML | Có escape cơ bản | Rà soát mọi chỗ chèn dữ liệu từ mạng vào HTML (chống XSS) |

Quy tắc chung: chỉ quét mạng mà người dùng được phép quản trị. Hiển thị cảnh báo ngắn ở lần mở đầu tiên và trong mô tả cửa hàng.

---

## 12. [P1] Trải nghiệm: MAC không đọc được, trạng thái rỗng, thông báo

1. Màn chi tiết thiết bị: dòng MAC hiện nguồn (`ARP`, `NetBIOS`, `SADP`, `SNMP`) hoặc nhãn "Android không cho đọc MAC" kèm giải thích.
2. Trạng thái rỗng, đang tải, lỗi cho từng màn hình (mất Wi-Fi, chưa cấp quyền, mạng không phải /24, không có thiết bị).
3. Cỡ chữ tối thiểu 14sp, vùng chạm tối thiểu 48dp, hỗ trợ TalkBack, tương phản WCAG AA.
4. Danh sách thiết bị dùng `LazyColumn` với `key`, mượt khi có 500 thiết bị.
5. Màn "WiFi đã lưu": Android không cho đọc mật khẩu của mạng đã lưu, nên ghi rõ giới hạn trong UI (README đã nêu, màn hình chưa nêu rõ).
6. Tablet/ngang: bố cục hai cột (danh sách, chi tiết).

---

## 13. Kiểm thử và nghiệm thu chung

**Test đơn vị (JVM, chạy được không cần thiết bị):** `RiskAnalyzer`, `SnapshotComparer`, `DeviceClassifier`/OUI parser, `NetworkUtils.parseIpRange`, `AdminCsv`/`ReportExporter`, NBNS parser, `resolveRouterChain`, `isPrivateLan`, `OuiUpdater` (với tệp mẫu). Mục tiêu: không ít hơn bộ 116 ca của bản Windows (`tests/RunTests.cs`) cho các phần dùng chung, dùng chung dữ liệu mẫu để so kết quả.

**Test tích hợp với máy chủ giả:** Slack (`chat.postMessage` và luồng tải file), Telegram, Webhook, GitHub Releases, tải OUI.

**Test trên máy thật:** Android 10, 12, 14 và bản mới nhất, ít nhất Samsung, Xiaomi, Pixel, một tablet. Mạng thử: một router; hai router nối tiếp; có camera Hikvision/Dahua; máy Windows, Mac, điện thoại, TV, máy in.

**Hiệu năng:** theo mục 9. Không ANR. Báo cáo mức pin.

**Tiêu chí nghiệm thu v1:**
- Mọi mục P0 (1–8) đạt nghiệm thu riêng.
- Số thiết bị phát hiện lệch tối đa ±5% so với bản Windows trên cùng mạng.
- Nhận diện đúng hãng cho ít nhất 85% thiết bị đọc được MAC (ngưỡng đề xuất, chủ sản phẩm xác nhận).
- Không có bí mật trong log, file thường, bản sao lưu.
- Chế độ English không còn chữ Việt.

---

## 14. Thứ tự làm đề xuất

| Giai đoạn | Nội dung | Ước tính |
|---|---|---|
| A | Mục 3 (token an toàn), 8 (nút Góp ý), 11 (cấu hình/package/ký), bỏ `metadata.json` | 2–3 ngày |
| B | Mục 1 (MAC/NBNS), 10 (so sánh), có test | 1 tuần |
| C | Mục 2 (Slack/Telegram/Webhook), 5 (nền, multicast, thông báo) | 1–1,5 tuần |
| D | Mục 4 (sơ đồ chuỗi router) | 1 tuần |
| E | Mục 6 (đa ngôn ngữ), 7 (cập nhật, OUI) | 1,5 tuần |
| F | Mục 9, 12, 13 (hiệu năng, UX, test thiết bị thật, hồ sơ phát hành) | 1,5–2 tuần |

Ước tính cho 2 dev, chỉ mang tính tham khảo, cần đội dev xác nhận lại sau khi làm thử mục 1 và 5 trên máy thật (giai đoạn rủi ro cao nhất).

---

## 15. Rủi ro cần theo dõi

1. Android hạn chế đọc MAC: độ chính xác nhận diện hãng thấp hơn Windows ở điện thoại, TV, thiết bị IoT.
2. Mỗi hãng máy (Samsung, Xiaomi, Oppo...) xử lý `ping`, multicast và nền khác nhau; cần danh sách máy đã kiểm chứng.
3. Google Play yêu cầu giải trình khi xin quyền vị trí và với ứng dụng quét mạng; chuẩn bị chính sách quyền riêng tư và mô tả mục đích.
4. Quyền truy cập mạng cục bộ và hành vi nền có thể thay đổi ở các bản Android mới.
5. Dò chuỗi router bằng TTL phụ thuộc router có trả lời `TTL exceeded`; cần phương án chọn thủ công.

---

## 16. Phụ lục: tham chiếu nhanh

- Cột CSV chuẩn: `STT,TrangThai,IP,MAC,Hang,LoaiThietBi,HDH,CongMo,WebTitle,Hostname,PingMs,GhiChu`. Ô bắt đầu bằng `=`, `+`, `@`, tab, CR, hoặc `-` (không phải số) phải thêm `'` ở đầu.
- Điểm bảo mật: `100 − 20×CRITICAL − 8×WARNING − min(10, LOW)`, sàn 0. CRITICAL: Telnet 23. WARNING: SMB 445, RDP 3389, FTP 21, VNC 5900, DB 3306/1433. LOW: HTTP 80/8080 mà không có 443.
- Cổng quét Nhanh: 80, 443, 22, 445, 139, 3389, 5000, 5001, 8291, 8000, 554, 9100, 161, 135. Check Port WAN: danh sách 46 cổng `TopWanPorts` ở `Constants`.
- OS theo TTL: 128 Windows, 64 Linux/macOS/Android, 255 thiết bị mạng.
- Liên kết: website `https://hachihi.vn`, hỗ trợ `https://support.hachihi.vn`, góp ý `https://forms.gle/oxzHNchN4s2ucKKh6`, kho `haihoanggmail/scanip`.
