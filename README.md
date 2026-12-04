# YangChat — Chat nhóm nhỏ bằng Java Swing & TCP

Phát triển trực tiếp từ repo **Yang**, giữ lịch sử, tác giả, form NetBeans và
[bản nguồn cũ](https://github.com/nguyenhonggiang2407/Yang/tree/master/legacy). Một server, một phòng, tối đa 16 client.
Đây là ứng dụng desktop; bản tải thử nằm trong
[GitHub Release YangChat 1.0.0](https://github.com/nguyenhonggiang2407/Yang/releases/tag/yangchat-v1.0.0).

![YangChat chạy thật: ba thành viên và hội thoại thử](docs/screenshots/client-chi-three-members.jpg)

**Đã kiểm tra:** [CI 18/18 test](https://github.com/nguyenhonggiang2407/Yang/actions/runs/47054433036)
ở commit ứng dụng `56d2459`, không skip; bản Windows portable đã chạy từ ZIP
giải nén với một server và ba client. Đã xác minh gửi/nhận Unicode, rời/vào lại
và thông báo khi server dừng. [Bằng chứng và phạm vi kiểm tra](docs/VALIDATION.md).

## Tải và chạy

**Windows x64:** [tải bản portable kèm Java](https://github.com/nguyenhonggiang2407/Yang/releases/download/yangchat-v1.0.0/YangChat-1.0.0-windows-x64.zip), giải nén **toàn bộ** rồi mở
`YangChat.exe`. Bản portable kèm Java runtime, không cần cài Java/admin/MSI.
Giữ `app/` và `runtime/` cạnh exe. Bản build chưa ký số; không cần đổi cài đặt
bảo mật để đọc source hoặc dùng bản JAR với Java đã có.

1. Chọn **Mở máy chủ**, giữ cổng `1201`, bấm **Mở phòng**.
2. Chọn **Mở client** nhiều lần (hoặc chạy exe lần nữa), nhập tên khác nhau như
   An, Binh, Chi và bấm **Kết nối**. Giữ máy chủ `127.0.0.1`, cùng cổng server.
3. **Enter** gửi, **Shift+Enter** xuống dòng, **Ctrl+L** chuyển tới ô nhập.
   **Rời phòng** giữ hội thoại/bản nháp trong cửa sổ; **Kết nối** để vào lại.
4. Dừng server hoặc đóng cửa sổ server để kết thúc phòng. Client hiện mất kết nối,
   ngừng gửi và cho kết nối lại sau khi server được mở lại.

**Bản JAR đa nền tảng:** [tải ZIP Java 17+](https://github.com/nguyenhonggiang2407/Yang/releases/download/yangchat-v1.0.0/YangChat-1.0.0-jar.zip), giải nén và dùng launcher
`.cmd` (Windows) / `.sh` (Linux/macOS), hoặc `java -jar YangChat.jar`.
Cần **Java 17+ có hỗ trợ desktop**, không dùng headless JRE. Native Windows và
Linux/Xvfb được kiểm tra riêng; không coi đây là bản native macOS đã kiểm thử.

[SHA256SUMS.txt](https://github.com/nguyenhonggiang2407/Yang/releases/download/yangchat-v1.0.0/SHA256SUMS.txt)
và [verification.json](https://github.com/nguyenhonggiang2407/Yang/releases/download/yangchat-v1.0.0/verification.json)
đi kèm Release. Đã tải lại cả bốn tệp công khai: HTTP 200 và checksum khớp
([bằng chứng](docs/evidence/release-public-20261203.json)).

## Chức năng và cách xử lý lỗi

- Phòng chung nhiều client, danh sách thành viên cập nhật khi vào/rời, tên duy nhất.
- Tin Unicode, thời gian server, hiển thị dạng văn bản; không chạy HTML người gửi.
- Trạng thái kết nối rõ; lỗi tên trùng, địa chỉ/cổng, server ngừng hiện ngay cửa sổ.
- Kết nối lại thủ công; không tự gửi lại tin có kết quả chưa chắc chắn.
- Bản nháp được giữ đến khi nhận echo từ server. Echo chưa chứng minh mọi người
  đã đọc tin. Tin chưa xác nhận không được tự coi là đã giao thành công.
- Giao diện thu gọn, danh sách thành viên, thao tác bàn phím và đóng cửa sổ sạch.
- Nhánh phát triển mới: nút **Lưu hội thoại** xuất nội dung đang hiển thị thành tệp UTF-8 cục bộ, không tự lưu và không ghi đè tệp có sẵn. Tệp không mã hóa; không chứa bản nháp chưa gửi. Chưa có trong Release 1.0.0.
- Socket đọc/ghi ngoài Swing EDT, hàng gửi có giới hạn để client chậm không giữ cả phòng.

## Chạy từ source

Cần JDK 17+, Maven 3.9+:

```sh
git clone https://github.com/nguyenhonggiang2407/Yang.git
cd Yang
mvn verify
java -jar target/YangChat.jar
```

Chạy riêng vai trò từ terminal (không tự mở LAN):

```sh
java -jar target/YangChat.jar --server --start --port 1201
java -jar target/YangChat.jar --client --name An --connect
java -jar target/YangChat.jar --client --name Binh --connect
java -jar target/YangChat.jar --client --name Chi --connect
```

Trên CI Linux, `xvfb-run -a mvn verify -Djava.awt.headless=false` chạy cả Swing test.
Headless thực chỉ chạy test TCP và bỏ qua GUI; không dùng số test đó để khẳng định
đã thử desktop. NetBeans vẫn có source/form cũ; cấu hình Java 17 và main YangChat.
Build Maven không sử dụng `.class` có sẵn trong lịch sử `build/`.

## LAN và giới hạn

Mặc định server chỉ bind **127.0.0.1**. Chỉ bật ô **Cho phép LAN** trước khi mở phòng
(hoặc `--server --start --lan`). Client khác dùng `--host <địa-chỉ-LAN-máy-chủ>` và
cùng cổng. Nếu firewall chặn, nhờ người quản trị mạng kiểm tra; app không đổi rule.
**Chưa có xác thực/TLS**: chỉ dùng dữ liệu thử trong mạng nội bộ tin cậy, không
forward port/router ra Internet. Chưa kiểm thử LAN trên nhiều máy thật.

Tên tối đa 20 đơn vị UTF-16; tin tối đa 1.000; tối đa 16 thành viên. Chỉ một phòng,
không file, tài khoản, đồng bộ, server đám mây hoặc lịch sử bền vững. Hội thoại/bản
nháp mất khi đóng cửa sổ; transcript rất dài được rút gọn trong bộ nhớ.

## Kiểm thử, nguồn và giấy phép

[Báo cáo kiểm thử và ảnh đang chạy](docs/VALIDATION.md) ·
[Kiến trúc/protocol](docs/ARCHITECTURE.md) · [Nguồn cũ](https://github.com/nguyenhonggiang2407/Yang/tree/master/legacy) ·
[Thông báo nguồn](THIRD_PARTY_NOTICES.md) · [MIT phạm vi mã mới](LICENSE)

Ghi chú `@author Admin`, form và tác giả Git cũ được giữ. Mã mới có hỗ trợ AI;
không gán lại quyền tác giả của mã kế thừa. Runtime Windows giữ giấy phép riêng
trong `runtime/legal`. Không có ảnh/font bên ngoài trong ứng dụng.
