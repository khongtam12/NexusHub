# Hướng dẫn test tay — Help Center Admin (P7)

> Nguồn: rút ra từ `knowledge-helpcenter-admin-plan-v0.1.md` §4 (P7). File này KHÔNG thay
> thế tài liệu gốc — chỉ là checklist thao tác + kết quả mong đợi, gộp đúng 16 mục
> T1–T16 đã hoãn từ P1–P6 (mọi phần code/build/test tự động đã xong, xem báo cáo trước).
>
> Toàn bộ mục dưới đây cần **mắt và tay bạn trên UI thật** — đây là giới hạn tự kiểm của
> tôi với frontend (không dùng trình duyệt để tự test).

---

## 0. Chuẩn bị

1. Backend đã sẵn sàng: `postgres`, `rabbitmq`, `redis`, `knowledge-service`, `api-gateway`
   đang chạy trong Docker (đã build lại với code mới, không cần làm gì thêm).
2. Chạy frontend bằng terminal của bạn (không qua Docker):
   ```
   cd frontend/web
   npm run dev
   ```
3. Đăng nhập bằng tài khoản đang ở **workspace có tenant `e75291af-53fd-41c4-8ae2-b9aa83c61229`**
   — tenant này đã có sẵn dữ liệu thật để test ngay, không cần tạo gì mới:

   | Bài viết | Trạng thái | Help Center | Folder |
   |---|---|---|---|
   | "Knowledge explained \| Intercom Help" | PUBLISHED | bật | jjj |
   | "cccc" | PUBLISHED | bật | mmm |
   | "Untitled" | DRAFT | bật | (không có folder) |
   | 4 bài "…\| Intercom Help" khác | DRAFT | tắt | (folder khác) |

   Tài khoản dùng để test cần có quyền `knowledge:publish_articles` (mô tả trong hệ thống:
   "Can manage and publish Help Center articles").

---

## 1. Phân quyền — T3, T4

### T3 — Mục Help Center hiện đúng

**Làm:** Vào `Dashboard → Knowledge`, nhìn sidebar bên trái.

**Kỳ vọng:**
- Mục **Help Center** hiện thật (không còn nhãn "Coming soon", không còn bị mờ/khoá).
- Bấm vào → chuyển tới `/dashboard/knowledge/help-center`, trang tải được (không lỗi trắng, không 404).
- Khi đang ở trang Help Center, mục này trong sidebar được tô sáng (nền trắng mờ + chữ cam), giống cách các mục Sources/Analytics đang tô sáng khi active.

**Nếu sai:** báo lại chính xác đã thấy gì (mục không hiện, hiện nhưng bấm không chuyển trang, hoặc không tô sáng).

### T4 — Ẩn đúng khi thiếu quyền

**Làm:** Nếu có tài khoản/role **không** có quyền `knowledge:publish_articles` (ví dụ role chỉ có `knowledge:draft_articles`), đăng nhập bằng tài khoản đó và vào lại `Dashboard → Knowledge`.

**Kỳ vọng:** Mục Help Center **biến mất hoàn toàn** khỏi sidebar — không hiện dưới dạng disabled, không còn dấu vết nào.

**Nếu sai** (vẫn thấy mục, dù mờ hay không): báo bug — nghĩa là điều kiện quyền trong `knowledge-nav-sidebar.tsx` sai.

---

## 2. Trang admin (`/dashboard/knowledge/help-center`) — T5–T10

### T5 — Lưu Settings và giữ được sau khi tải lại

**Làm:**
1. Sửa **Site name** (ví dụ đổi thành "Acme Support") và **Tagline**.
2. Bấm **Save**.
3. Nhấn F5 tải lại trang.

**Kỳ vọng:**
- Sau khi bấm Save: có thông báo toast xanh "Help Center settings saved", dòng "Last updated …" cập nhật thời gian vừa lưu.
- Sau khi F5: Site name/Tagline vẫn giữ đúng giá trị vừa sửa (không quay lại mặc định "Help Center").

**Nếu sai:** báo bug kèm giá trị bạn đã nhập và giá trị thực tế hiện ra sau F5.

### T6 — Từ chối màu sai định dạng

**Làm:** Xoá ô **Primary color**, gõ một giá trị không hợp lệ (ví dụ `blue`, hoặc `#fff`, hoặc `123456` thiếu dấu `#`) rồi bấm Save.

**Kỳ vọng:**
- Ô màu hiện viền đỏ + dòng chữ đỏ "Must be a hex color like #0f172a" ngay khi gõ sai.
- Bấm Save vẫn hiện toast lỗi, **không** lưu giá trị sai xuống (F5 lại vẫn thấy màu cũ hợp lệ).

**Nếu sai** (lưu được giá trị sai, hoặc không có cảnh báo nào): báo bug.

### T7 — Từ chối Logo URL nguy hiểm

**Làm:** Gõ vào ô **Logo URL** giá trị `javascript:alert(1)` rồi bấm Save.

**Kỳ vọng:** Ô hiện viền đỏ + dòng "Must start with http:// or https://", Save bị chặn (toast lỗi, không lưu).

**Nếu sai:** báo bug — đây là lỗ hổng bảo mật nếu lọt qua (URL độc hại có thể chạy khi trang public render logo).

### T8 — Copy link / Xem trang công khai đúng tenant

**Làm:**
1. Nhìn dòng "Public URL" ngay dưới tiêu đề — phải là `http://localhost:<port>/help/e75291af-53fd-41c4-8ae2-b9aa83c61229`.
2. Bấm **Copy link**, dán ra đâu đó (ví dụ thanh địa chỉ trình duyệt) để kiểm tra đúng URL đã copy.
3. Bấm **View public page** → phải mở tab mới đúng URL đó.
4. Nếu tài khoản của bạn có nhiều workspace: đổi sang workspace/tenant khác, quay lại trang Help Center → Public URL phải đổi theo đúng tenant mới đang active.

**Kỳ vọng:** URL luôn khớp đúng tenant đang chọn ở mọi bước trên.

**Nếu sai** (URL rỗng, sai tenant, hoặc không đổi theo khi chuyển workspace): báo bug.

### T9 — Khối Categories đúng số liệu, điều hướng đúng

**Làm:** Nhìn khối **Categories** trong trang admin.

**Kỳ vọng:**
- Thấy đúng 2 dòng: **jjj** — 1 article, **mmm** — 1 article (khớp bảng dữ liệu ở mục 0).
- Bấm vào dòng "jjj" → chuyển sang trang Content, tự động lọc theo đúng folder "jjj" (chỉ thấy bài "Knowledge explained | Intercom Help").
- Tương tự với "mmm".

**Nếu sai** (số đếm sai, hoặc bấm vào không lọc đúng folder): báo bug.

### T10 — Nút "Manage Help Center articles"

**Làm:** Bấm nút này ở cuối trang admin.

**Kỳ vọng:** Chuyển sang trang Content với filter **Help Center = true** đã bật sẵn (thấy được cả bài "Untitled" DRAFT có bật Help Center, lẫn 2 bài đã PUBLISHED — vì filter chỉ theo cờ `helpcenterEnabled`, không theo status).

**Nếu sai:** báo bug.

---

## 3. Trang public (`/help/e75291af-53fd-41c4-8ae2-b9aa83c61229`) — T11–T16

> Mở bằng URL đã copy ở T8, hoặc gõ thẳng: `http://localhost:<port>/help/e75291af-53fd-41c4-8ae2-b9aa83c61229`

### T11 — Branding hiện đúng

**Kỳ vọng:** Site name/Tagline hiện đúng giá trị bạn vừa lưu ở T5 (ví dụ "Acme Support"), không còn là "Help center" / "Browse articles and guides." tĩnh như trước. Nếu bạn có set Logo URL hợp lệ, logo phải hiện phía trên tiêu đề.

**Nếu sai:** báo bug — nghĩa là trang public chưa đọc đúng settings.

### T12 — Nhóm bài theo category

**Kỳ vọng:** Thấy 2 khối tiêu đề **JJJ** và **MMM** (viết hoa, style heading nhỏ), mỗi khối chứa đúng 1 bài viết tương ứng. Không thấy danh sách phẳng không phân nhóm.

**Test thêm (tuỳ chọn) — nhóm "Uncategorized":** Vào trang Content, mở bài "Untitled" (đang DRAFT, không folder) → bấm **Publish**. Tải lại trang public → phải xuất hiện thêm khối **Uncategorized** ở **cuối cùng** (sau JJJ, MMM), chứa bài "Untitled".

**Nếu sai** (không nhóm, thiếu bài, hoặc Uncategorized không ở cuối): báo bug.

### T13 — Tìm kiếm

**Làm:**
1. Gõ vào ô tìm kiếm một từ khớp tiêu đề (ví dụ "Knowledge").
2. Xoá hết từ khoá.

**Kỳ vọng:**
- Khi gõ: chuyển sang danh sách phẳng, có dòng "X results" phía trên, chỉ hiện bài khớp tiêu đề. Gõ từ không khớp gì → hiện "No articles match your search".
- Khi xoá: quay lại đúng dạng nhóm theo category như T12 (không bị kẹt ở chế độ phẳng).

**Nếu sai:** báo bug.

### T14 — Trang chi tiết + breadcrumb

**Làm:** Bấm vào bài "cccc" (thuộc folder "mmm").

**Kỳ vọng:**
- Phía trên tiêu đề bài viết có 1 dòng nhỏ viết hoa: **MMM** (tên category).
- Nút "← Back to help center" đưa về đúng trang danh sách.

**Nếu sai** (thiếu breadcrumb, hoặc sai tên category): báo bug.

### T15 — Truy cập ẩn danh (không đăng nhập)

**Làm:** Mở URL trang public bằng **cửa sổ ẩn danh** (Ctrl+Shift+N ở Chrome, hoặc tương đương) — tức là chưa từng đăng nhập vào hệ thống.

**Kỳ vọng:** Trang tải và hiển thị đầy đủ bình thường, **không** bị chuyển hướng về `/login`.

**Nếu sai** (bị đá về login): đây là bug nghiêm trọng — nghĩa là route public đã vô tình yêu cầu xác thực.

### T16 — Hồi quy: không lộ nội dung chưa công khai

**Kỳ vọng (kiểm tra bằng mắt trên trang public, không cần thao tác gì thêm):**
- 4 bài "… | Intercom Help" đang **DRAFT** → **không** xuất hiện ở bất kỳ đâu trên trang public.
- Nếu bạn có bài loại `INTERNAL_ARTICLE` hoặc `SNIPPET` trong hệ thống (ví dụ "Quy trinh noi bo MAT") → **không** được xuất hiện dù có bật cờ gì đi nữa.
- Bài đã tắt `helpcenterEnabled` (ví dụ 3 bài "B0 Test A/B/C" nếu cùng tenant) → **không** xuất hiện.

**Nếu sai** (thấy bất kỳ bài nào trong 3 nhóm trên lộ ra trang public): đây là **lỗi bảo mật nghiêm trọng** — báo ngay, đừng để tôi tự đoán, gửi kèm đúng tên bài đã thấy lộ.

---

## 4. Bảng tổng hợp — tick khi xong

| # | Mục | Đạt? |
|---|---|---|
| T3 | Sidebar hiện Help Center, điều hướng đúng, tô sáng đúng | ☐ |
| T4 | Ẩn đúng khi thiếu quyền | ☐ |
| T5 | Lưu Settings, giữ được sau F5 | ☐ |
| T6 | Từ chối màu sai | ☐ |
| T7 | Từ chối Logo URL nguy hiểm | ☐ |
| T8 | Copy link / View public page đúng tenant | ☐ |
| T9 | Categories đúng số liệu + điều hướng | ☐ |
| T10 | Nút "Manage Help Center articles" | ☐ |
| T11 | Branding hiện đúng trên trang public | ☐ |
| T12 | Nhóm bài theo category (+ Uncategorized cuối) | ☐ |
| T13 | Tìm kiếm lọc đúng, xoá từ khoá quay lại nhóm | ☐ |
| T14 | Breadcrumb category ở trang chi tiết | ☐ |
| T15 | Truy cập ẩn danh không bị đá về login | ☐ |
| T16 | Không lộ DRAFT/INTERNAL/SNIPPET/tắt Help Center | ☐ |

Xong hết → toàn bộ `knowledge-helpcenter-admin-plan-v0.1.md` hoàn thành. Có mục nào sai thì báo lại kèm mô tả chính xác đã thấy gì, tôi sửa ngay.
