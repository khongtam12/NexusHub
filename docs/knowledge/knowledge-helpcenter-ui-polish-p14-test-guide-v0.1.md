# Hướng dẫn kiểm thử P14 — giao diện Help Center (v0.1)

Kèm theo `knowledge-helpcenter-ui-polish-plan-v0.1.md`. P8–P13 đã xong và đã
kiểm chứng tự động; phần còn lại là nhìn bằng mắt.

Cấu trúc mỗi mục: **Làm** / **Kỳ vọng** / **Nếu sai**.

---

## 0. Chuẩn bị

**Làm.**
1. Backend đã chạy sẵn (đã build lại với code mới): postgres, rabbitmq, redis,
   identity-service, membership-service, workspace-service, knowledge-service,
   api-gateway. Kiểm tra nhanh: `docker compose ps`.
2. Chạy frontend từ terminal:
   ```
   cd D:\NexusHub\frontend\web
   npm run dev
   ```
3. Đăng nhập vào `http://localhost:3000` bằng tài khoản có quyền
   `knowledge:publish_articles`.

**Dữ liệu thật đang có** (tenant `e75291af-53fd-41c4-8ae2-b9aa83c61229`):

| Bài | Trạng thái | Help Center | Folder |
|---|---|---|---|
| `cccc` | PUBLISHED | Bật | jjj |
| `Knowledge explained \| Intercom Help` | PUBLISHED | Bật | mmm |
| `Untitled` | DRAFT | Bật | (không có) |
| 5 bài Intercom/Saramin khác | DRAFT | Tắt | — |

Lưu ý quan trọng cho mục T9: cả 3 bài đang bật Help Center đều được bật **từ
trước** khi có cột `helpcenter_enabled_by`/`_at`, nên chúng sẽ hiện `—` ở cột
"Shown by"/thời điểm. Đó là **đúng**, không phải lỗi. Muốn thấy giá trị thật thì
làm T10.

---

## 1. Trang công khai — bố cục mới

### T1. Không còn header/footer của NexusHub

**Làm.** Mở `http://localhost:3000/help/e75291af-53fd-41c4-8ae2-b9aa83c61229`.

**Kỳ vọng.**
- Đầu trang là một **dải màu đậm (hero)**, góc trên trái là tên site
  (hiện đang là "Help Center").
- **Không** thấy nav Product/Solutions/Pricing/Customers, **không** thấy nút
  Login / Register / View dashboard / Start trial.
- Chân trang chỉ có một dòng chữ nhạt ở giữa: tên site. Không có 3 cột
  Product/Company/Resources của NexusHub.

**Nếu sai.** Báo lại đang thấy phần tử nào của NexusHub và ở trang nào.

### T2. Trang chủ hiện thẻ category, không phải danh sách bài

**Làm.** Vẫn ở trang trên.

**Kỳ vọng.**
- Giữa hero là dòng tiêu đề lớn = **tagline** đang đặt trong Settings.
- Dưới hero là các **thẻ category** có viền, mỗi thẻ gồm: icon thư mục, tên
  category (`jjj`, `mmm`), avatar + dòng `By Duc Truong · 1 article`, và một mũi
  tên bên phải đậm lên khi rê chuột.
- **Không** liệt kê thẳng tiêu đề từng bài viết ở trang này nữa.

**Nếu sai.** Chụp màn hình và ghi rõ thấy gì thay vì thẻ category.

### T3. Ô tìm kiếm trong hero

**Làm.** Gõ `ccc` vào ô tìm kiếm trên hero.

**Kỳ vọng.** Lưới category được thay bằng dòng `1 result for "ccc"` và một hàng
bài viết `cccc`. Xoá hết chữ thì quay lại lưới category.

**Nếu sai.** Ghi lại từ khoá đã gõ và kết quả nhận được.

### T4. Trang category (route mới)

**Làm.** Bấm vào thẻ `jjj`.

**Kỳ vọng.**
- URL đổi thành `/help/{tenantId}/collections/{folderId}`.
- Vẫn có hero (tên site + ô tìm kiếm) nhưng **không** có dòng tiêu đề lớn.
- Breadcrumb `All Collections > jjj`.
- Icon thư mục, tên `jjj` cỡ lớn, avatar + `By Duc Truong · 1 article`.
- Danh sách bài dạng **hàng có viền**, tiêu đề bên trái, mũi tên bên phải.

**Nếu sai.** Ghi URL thực tế và phần nào thiếu.

### T5. Breadcrumb 3 cấp ở trang bài viết

**Làm.** Từ trang category, bấm vào bài `cccc`.

**Kỳ vọng.**
- Breadcrumb `All Collections > jjj > cccc`.
- Bấm `jjj` quay lại trang category; bấm `All Collections` về trang chủ Help
  Center. Cấp cuối (`cccc`) là chữ xám, không bấm được.
- **Không** còn link "Back to help center" kiểu cũ và không còn dòng tên
  category viết hoa.

**Nếu sai.** Ghi rõ breadcrumb hiện ra mấy cấp và cấp nào bấm sai chỗ.

### T6. Byline và thời gian ở trang bài viết

**Làm.** Vẫn ở trang bài `cccc`.

**Kỳ vọng.**
- Dưới tiêu đề có avatar tròn (ảnh Google của bạn), dòng `By Duc Truong` và
  ngay dưới là `Updated <thời gian tương đối>` (ví dụ "Updated a day ago").
- **Kiểm tra múi giờ (bug B1 cũ):** thời gian tương đối phải hợp lý so với thời
  điểm bạn sửa bài lần cuối. Nếu bài vừa sửa vài phút trước mà hiện "7 hours
  ago" thì lỗi múi giờ chưa được sửa.

**Nếu sai.** Ghi thời gian hiện ra và thời điểm sửa thật.

### T7. Tìm kiếm từ trang con điều hướng về trang chủ

**Làm.** Ở trang bài viết, gõ `know` vào ô tìm kiếm trên hero rồi nhấn Enter.

**Kỳ vọng.** Chuyển về `/help/{tenantId}?q=know`, ô tìm kiếm đã điền sẵn `know`
và kết quả hiện bài `Knowledge explained | Intercom Help`.

**Nếu sai.** Ghi URL sau khi Enter.

### T8. Hồi quy bảo mật — nội dung không được lộ

Mục này **quan trọng nhất**. Sai ở đây là lỗi nghiêm trọng.

**Làm.**
1. Mở cửa sổ ẩn danh (chưa đăng nhập), vào
   `http://localhost:3000/help/e75291af-53fd-41c4-8ae2-b9aa83c61229`.
2. Duyệt qua cả 2 category, và gõ `untitled` vào ô tìm kiếm.

**Kỳ vọng.**
- Trang hiển thị bình thường dù chưa đăng nhập.
- Chỉ thấy đúng 2 bài: `cccc` và `Knowledge explained | Intercom Help`.
- Bài `Untitled` (DRAFT, dù đã bật Help Center) **không** xuất hiện, kể cả khi
  tìm kiếm.
- 5 bài DRAFT còn lại cũng không xuất hiện.

**Nếu sai.** Ghi tên bài bị lộ — báo ngay, dừng test.

---

## 2. Trang quản trị

### T9. Form không còn Logo và Primary color

**Làm.** Vào `http://localhost:3000/dashboard/knowledge/help-center`.

**Kỳ vọng.**
- Thẻ đầu tiên tên **Branding**, chỉ còn 2 ô: **Site name** và **Tagline**
  (kèm chú thích tagline là dòng tiêu đề lớn của trang chủ).
- **Không** còn ô "Logo URL", **không** còn ô chọn màu / mã hex.
- Dòng "Last updated" (nếu có) hiện đúng giờ máy bạn, **không lệch 7 tiếng**
  (bug B2 cũ).

**Nếu sai.** Ghi ô nào còn sót hoặc giờ hiện ra so với giờ thật.

### T10. Lưu và kiểm chứng trên trang công khai

**Làm.** Đổi Tagline thành `Advice and answers from the Duc team`, bấm **Save**,
rồi bấm **View public page**.

**Kỳ vọng.** Toast báo lưu thành công; trang công khai hiện đúng câu đó làm dòng
tiêu đề lớn giữa hero.

**Nếu sai.** Ghi thông báo lỗi.

### T11. Categories có dấu hiệu bấm được (yêu cầu R3)

**Làm.** Rê chuột lên từng dòng trong thẻ **Categories**.

**Kỳ vọng.**
- Dòng đổi nền sáng nhẹ, con trỏ thành hình bàn tay, và một **mũi tên phải hiện
  ra** ở cuối dòng; tooltip "Open in Content".
- Nhấn phím Tab để focus vào dòng đó: có viền focus màu cam, mũi tên cũng hiện.
- Bấm vào dòng `jjj` → chuyển sang trang Content đã lọc theo folder đó.

**Nếu sai.** Ghi rõ hiệu ứng nào không thấy.

### T12. Khối "Live articles" — ai đã bật, lúc nào (yêu cầu R5)

**Làm.** Cuộn xuống thẻ **Live articles**.

**Kỳ vọng.**
- Liệt kê đúng 2 bài đang công khai: `cccc` (jjj) và
  `Knowledge explained | Intercom Help` (mmm).
- Bài `Untitled` (DRAFT) **không** có trong danh sách này.
- Cột thông tin hiện `Uncategorized/jjj/mmm · Shown by — · —` — dấu `—` là
  **đúng** vì 2 bài này được bật từ trước khi có tính năng ghi dấu (xem §0).
- Mỗi dòng có nút **Open** mở đúng bài đó trên trang công khai.

**Nếu sai.** Ghi bài nào thừa/thiếu.

### T13. Ghi dấu người bật hoạt động thật

**Làm.**
1. Sang `/dashboard/knowledge/contents`, chọn bài `cccc`, dùng menu Actions →
   Help Center → **Hide from Help Center**.
2. Quay lại trang Help Center admin, xác nhận bài đã biến mất khỏi Live articles.
3. Bật lại: chọn `cccc` → Actions → Help Center → **Show on Help Center**.
4. Tải lại trang Help Center admin.

**Kỳ vọng.** Dòng `cccc` quay lại và giờ hiện `Shown by <tên bạn> · <ngày giờ vừa
bấm>` thay vì `—`. Giờ phải khớp giờ máy, không lệch 7 tiếng.

**Nếu sai.** Ghi giá trị hiện ra.

### T14. Thông tin tương tự trong trang sửa bài

**Làm.** Mở bài `cccc` để sửa (`/dashboard/knowledge/contents/{id}`), nhìn bảng
thông tin ở panel bên phải.

**Kỳ vọng.** Có thêm 2 dòng **Shown on Help Center by** và **Shown on Help Center
at** với giá trị vừa ghi ở T13. Mở một bài DRAFT chưa bật Help Center thì 2 dòng
này **không** xuất hiện.

**Nếu sai.** Ghi bài nào hiện/không hiện sai.

### T15. Bật lại lần nữa không ghi đè người bật đầu tiên

**Làm.** Với bài `cccc` đang bật, bấm **Show on Help Center** thêm một lần nữa.

**Kỳ vọng.** Giá trị "Shown by" và thời điểm **giữ nguyên** như T13, không nhảy
sang thời điểm mới.

**Nếu sai.** Ghi giá trị trước và sau.

---

## 3. Bảng tổng hợp

| # | Nội dung | Kết quả |
|---|---|---|
| T1 | Không còn header/footer NexusHub trên `/help/**` | [ ] |
| T2 | Trang chủ hiện thẻ category | [ ] |
| T3 | Tìm kiếm trong hero lọc tại chỗ | [ ] |
| T4 | Trang category mới hiển thị đúng | [ ] |
| T5 | Breadcrumb 3 cấp, mỗi cấp bấm đúng đích | [ ] |
| T6 | Byline + thời gian tương đối, không lệch múi giờ | [ ] |
| T7 | Tìm kiếm từ trang con điều hướng về `?q=` | [ ] |
| T8 | **Hồi quy bảo mật**: DRAFT/internal không lộ | [ ] |
| T9 | Form admin không còn Logo/Primary color, giờ đúng | [ ] |
| T10 | Lưu tagline hiện đúng trên trang công khai | [ ] |
| T11 | Categories có hiệu ứng hover + mũi tên + focus ring | [ ] |
| T12 | Live articles liệt kê đúng 2 bài công khai | [ ] |
| T13 | Bật lại ghi đúng người và thời điểm | [ ] |
| T14 | Panel sửa bài hiện "Shown on Help Center by/at" | [ ] |
| T15 | Bật lặp lại không ghi đè dấu đầu tiên | [ ] |
