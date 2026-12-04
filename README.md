# Essentials

> Thanh bên nổi đa năng cho Android — viết thuần SDK Java, không root, không AndroidX, không quảng cáo, không kết nối internet.

![Android](https://img.shields.io/badge/Android-7.0%2B-3DDC84?logo=android&logoColor=white)
![Java](https://img.shields.io/badge/Java-8-ED8B00?logo=openjdk&logoColor=white)
![License](https://img.shields.io/badge/license-All%20Rights%20Reserved-red)

**Essentials** là một overlay sidebar chạy trên mọi ứng dụng Android. Chạm vào tay
nắm ở mép phải để mở **dock**: menu cố định một bên, các tab công cụ xếp dọc bên
cạnh và có thể mở nhiều tab cùng lúc. Toàn bộ giao diện, hiệu ứng và tiện ích được
viết bằng Java thuần trên SDK — không Gradle, không thư viện ngoài.

- **Tác giả:** Nguyễn Nhật Minh Hoàng
- **Nền tảng:** Android 7.0 (API 24) trở lên
- **Phiên bản:** 1.5.1 — 27 công cụ, đánh số lại từ dòng 9.x (bản 10.0 cũ nay là 1.0.0)

---

## Tính năng

### Thanh bên & dock đa tab

- Tay nắm nổi ở mép phải, kéo dọc để đổi vị trí (tự lưu), chạm để mở/đóng dock.
- **Tự thu vào mép** sau 3 giây: thu còn một vạch mảnh, mờ 50%, vẫn kéo được.
- **Xoay màn hình**: thanh bên tự đặt lại về giữa; vạch thu vào mép giữ nguyên
  độ dày ở cả chiều dọc và chiều ngang.
- **Menu luôn hiện** khi dock mở. Mở công cụ không làm menu biến mất.
- **Menu cuộn một cột**: hiện 6 tiện ích, nhiều hơn thì lướt dọc — không còn
  chia thêm cột làm menu tràn ra ngoài ở chế độ ngang.
- **Nhấn giữ để đổi thứ tự**: giữ một tiện ích rồi kéo lên/xuống, thứ tự được
  lưu lại; nút **Sửa thanh bên** luôn ghim ở đáy menu, ngăn cách bằng một vạch
  ngang và đứng yên khi cuộn.
- **Nhiều tab cùng lúc**: Ghi chú, Âm lượng, Chụp màn hình, Sửa thanh bên,
  Chi tiết ghi chú — xếp dọc trong cột cuộn được.
- Nút `×` chỉ đóng tab đó; công cụ đang mở có **viên nền tông** phía sau icon.
- Menu tự ẩn sau 12 giây khi không có tab nào mở.
- Bề mặt đặc theo tông (không khung, không kính mờ), chuyển động theo token
  90/200/300ms và tự tắt khi hệ thống tắt hiệu ứng.

### Công cụ

27 công cụ, chia theo nhóm:

| Nhóm | Công cụ |
|---|---|
| Chụp ảnh | Chụp toàn màn hình, chọn vùng trên khung hình đóng băng, lưu vào thư viện ảnh — **không popup quyền** |
| Âm thanh | Thanh âm lượng nhạc / chuông / báo thức; xoay vòng Chuông → Rung → Im lặng |
| Tiện ích | Đèn pin, ghi chú (soạn nhanh ngay trong tab), bấm giờ, quy đổi đơn vị |
| Đo & ngẫu nhiên | Thước đo lưới dp/px, bộ đếm nhiều ô kèm xúc xắc / đồng xu / số ngẫu nhiên |
| Văn bản | Lịch sử clipboard, đoạn văn mẫu ghim sẵn, mã QR offline từ văn bản |
| Màn hình | HUD CPU / FPS / RAM / nhiệt độ, giữ sáng, khoá cảm ứng, soi màu Hex, màn hình đen |
| Chiến đấu | Tâm ngắm ảo, 4 hẹn giờ song song (kèm lời nhắc khi hết giờ), khoá độ sáng, khoá xoay, Không làm phiền |
| Tự động hoá | Tự động chạm một điểm, cảnh báo ngưỡng pin, ảnh tham chiếu nổi |
| Bảo mật | Tạo mật khẩu mạnh bằng `SecureRandom` — hoàn toàn offline |
| Ghi chú | Bảng nháp ghim nổi trên màn hình |
| Giao diện | Ripple lan từ đúng toạ độ chạm, phản hồi nhún, cascade nội dung, animation màn hình |

### Quyền riêng tư

- **Không có quyền `INTERNET`**: ứng dụng không thể gửi dữ liệu ra ngoài.
- Không analytics, không quảng cáo, không tài khoản.
- Ghi chú lưu cục bộ trong `SharedPreferences`; ảnh lưu trong thư viện ảnh của máy.

---

## Yêu cầu

- Android **7.0 (API 24)** trở lên.
- Quyền **Hiển thị trên ứng dụng khác** (`SYSTEM_ALERT_WINDOW`).
- Quyền thông báo (Android 13+) cho foreground service.
- **Trợ năng (Accessibility)** — bật thủ công một lần, dùng cho chụp màn hình
  không popup và soi màu.
- Quyền Camera chỉ khi dùng đèn pin.

## Cách dùng

- Chạm tay nắm → dock mở; chạm lại hoặc chạm ra ngoài để đóng.
- Chạm một mục trong menu để mở tab hoặc chạy hành động.
- Tab đang mở có viền sáng; chạm lại nút đó để đóng tab.
- Kéo tay nắm để đổi vị trí; giữ nguyên sẽ tự thu vào mép sau 3 giây.
- Tab Chụp màn hình: chọn **Toàn màn hình** hoặc **Chọn vùng**;
  ảnh lưu ngay, không có hộp thoại xin quyền.

---

## Kiến trúc

| File | Vai trò |
|---|---|
| `MainActivity` | Màn hình chính: bật/tắt thanh bên, mở nhanh |
| `SidebarService` | Foreground service vẽ tay nắm, dock, tab, HUD và overlay |
| `Side` | Danh sách mục, vị trí tay nắm, cờ HUD / caffeine, migration |
| `ShotService` | `AccessibilityService`: chụp ảnh + `performGlobalAction` |
| `Shots` | Lưu ảnh vào thư viện ảnh |
| `Stats` | Đọc CPU, FPS, RAM cho HUD |
| `Notes` | Kho ghi chú JSON cục bộ |
| `Torch` | Điều khiển đèn flash |
| `AddShortcutActivity` | Thêm shortcut ứng dụng vào menu |
| `Snippets` | Lưu lịch sử clipboard và đoạn văn mẫu ghim sẵn |
| `RulerView` | Vẽ lưới đo dp/px và tâm đo trên overlay |
| `QrCode` | Bộ mã hoá QR thuần Java (byte mode, mức M, version 1–40) |
| `Crosshair`, `CrosshairView` | Cấu hình và vẽ tâm ngắm overlay |
| `RefImageActivity` | Chọn ảnh thư viện rồi chuyển URI về thanh bên |
| `AboutActivity` | Màn hình giấy phép và bản quyền |
| `NotesActivity`, `StopwatchActivity`, `ConverterActivity` | Công cụ toàn màn hình |
| `Ui`, `TouchFade` | Màu/khung, layout helper, ripple và animation |

- Không dùng AndroidX / Material / Gradle.
- Không dùng lambda (giới hạn `javac -source 8` với `android.jar`); dùng anonymous class.
- Build bằng `aapt2` → `javac` → `d8` → `zipalign` → `apksigner`.

## Build từ mã nguồn

Yêu cầu: JDK 21, `aapt2` + `zipalign` (arm64 static), `d8.jar` + `apksigner.jar`
(build-tools 36), `android.jar` API 35. Đường dẫn công cụ và thư mục output nằm ở
đầu `build.sh`.

```bash
./build.sh
```

Đổi `VERSION_NAME` / `VERSION_CODE` ở đầu `build.sh` trước khi phát hành.

> **Lưu ý bảo mật:** không commit keystore, mật khẩu ký app hay file APK đã build.
> Hãy dùng keystore riêng của bạn khi phát hành bản public.

## Giới hạn đã biết

- Cửa sổ `FLAG_SECURE` (ngân hàng, DRM) sẽ ra ảnh đen khi chụp / soi màu.
- `takeScreenshot` cách nhau tối thiểu ~333ms.
- Chế độ Im lặng có thể bị chính sách Không làm phiền chặn.
- Khoá cảm ứng chỉ chặn chạm của ứng dụng; cử chỉ thanh trạng thái / rèm của
  hệ thống vẫn hoạt động.
- Cờ giữ sáng màn hình trên overlay có thể bị một số ROM bỏ qua.

---

## Đóng góp

Issue và pull request đều được hoan nghênh. Khi sửa code, giữ đúng phong cách hiện
tại: Java 8, không lambda, không thư viện ngoài, toàn bộ UI tạo bằng code.

Pull request chỉ là đề xuất: việc gửi mã không tự động cấp quyền phân phối lại.
Mã được chấp nhận sẽ thuộc dự án và chỉ được dùng theo [LICENSE](LICENSE) của
kho này — không được phát hành lại, fork thành sản phẩm riêng hay phân phối APK
đã sửa. Bằng việc gửi issue hoặc pull request, bạn đồng ý cho tác giả sử dụng nội
dung đóng góp đó theo các điều khoản này.

## Giấy phép

**All rights reserved** — bản quyền thuộc về **Nguyễn Nhật Minh Hoàng**, không
phát hành theo giấy phép nguồn mở nào. Xem file [LICENSE](LICENSE) để biết văn
bản đầy đủ.

Được phép:

- Đọc, nghiên cứu và đánh giá mã nguồn.
- Cài đặt và dùng bản chính thức, không chỉnh sửa, cho mục đích cá nhân và
  phi thương mại trên thiết bị của bạn.
- Trích dẫn ngắn kèm ghi nguồn khi review hoặc thảo luận.

Không được phép khi chưa có văn bản đồng ý của tác giả:

- Sao chép, đăng lại, phân phối lại mã nguồn hoặc APK, dù chỉ một phần.
- Sửa đổi, chuyển thể, port sang nền tảng khác hoặc tạo sản phẩm phái sinh.
- Đưa mã nguồn vào project, ứng dụng hay repository khác.
- Bán, cho thuê, cấp phép lại hoặc khai thác thương mại dưới bất kỳ hình thức nào.
- Xoá hoặc sửa thông báo bản quyền.

Lưu ý: GitHub cho phép **fork** repository công khai theo Điều khoản dịch vụ của
GitHub, nhưng bản fork vẫn phải tuân theo giấy phép này và không được phát hành
như một sản phẩm riêng, không được phân phối hay dùng cho mục đích thương mại.

Copyright © 2026 **Nguyễn Nhật Minh Hoàng**. Mọi quyền được bảo lưu.

Trong ứng dụng, mục **Giấy phép & bản quyền** ở cuối màn hình chính mở bản tóm tắt
các quyền trên, kèm số phiên bản đang cài.

## Miễn trừ trách nhiệm

Đây là dự án cá nhân, không liên kết với Google hay bất kỳ nhà sản xuất thiết bị nào.
Bạn tự chịu trách nhiệm khi cài đặt và sử dụng. Một số tính năng phụ thuộc vào
phiên bản Android và chính sách của từng thiết bị.
