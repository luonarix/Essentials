# Đo khung hình trước khi làm lại giao diện (1.5.0, code 46)

## Cách đo

1. Mở **Giấy phép & bản quyền** từ cuối màn hình chính, giữ lâu dòng
   **Essentials <phiên bản>** để mở màn **Đo khung hình**.
2. Bật **Bật đo khung hình**. Bộ đo dùng `Choreographer.FrameCallback`, chỉ
   chạy khi được bật và tự dừng ở cuối mỗi kịch bản.
3. Lần lượt thực hiện mỗi thao tác 10 lần:
   - mở rồi đóng dock;
   - mở rồi đóng 3 tab liên tiếp;
   - thu rồi mở tay nắm;
   - vào rồi thoát màn Bấm giờ;
   - xoay màn hình.
4. Bấm **Xuất báo cáo**. Tệp được ghi vào
   `Android/data/dev.local.essentials/files/perf-frames.txt`.

Mỗi khung được tính giật khi khoảng cách giữa hai vsync lớn hơn 1.5 chu kỳ làm
tươi (1.5 × 16.7 ms ở 60 Hz). Báo cáo ghi số khung, p95, p99, phần trăm khung
giật và khung tệ nhất; mỗi kịch bản giữ 10 lần chạy gần nhất.

## Số liệu TRƯỚC khi sửa

Chưa có số liệu: môi trường xây dựng hiện tại không có thiết bị hay trình giả
lập để chạy ứng dụng. Bảng dưới đây để trống có chủ đích, không điền số ước
lượng.

| Kịch bản | Máy đo | Số khung | p95 (ms) | p99 (ms) | Khung giật |
|---|---|---|---|---|---|
| Mở/đóng dock | chưa đo | — | — | — | — |
| Mở/đóng 3 tab | chưa đo | — | — | — | — |
| Thu/mở tay nắm | chưa đo | — | — | — | — |
| Vào/ra Bấm giờ | chưa đo | — | — | — | — |
| Xoay màn hình | chưa đo | — | — | — | — |

Tiêu chí đạt ở `docs/perf-after.md`: p95 ≤ 16.7 ms và khung giật ≤ 3% cho mọi
kịch bản trên cùng một máy tầm trung. Khi có máy, chạy bộ đo này trên bản dựng
trước khi sửa, lưu lại, rồi so với bản sau trên đúng thiết bị đó.
