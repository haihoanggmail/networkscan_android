# HACHIHI Network Scanner (Android) v5.0.17: kết quả rà soát và đề xuất cho đội dev

Gói được rà soát: `networkscan_code_1.zip` (`versionName 5.0.17`, `versionCode 5017`, khoảng 13.000 dòng Kotlin).
So sánh với: bản rà soát trước (v3.0.1) và file yêu cầu `YEU_CAU_SUA_ANDROID_HACHIHI.md`.

> **Phạm vi và giới hạn.** Đây là rà soát code tĩnh. **Chưa build, chưa chạy test, chưa chạy trên máy thật** (không có Android SDK). Vì vậy tài liệu này không khẳng định "chạy được". Những chỗ ghi "đạt" nghĩa là code đọc lên đúng hướng, vẫn cần đội dev chạy `./gradlew test` và thử trên thiết bị. Đã kiểm tra bằng script: 478 khóa `R.string` được dùng đều có trong `values/` và `values-en/`; hai file cùng 484 khóa; định dạng tham số `%1$s` khớp nhau; không còn chuỗi tiếng Việt viết cứng trong `.kt`.

---

## 1. Kết luận ngắn

Bản này **đã làm gần hết** các hạng mục P0 của file yêu cầu, chất lượng tốt hơn rõ rệt so với v3.0.1. Còn **4 lỗi/rủi ro cần sửa trước khi phát hành**, **6 điểm nên sửa**, và **3 hạng mục còn thiếu so với đặc tả** (xem mục 3, 4, 5).

Khuyến nghị: chưa phát hành. Sửa các mục A1–A4, build, chạy test, thử trên ít nhất 3 máy thật (Android 10, 12, 14 trở lên), rồi mới đưa ra người dùng.

---

## 2. Đối chiếu với file yêu cầu cũ

| # | Hạng mục P0 trong file yêu cầu | Kết quả | Ghi chú |
|---|---|---|---|
| 1 | MAC qua NBNS, `macSource` | Đạt (cần chạy thử) | `NbnsInfo(name, mac)`, ưu tiên `sadp > snmp > nbns > arp`. SNMP chỉ ở chế độ Sâu |
| 2 | Slack (tin, file), Telegram `sendDocument`, Webhook | Đạt | `chat.postMessage` có kiểm tra `ok`; luồng 3 bước `getUploadURLExternal`, upload, `completeUploadExternal`; đã có `baseUrl` để test bằng máy chủ giả |
| 3 | Token lưu an toàn, `allowBackup=false` | Đạt một phần | Có `SecretVault` (AES-256-GCM, Keystore), che token, di chuyển dữ liệu cũ. Còn lỗi (A1) |
| 4 | Sơ đồ chuỗi router | Đạt (cần chạy thử) | `TopologyBuilder`: chuỗi hop đảo, gắn thiết bị theo /24, có chọn router chính thủ công, có test. Còn lỗi nhỏ (B5) |
| 5 | Chạy nền, `MulticastLock`, thông báo | Đạt một phần | Có Foreground Service, `MulticastLock` đúng phạm vi, `WorkManager`, xin quyền thông báo. Còn rủi ro Android 15 (A2) và cảnh báo giả (A3) |
| 6 | Đa ngôn ngữ | Đạt | 484 chuỗi mỗi ngôn ngữ, `AppCompatDelegate.setApplicationLocales`. Còn một điểm nhỏ (B6) |
| 7 | Cập nhật app và OUI | Đạt một phần | OUI có 2 nguồn, so SHA-256, theo lịch. Cập nhật app chỉ kiểm tra và mở trang phát hành (B2, B3) |
| 8 | Nút Góp ý | Đạt | `AppInfo.FEEDBACK_URL = https://forms.gle/oxzHNchN4s2ucKKh6`, dùng ở màn "Về" |
| 9 | Hiệu năng quét | Đạt một phần | Đã giảm đồng thời (32 hoặc 48), có `cancelAllActiveProcesses`. Còn tác dụng phụ (B1) |
| 10 | So sánh không ghép theo hãng | Đạt (cần chạy thử) | `SnapshotComparer` có đối chiếu, không ghép chỉ vì cùng hãng, có 5 test |
| 11 | Cấu hình bảo mật | Đạt một phần | Có `networkSecurityConfig` chặn cleartext, tách TLS "tin tất cả" cho thiết bị LAN. **Chưa đổi package, chưa đổi khóa ký** (A4) |
| 12 | UX, thông báo cục bộ | Đạt | Có `LocalNotifier`, kênh thông báo, lý do xin quyền |

Điểm tốt nên giữ: thăm dò LAN dùng socket thô nên không bị chặn cleartext (kể cả tải UPnP XML); `AppLogger.redact` chặn token Slack, Telegram, Bearer trong log; `ScanCoordinator` tách trạng thái nền khỏi UI; mã lõi tách khỏi UI nên test được trên JVM.

---

## 3. Lỗi và rủi ro cần sửa trước khi phát hành (mức A)

### A1. `SecretVault`: lỗi Keystore làm mất token mà người dùng không biết

**Vị trí:** `core/SecretVault.kt`, `engine/StorageRepository.kt`.

**Vấn đề.**
1. `getOrCreateKey()` bắt `Throwable` rồi **âm thầm dùng khóa tạm trong bộ nhớ** (`jvmFallbackKey`). Trên thiết bị thật, nếu Keystore lỗi (một số máy hãng, sau khi khôi phục máy, khóa bị vô hiệu), dữ liệu được mã hóa bằng khóa tạm sẽ **không giải mã được sau khi app khởi động lại**.
2. `decrypt()` lỗi thì trả về chuỗi rỗng. Cài đặt nạp lên với token rỗng. Lần lưu cài đặt kế tiếp ghi `encrypt("") = ""` lên file, **xóa vĩnh viễn** token cũ. Người dùng chỉ thấy cảnh báo không gửi được, không biết nguyên nhân.
3. `encrypt()` lỗi cũng trả về chuỗi rỗng, nghĩa là lưu cài đặt có thể **xóa token mà không báo**.

**Đề xuất.**
- Chỉ dùng khóa dự phòng khi chạy trong test JVM (kiểm tra `Build.VERSION.SDK_INT == 0` hoặc truyền khóa qua tham số). Trên Android thật, lỗi Keystore phải ném ngoại lệ có kiểm soát.
- Đổi `decrypt` trả về kết quả có trạng thái (`Result` hoặc `sealed class`): `Ok(value)`, `Empty`, `Failed`. Khi `Failed`: **giữ nguyên chuỗi đã mã hóa trên đĩa**, không ghi đè bằng rỗng, và hiện thông báo "Không đọc được token đã lưu, hãy nhập lại" trong Cài đặt.
- `saveSettings`: nếu ô token rỗng vì giải mã lỗi và người dùng chưa gõ gì, không ghi đè.
- Thêm test: khóa sai, dữ liệu hỏng, dữ liệu cũ dạng chữ thường, token rỗng.

### A2. Dịch vụ nền loại `dataSync` có giới hạn thời gian từ Android 15

**Vị trí:** `service/ScanForegroundService.kt`, `AndroidManifest.xml` (`targetSdk = 36`).

**Vấn đề.** Từ Android 15, dịch vụ `dataSync` chỉ được chạy tối đa khoảng 6 giờ mỗi 24 giờ; hết thời gian hệ thống gọi `Service.onTimeout(...)`, và nếu app không dừng dịch vụ kịp thì **app bị crash** (`RemoteServiceException`). Giám sát IP liên tục có thể chạy lâu hơn mức này. Code hiện **không có `onTimeout`**.

**Đề xuất.**
- Cài `onTimeout(startId, fgsType)` (API 35 trở lên): dừng giám sát, gửi thông báo "Giám sát đã tạm dừng do giới hạn của Android", cho nút bật lại.
- Cân nhắc loại dịch vụ phù hợp hơn cho giám sát dài hạn (`connectedDevice` cần quyền liên quan, `specialUse` cần khai báo lý do khi lên Google Play); đội dev kiểm tra chính sách hiện hành rồi chọn.
- Khi bấm Dừng ở thông báo, đảm bảo hủy cả giám sát lẫn quét (đã có `ScanCoordinator.stopAll()`).

### A3. Giám sát định kỳ gửi cảnh báo giả và lặp lại

**Vị trí:** `service/PeriodicWorkers.kt` (`PeriodicMonitorWorker`).

**Vấn đề.**
1. Worker ping gateway mỗi 15 phút. Khi người dùng **rời khỏi mạng** (ra khỏi nhà, đổi sang 4G), `detectLocalNetwork` trả về gateway của mạng di động hoặc rỗng, hoặc ping không tới gateway Wi-Fi cũ, dẫn tới cảnh báo "Gateway offline" **giả**, rồi gửi cả Slack, Telegram, Webhook.
2. Không có chống lặp giữa các lần chạy: mất mạng 1 giờ sẽ gửi 4 cảnh báo (mỗi 15 phút).
3. Worker không kiểm tra đang ở đúng mạng cần giám sát.

**Đề xuất.**
- Khi bật giám sát định kỳ, lưu **BSSID/SSID và gateway** của mạng được chọn. Worker chỉ cảnh báo khi đang kết nối **đúng mạng đó**; nếu đã rời mạng thì bỏ qua (không phải sự cố).
- Lưu trạng thái lần trước (đang offline hay không) và chỉ gửi khi **chuyển từ online sang offline** (và một tin "đã hoạt động lại"). Có thời gian chờ tối thiểu giữa các cảnh báo cùng loại (bản Windows `AlertService` đã có logic chống lặp để tham khảo).
- Yêu cầu hai lần ping thất bại liên tiếp trước khi cảnh báo, để tránh nhiễu.

### A4. Chưa đổi package, chưa có khóa ký phát hành

**Vị trí:** `app/build.gradle.kts`.

**Vấn đề.** Vẫn là `applicationId = "com.aistudio.hachihiscanner.kxmpzq"`. Bản `release` vẫn ký bằng khóa debug (`debug.keystore` không có trong gói nên build release sẽ lỗi). `metadata.json` vẫn khai báo năng lực Gemini không dùng.

**Đề xuất.**
- Chốt tên package (đề xuất `vn.hachihi.networkscanner`) **trước** khi phát hành đầu tiên: không đổi được sau khi lên Google Play. Đổi cả `namespace` nếu cần và cập nhật `FileProvider authorities`.
- Cấu hình ký bản `release` từ biến môi trường hoặc `keystore.properties` nằm ngoài kho mã; không commit khóa.
- Xóa `metadata.json` (hoặc phần Gemini).
- Chuẩn bị hai flavor: `play` (không có cập nhật tự kiểm tra hoặc không có `REQUEST_INSTALL_PACKAGES`) và `sideload` (APK trên GitHub). Chính sách Google Play không cho app phát hành trên Play tự cập nhật bằng cách tải APK.

---

## 4. Điểm nên sửa (mức B)

**B1. Hủy tiến trình `ping` dùng chung có thể làm hỏng việc khác.** `PingHelper.cancelAllActiveProcesses()` hủy **mọi** tiến trình `ping` đang chạy, và được gọi trong khối `finally` của quét LAN. Nếu lúc đó đang dò chuỗi router (`traceLocalHops`) hoặc giám sát IP, kết quả của chúng bị cắt ngang (rỗng). Đề xuất: gắn mỗi tiến trình với "nhóm" (scan, monitor, trace) và chỉ hủy nhóm đang dừng.

**B2. Cập nhật ứng dụng mới ở mức "kiểm tra và mở trang".** `AppUpdater` có so phiên bản, kiểm tra host (`github.com`, `*.githubusercontent.com`), đọc `digest` hoặc `SHA256SUMS.txt`, nhưng **không tải APK và không xác minh chữ ký**; `MainViewModel` chỉ mở `releases/latest` bằng `ACTION_VIEW`. Chấp nhận được cho v1 nếu ghi rõ trong tài liệu. Nếu muốn đúng đặc tả: tải APK về bộ nhớ riêng, kiểm SHA-256 và chữ ký trùng bản đang cài, rồi mở trình cài đặt hệ thống (flavor `sideload`). Khi theo chuyển hướng (`instanceFollowRedirects = true`), nên kiểm tra lại host sau mỗi lần chuyển hướng.

**B3. Cập nhật OUI ghi trực tiếp, ngưỡng kiểm tra yếu.** `OuiUpdater` ghi đè `oui_ieee.csv` bằng `writeBytes` (nếu app bị tắt giữa chừng file hỏng) và chỉ cần 5 dòng hợp lệ (`minRows = 5`) là chấp nhận file IEEE. Một lần tải bị cắt ngang vẫn có thể "hợp lệ". Đề xuất: ghi vào file tạm rồi `renameTo` (nguyên tử); đòi tối thiểu số dòng hợp lý (IEEE MA-L trên 20.000 dòng, file GitHub nhiều hơn 0 và có tiêu đề đúng); khi nạp lỗi thì **giữ bản cũ** và báo lỗi.

**B4. `AppLogger.redact` chưa che hết URL webhook.** Mẫu hiện chỉ che `https://hooks.*` (Slack). URL webhook Discord (`discord.com/api/webhooks/...`), Microsoft Teams (`*.webhook.office.com/...`) và webhook tự dựng không được che. Thông báo lỗi từ `HttpURLConnection` có thể chứa URL đầy đủ. Đề xuất: che **mọi** URL có đường dẫn dài trong thông báo lỗi, hoặc không đưa URL vào thông báo lỗi; thêm test redact cho Discord/Teams.

**B5. Sơ đồ mạng ngang ngược.** Trong `TopologyBuilder`, `parentMinTierY` khi `horizontal = true` dùng `it.x` mà không nhân `sign`, nên khi bật cả "đảo chiều" và "ngang" vị trí hàng lá có thể tính sai. Thêm test bố cục cho 4 tổ hợp `invert × horizontal`. Nên giới hạn số cột theo độ rộng màn hình để không tràn khi một router có hàng trăm thiết bị.

**B6. Ngôn ngữ khi khởi động.** Lựa chọn ngôn ngữ lưu trong cài đặt, nhưng `AppCompatDelegate` trên Android dưới 13 cần đăng ký `AppLocalesMetadataHolderService` (`autoStoreLocales`) để nhớ ngôn ngữ trước khi nạp cài đặt. Hiện có thể thấy màn hình tiếng Việt thoáng qua trước khi đổi sang English. Thêm dịch vụ metadata hoặc áp dụng ngôn ngữ sớm (trong `Application.onCreate`).

**B7. Cảnh báo kênh Webhook HTTP nội bộ.** `networkSecurityConfig` đặt `cleartextTrafficPermitted="false"` cho mọi host, nên webhook dạng `http://192.168.x.x/...` hoặc `http://may-chu-noi-bo/...` sẽ bị chặn. Đây là hành vi an toàn, nhưng cần **thông báo lỗi rõ** ("Chỉ chấp nhận HTTPS") thay vì lỗi mạng chung, và ghi trong hướng dẫn.

**B8. `redirect` và giới hạn tải.** `fetchText` và `downloadBytes` đọc toàn bộ phản hồi vào bộ nhớ không giới hạn. Đặt trần kích thước (ví dụ 10 MB cho JSON, 20 MB cho OUI) để tránh tốn bộ nhớ hoặc phản hồi độc hại.

---

## 5. Còn thiếu so với đặc tả (mức C)

- **ONVIF WS-Discovery (UDP 3702)** chưa có. Camera hiện nhận diện bằng SADP (Hikvision) và cổng (554, 8000, 37777...). Nhãn "IP Camera / ONVIF" chỉ là dự phòng, không phải dò thật. Nên thêm Probe WS-Discovery trong khoảng thời gian có `MulticastLock`.
- **SNMP chỉ chạy ở chế độ Sâu và khi cổng 161 mở.** Đúng thiết kế, nhưng nên ghi rõ trong UI để người dùng hiểu vì sao MAC có thể trống ở chế độ Nhanh.
- **Số ca test còn ít:** 27 ca ở 5 file, so với 116 ca của bản Windows (`tests/RunTests.cs`). Cần bổ sung ít nhất: `SecretVault` (lỗi), `OuiUpdater` (tải cắt ngang), `AppUpdater` (host, băm), bố cục sơ đồ 4 tổ hợp, `PeriodicMonitorWorker` (chống lặp), CSV injection, escape HTML trong báo cáo.

---

## 6. Việc cần làm theo thứ tự

1. **Build và chạy test.** `./gradlew test` rồi `./gradlew assembleDebug`. Sửa lỗi biên dịch nếu có. Ghi lại số ca đạt/lỗi.
2. **Sửa A1 đến A4** (token, dịch vụ nền Android 15, cảnh báo giả của worker, package/khóa ký).
3. **Sửa B1 đến B4**, thêm test tương ứng.
4. **Thử trên máy thật** theo kịch bản dưới đây.
5. **Bổ sung C** (ONVIF, test) nếu còn thời gian cho v1, nếu không đưa vào v1.1.

### Kịch bản thử trên máy thật

| Kịch bản | Mong đợi |
|---|---|
| Một router, quét Nhanh /24 | Số thiết bị lệch ±5% so với bản Windows; thiết bị có NetBIOS hiện MAC (`macSource = nbns`) |
| Hai router nối tiếp (ASUS 192.168.50.1 phía dưới MikroTik 192.168.1.1), máy cắm vào ASUS | Sơ đồ: Internet → 192.168.1.1 (chính) → 192.168.50.1 (phụ) → thiết bị; router không xuất hiện hai lần |
| Router không trả lời TTL-exceeded hoặc bật VPN | Quay về cách vẽ cũ, có chú thích; chọn thủ công được |
| Tắt màn hình khi quét Sâu 2 phút | Quét tiếp tục, thông báo tiến độ, nút Dừng hoạt động dưới 2 giây, không còn tiến trình `ping` |
| Giám sát IP chạy hơn 6 giờ trên Android 15 | Dừng có kiểm soát (không crash), có thông báo |
| Mang điện thoại ra khỏi mạng khi bật giám sát định kỳ | Không gửi cảnh báo "gateway offline" |
| Khôi phục máy/đổi máy, mở app | Báo "cần nhập lại token", không xóa im lặng |
| Gửi Slack/Telegram/Webhook (thử và báo cáo CSV) | Từng kênh một kết quả; CSV mở bằng Excel đúng tiếng Việt; log không chứa token |
| Tải OUI khi mất mạng giữa chừng | Giữ bản cũ, báo lỗi; số mục không giảm |
| Chuyển VI/EN khi đang quét | Kết quả quét giữ nguyên; không còn chữ Việt ở EN |
| Android 10, 12, 14, 15 và ít nhất 3 hãng (Samsung, Xiaomi, Pixel), 1 tablet | Không crash; quyền xin đúng lúc; giao diện không vỡ |

### Tiêu chí nghiệm thu v1

- Mục A đều đã sửa và có test; B1–B4 đã sửa.
- `./gradlew test` đạt toàn bộ; báo cáo thử máy thật cho mọi dòng ở bảng trên.
- Không có bí mật trong log (`adb logcat`), trong file dữ liệu thường, trong bản sao lưu.
- Đã chốt package và khóa ký; build `release` chạy được từ CI.

---

## 7. Ghi chú cho chủ sản phẩm

Những điểm cần quyết định (không phải lỗi):
1. **Tên package** cuối cùng (không đổi được sau khi lên Play).
2. **Kênh phát hành:** Google Play, APK trên GitHub, hay cả hai (ảnh hưởng tới cập nhật tự động và quyền cài đặt).
3. **Loại dịch vụ nền** cho giám sát dài hạn (mục A2), vì mỗi lựa chọn có yêu cầu riêng khi lên Play.
4. **Ngưỡng nghiệm thu nhận diện hãng** (hiện đề xuất ≥ 85% với thiết bị đọc được MAC).

Liên hệ: Hải Hoàng, 09-1800-1944. Góp ý: https://forms.gle/oxzHNchN4s2ucKKh6.

---

## 8. Bổ sung sau khi nhận `networkscan_code_2.zip` (cùng `versionName 5.0.17`)

**Đã so sánh với bản trước:** các file `SecretVault`, `ScanForegroundService`, `PeriodicWorkers`, `PingHelper`, `OuiUpdater`, `AppLogger`, `TopologyBuilder`, `build.gradle.kts` **giống hệt**. Nghĩa là **A1–A4 và B1–B5 chưa được sửa**. Vẫn chưa build, chưa chạy test (không có Android SDK).

**Có gì mới trong bản này:**
- GitHub Actions `.github/workflows/build-apk.yml`: chạy test, build debug và release, tạo `SHA256SUMS.txt`, tự phát hành khi đẩy tag `v*`.
- Máy tính mạng con (`NetworkUtils.calculateSubnetInfo`), README cập nhật.
- Màn "WiFi đã lưu" lưu thêm mật khẩu người dùng tự nhập (mã hóa bằng `SecretVault`), kiểu mã hóa, chế độ kết nối, ẩn/hiện, sao chép.
- Quét Wi-Fi: kiểm tra dịch vụ vị trí, nghe `SCAN_RESULTS_AVAILABLE_ACTION`, đòi cả quyền vị trí lẫn Wi-Fi lân cận (`&&`).
- Số ca test: 29 (trước 27).

### Vấn đề mới

**N1 (mức A): CI ký bản release bằng khóa debug tạo ngẫu nhiên.** Workflow tạo `debug.keystore` mới bằng `keytool` nếu thiếu file. Mỗi lần chạy CI sẽ có khóa **khác nhau**, nên hai APK phát hành liên tiếp có **chữ ký khác nhau** và người dùng **không cập nhật đè được** (phải gỡ rồi cài lại, mất dữ liệu). Bản phát hành công khai trên GitHub cũng không đáng tin vì khóa là khóa debug. Cần: một khóa phát hành cố định, lưu trong GitHub Secrets (base64), workflow đọc khóa từ Secrets và **dừng với lỗi** nếu thiếu khi build tag `v*`. Không commit khóa vào kho. Đây cũng là điều kiện để `AppUpdater` xác minh chữ ký trùng bản đang cài sau này.

**N2 (mức B): mật khẩu Wi-Fi sao chép vào clipboard không đánh dấu nhạy cảm.** `copyToClipboard` dùng `ClipData.newPlainText` rồi hiện toast kèm **giá trị đã sao chép** (`action_copied_fmt`, có `value`), nghĩa là mật khẩu hiện ra màn hình. Đề xuất: đặt `ClipDescription.EXTRA_IS_SENSITIVE` (Android 13 trở lên) hoặc `android.content.extra.IS_SENSITIVE`; không hiện giá trị trong toast; tự xóa clipboard sau khoảng 30–60 giây; mặc định che mật khẩu trong danh sách (đã có nút hiện/ẩn).

**N3 (mức B): `configuredNetworks`.** Từ Android 10 hàm này trả về rỗng cho app thường, nên "lấy từ cấu hình hệ thống" chỉ có tác dụng trên máy cũ. Hợp lý nếu chỉ coi là "cố gắng tối đa"; cần ghi rõ trong màn hình rằng Android **không cho đọc mật khẩu của mạng đã lưu**, mật khẩu là do người dùng tự nhập.

**N4 (mức C): `fine && nearby`.** Trên Android 13 trở lên cần cấp cả hai quyền mới quét được Wi-Fi. Nếu người dùng chỉ cấp một quyền, màn hình phải nói rõ thiếu quyền nào và có nút mở cài đặt, tránh hiện danh sách trống không giải thích.

### Thứ tự đề nghị

1. N1 và A4 (khóa ký, package), vì ảnh hưởng mọi bản phát hành.
2. A1, A2, A3.
3. B1–B4, N2.
4. Build, chạy test, thử máy thật theo bảng ở mục 6.
