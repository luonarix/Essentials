# Đo khung hình sau khi làm lại giao diện (1.5.0, UI v2)

## Cách đo

Bộ đo giống hệt `docs/perf-before.md`: mở **Giấy phép & bản quyền**, giữ lâu
dòng phiên bản để vào **Đo khung hình**, bật đo, lặp mỗi thao tác 10 lần, rồi
xuất `Android/data/dev.local.essentials/files/perf-frames.txt`.

Đo trên đúng thiết bị đã dùng cho bản trước, cùng độ sáng, cùng chế độ làm
tươi, không cắm sạc, ứng dụng nguội sau khi khởi động lại máy.

## Số liệu SAU khi sửa

Chưa có số liệu: môi trường xây dựng hiện tại không có thiết bị hay trình giả
lập để chạy ứng dụng. Bảng để trống có chủ đích, không điền số ước lượng.

| Kịch bản | Máy đo | Số khung | p95 (ms) | p99 (ms) | Khung giật |
|---|---|---|---|---|---|
| Mở/đóng dock | chưa đo | — | — | — | — |
| Mở/đóng 3 tab | chưa đo | — | — | — | — |
| Thu/mở tay nắm | chưa đo | — | — | — | — |
| Vào/ra Bấm giờ | chưa đo | — | — | — | — |
| Xoay màn hình | chưa đo | — | — | — | — |

Tiêu chí đạt: p95 ≤ 16.7 ms (một chu kỳ 60 Hz) và khung giật ≤ 3% cho mọi
kịch bản, đo trên cùng thiết bị với bản trước.

## Thay đổi ảnh hưởng tới số khung

- Mở dock, mở tab, kéo đổi thứ tự, nhấn nút và công tắc dùng
  `Motion.spring()`; chỉ thuộc tính biến đổi và độ mờ được chạy mỗi khung.
- Tay nắm chỉ gọi `updateViewLayout` hai lần cho mỗi lần thu/mở: một lần nới
  cửa sổ, một lần thu lại; phần chuyển động nằm trong view con.
- Đóng tab không còn thu chiều cao `LayoutParams` theo từng khung; các tab
  còn lại được đo lại một lần rồi trượt về chỗ mới bằng `translationY`.
- Không còn hiệu ứng xuất hiện lần lượt khi mở màn hình.
- Lớp cứng chỉ bật trong lúc chạy hoạt ảnh và tắt ngay khi kết thúc.

## Ảnh chụp

Chưa chụp được vì không có thiết bị trong môi trường này. Xem
`docs/screens-1.5.0/README.md` để biết danh sách màn hình cần chụp ở cả hai
bảng màu.
