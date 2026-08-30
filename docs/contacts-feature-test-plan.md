# Kịch bản test — Module Contacts / Companies / Segments

Tài liệu này liệt kê kịch bản test tay (manual test) cho toàn bộ tính năng đã build ở module Contacts (bao gồm cả Companies và Segments liên quan), kèm dữ liệu mẫu để chuẩn bị trước khi test.

Phạm vi: `frontend/web/src/app/dashboard/contacts`, `frontend/web/src/app/dashboard/companies`, `frontend/web/src/features/dashboard/contacts`, `frontend/web/src/features/dashboard/companies`, và các API tương ứng ở `backend/contact-service`.

---

## 1. Chuẩn bị môi trường

### 1.1 Service cần chạy

Tối thiểu cần các service sau (xem `docker-compose.dev.yml`):

- `postgres` — DB chính (contact-service, identity-service...)
- `rabbitmq` — event bus (đồng bộ contact/company sang các service khác)
- `api-gateway` — reverse proxy, route `/api/v1/...`
- `identity-service` — đăng nhập, tenant/workspace
- `contact-service` — Contact/Company/Segment/Import (module chính đang test)
- `taxonomy-service` — Tag + Attribute definition (contact-service gọi sang qua Feign)
- `frontend/web` — Next.js dev server (`npm run dev`, cổng 3000)

Không bắt buộc cho phạm vi test này (có thể bỏ qua nếu chỉ test Contacts/Companies): `conversation-service`, `ai-service`.

### 1.2 Tài khoản & tenant

- Cần 1 tài khoản đã đăng nhập được và có ít nhất 1 workspace/tenant active (app tự resolve `X-Tenant-Id` qua `useActiveWorkspace`, không cần cấu hình gì thêm ở FE).
- Nếu DB trống hoàn toàn, tenant mới sẽ có 0 contact/0 company — cần tạo dữ liệu mẫu theo mục 2 trước khi chạy các kịch bản ở mục 3.

---

## 2. Dữ liệu mẫu (setup trước khi test)

### 2.1 Attribute definitions (Settings → Data → Attributes, `/dashboard/settings?tab=attributes`)

| entityType | key | label | dataType |
|---|---|---|---|
| CONTACT | `job_title` | Job title | STRING |
| CONTACT | `nps_score` | NPS score | NUMBER |
| CONTACT | `is_vip` | VIP | BOOLEAN |
| COMPANY | `revenue` | Annual revenue | NUMBER |

### 2.2 Tags (Settings → Data → Tags, `/dashboard/settings?tab=tags`)

| entityType | name |
|---|---|
| CONTACT | `Khách hàng thân thiết` |
| CONTACT | `Cần chăm sóc` |
| COMPANY | `Đối tác chiến lược` |

### 2.3 Companies mẫu (tạo qua `/dashboard/companies` → New company)

| name | website | industry | size |
|---|---|---|---|
| Acme Corp | https://acme.example.com | Software | 120 |
| Northwind Traders | https://northwind.example.com | Retail | 35 |
| Globex Industries | https://globex.example.com | Manufacturing | 500 |

### 2.4 Contacts mẫu (tạo qua `/dashboard/contacts` → New contact, hoặc qua import CSV ở mục 2.5)

| name | email | phone | company | ghi chú |
|---|---|---|---|---|
| Nguyễn Văn A | nguyenvana@example.com | +84901111111 | Acme Corp | dùng để test Identify, Edit, Delete |
| Trần Thị B | tranthib@example.com | +84902222222 | Acme Corp | dùng để test Tags, Attributes |
| Lê Văn C | levanc@example.com | +84903333333 | Northwind Traders | dùng để test bulk action |
| Phạm Thị D | phamthid@example.com | | Northwind Traders | không có phone — test validate |
| Hoàng Văn E | | +84905555555 | | Guest, không company — test Identify |

Sau khi tạo xong 5 contact trên, chủ động archive 1 contact (VD Phạm Thị D) qua bulk action để có dữ liệu cho bộ lọc Status = Archived.

### 2.5 File CSV mẫu cho Import wizard

Lưu thành file `contacts-import-sample.csv`, dùng để test `ImportWizardModal`:

```csv
name,email,phone,company
Vũ Thị F,vuthif@example.com,+84906666666,Globex Industries
Đặng Văn G,dangvang@example.com,,Globex Industries
Nguyễn Văn A,nguyenvana@example.com,+84901111111,Acme Corp
Không hợp lệ,,,
```

Dòng 1-2: contact mới (NEW). Dòng 3: trùng email với "Nguyễn Văn A" đã tạo ở mục 2.4 (DUPLICATE). Dòng 4: không có cả email lẫn phone (INVALID).

### 2.6 Tạo channel cho 1 contact (tuỳ chọn — Channels tab chỉ đọc trên UI)

Tab "Channels" trong Contact detail panel chỉ hiển thị, không có form thêm channel thủ công trên UI admin. Muốn có dữ liệu để xem tab này, gọi thẳng API public (không cần đăng nhập):

```bash
curl -X POST http://localhost:8080/api/v1/contacts/public/guest \
  -H "Content-Type: application/json" \
  -d '{"tenantId":"<TENANT_ID>","channelType":"WEB_WIDGET","externalUserId":"widget-visitor-001"}'
```

(Điều chỉnh field theo `CreateGuestContactRequest` thực tế nếu cần — mục đích chỉ là có 1 contact có sẵn 1 channel `WEB_WIDGET` để xem tab Channels không rỗng.)

---

## 3. Kịch bản test

Mỗi dòng: **Bước thực hiện → Kết quả mong đợi**. Đánh dấu Pass/Fail khi chạy thật.

### 3.1 Sidebar điều hướng (`ContactsNavSidebar`)

| # | Bước | Kết quả mong đợi |
|---|---|---|
| 3.1.1 | Mở `/dashboard/contacts` | Sidebar trái hiện nhóm **People** (All users, All leads, Active, New + segment tuỳ chỉnh nếu có) và **Companies** (All companies, Active, New) |
| 3.1.2 | Click từng dòng trong nhóm People/Companies | Nội dung bảng bên phải lọc đúng theo filter đã chọn, tiêu đề trang đổi theo tên filter |
| 3.1.3 | Xem số đếm bên phải mỗi dòng filter | Số đếm khớp với `totalElements` khi mở filter đó (so sánh với số hiện ở khu vực "N contacts"/"N companies") |
| 3.1.4 | Click dấu "+" cạnh People/Companies | Popover hiện danh sách filter + segment, có ô search, có link "Manage segments" |
| 3.1.5 | Cuộn xuống dưới nhóm Companies | Thấy mục **Conversations** (icon hộp thoại) — expand ra chỉ thấy text "Coming soon", không có link/hành động nào |

### 3.2 Trang Segments (`/dashboard/contacts/segments`)

| # | Bước | Kết quả mong đợi |
|---|---|---|
| 3.2.1 | Mở trang Segments, tab "People segments" | Thấy bảng **Visible** liệt kê All users, All leads, Active, New — cột "Created by" = "Default Segment" |
| 3.2.2 | Click "Make hidden" ở dòng **Active** | Dòng Active chuyển xuống bảng **Hidden** phía dưới, có nút "Make visible" |
| 3.2.3 | Quay lại `/dashboard/contacts`, xem sidebar | Dòng "Active" **không còn hiện** trong nhóm People |
| 3.2.4 | Quay lại trang Segments, click "Make visible" ở dòng Active (trong bảng Hidden) | Dòng Active quay lại bảng Visible; sidebar ở `/dashboard/contacts` hiện lại dòng Active |
| 3.2.5 | Kiểm tra "All users"/"All leads" | **Không có** nút Make hidden (pinned, không ẩn được) |
| 3.2.6 | Chuyển tab "Company segments" | Bảng Visible có: All companies (pinned, không ẩn được), Active, New (ẩn được) |
| 3.2.7 | Ẩn "New" ở tab Company segments | Sidebar nhóm Companies mất dòng "New"; state ẩn của People/Company độc lập nhau |
| 3.2.8 | Cuộn xuống phần "Custom segments" (tab bất kỳ) | Thấy nút "New segment", bảng danh sách segment tự tạo (rỗng nếu chưa tạo) |
| 3.2.9 | Click "New segment" → đặt tên "VIP contacts" → thêm điều kiện `status = ACTIVE` → Lưu | Segment mới xuất hiện trong bảng Custom segments, đồng thời xuất hiện trong sidebar People (dưới các builtin filter) |
| 3.2.10 | Click "Xem kết quả" trên segment vừa tạo | Điều hướng sang `/dashboard/contacts?segmentId=...`, bảng lọc đúng theo rule đã đặt |
| 3.2.11 | Sửa segment (đổi tên, đổi điều kiện) → Lưu | Tên/điều kiện cập nhật đúng, số lượng (cột "Số lượng") refresh |
| 3.2.12 | Xoá segment | Segment biến mất khỏi bảng Custom segments và khỏi sidebar |
| 3.2.13 | Reload lại trình duyệt (F5) sau khi đã ẩn 1 default segment | Trạng thái ẩn vẫn giữ nguyên (lưu localStorage, không mất khi refresh) |

### 3.3 Danh sách & lọc Contact (`/dashboard/contacts`)

| # | Bước | Kết quả mong đợi |
|---|---|---|
| 3.3.1 | Mở trang, không chọn filter nào | Mặc định Status = Active (không phải "Any"), danh sách không hiện contact đã Archived/Merged |
| 3.3.2 | Gõ từ khoá vào ô Search (VD "Nguyễn") | Danh sách lọc theo tên/email/phone chứa từ khoá, debounce hợp lý |
| 3.3.3 | Đổi filter Status → "Any", "Archived" | Danh sách cập nhật đúng theo status chọn |
| 3.3.4 | Đổi filter Type → Guest / Identified | Danh sách chỉ hiện đúng loại contact |
| 3.3.5 | Phân trang (>20 contact mẫu nếu có) | Chuyển trang hoạt động đúng, giữ nguyên filter hiện tại |
| 3.3.6 | Khi đang xem theo `segmentId` hoặc `builtin` | Bộ lọc cơ bản (search/status/type) bị ẩn — đúng như thiết kế "segment thay thế hoàn toàn filter thường" |

### 3.4 Column picker (Contacts)

| # | Bước | Kết quả mong đợi |
|---|---|---|
| 3.4.1 | Mở "Columns" picker | Mặc định tick sẵn: Email, Phone, Company, Type, Status |
| 3.4.2 | Tick thêm "Tags" | Cột Tags xuất hiện, hiện đúng tag đã gán (pill màu), "-" nếu chưa có tag |
| 3.4.3 | Tick thêm "Channels" | Cột Channels hiện tên kênh (Web widget, Telegram...), "-" nếu chưa có |
| 3.4.4 | Tick thêm "Email subscribed" | Cột hiện Yes/No đúng theo dữ liệu |
| 3.4.5 | Tick thêm "Last activity" | Cột hiện ngày dạng `dd/mm/yyyy`, "-" nếu null |
| 3.4.6 | Tick thêm "Created" | Cột hiện đúng ngày tạo contact |
| 3.4.7 | Bỏ tick 1 cột đã bật | Cột biến mất ngay khỏi bảng |
| 3.4.8 | Reload trang (F5) | Cấu hình cột đã chọn vẫn giữ nguyên (lưu localStorage theo `contacts.visibleColumns`) |
| 3.4.9 | Tạo attribute custom mới ở 2.1 (nếu chưa) rồi mở lại Column picker | Custom attribute (VD "Job title") xuất hiện cuối danh sách cột, tick vào hiện đúng giá trị đã set ở tab Attributes |

### 3.5 Tạo / xem / sửa / xoá Contact

| # | Bước | Kết quả mong đợi |
|---|---|---|
| 3.5.1 | Click "New contact", để trống cả email lẫn phone → Tạo | Báo lỗi "Cần nhập ít nhất email hoặc số điện thoại" (400), modal không đóng |
| 3.5.2 | Nhập email đã tồn tại (VD nguyenvana@example.com) → Tạo | Báo lỗi 409 "Email này đã thuộc về 1 contact khác" |
| 3.5.3 | Nhập name + email mới + gán company qua picker → Tạo | Toast thành công, contact mới xuất hiện đầu danh sách, đúng company đã gán |
| 3.5.4 | Click vào 1 dòng contact | Drawer chi tiết mở, hiện avatar, tên, badge Type/Status, Email/Phone/Company/Last activity |
| 3.5.5 | Click "Edit" → sửa tên/email/phone → Lưu | Thông tin cập nhật trong drawer và trong bảng danh sách |
| 3.5.6 | Trong drawer, đổi Company qua picker | Company cập nhật ngay (PUT `/contacts/{id}/company`), toast "Đã gán company" |
| 3.5.7 | Gỡ company (clear picker) | Company về "Chưa gán company", toast "Đã gỡ company" |
| 3.5.8 | Click "Delete" trên 1 contact test riêng (không phải dữ liệu mẫu chính) → Xác nhận | Contact biến mất khỏi danh sách, drawer đóng |

### 3.6 Identify (Guest → Identified)

| # | Bước | Kết quả mong đợi |
|---|---|---|
| 3.6.1 | Mở contact Guest "Hoàng Văn E" (không email/company) | Nút "Identify" hiện cạnh Edit (chỉ hiện khi `type === GUEST`) |
| 3.6.2 | Click Identify, để trống cả email/phone → Identify | Nút submit bị disable ("Cần nhập ít nhất email hoặc phone") |
| 3.6.3 | Nhập email mới (chưa tồn tại) → Identify | Contact chuyển badge Type → Identified, toast "Đã xác thực contact" |
| 3.6.4 | Tạo 1 contact Guest khác, Identify bằng email **đã tồn tại** (VD trùng nguyenvana@example.com) | Toast warning "đã bị gộp vào một contact khác do trùng email", drawer tự chuyển sang contact gốc (merge) |

### 3.7 Tab Attributes / Tags / Channels / Notes

| # | Bước | Kết quả mong đợi |
|---|---|---|
| 3.7.1 | Tab Attributes trên 1 contact | Hiện form theo đúng attribute definitions đã tạo (Job title, NPS score, VIP) |
| 3.7.2 | Nhập giá trị cho từng attribute → Lưu | Giá trị lưu lại, hiện đúng khi mở lại contact, đồng thời cột tương ứng trong bảng (nếu đã bật) cập nhật |
| 3.7.3 | Tab Tags → gán tag "Khách hàng thân thiết" | Tag xuất hiện trong tab, đồng thời cột "Tags" (nếu đã bật ở Column picker) hiện tag này |
| 3.7.4 | Gỡ tag vừa gán | Tag biến mất khỏi tab và khỏi cột Tags |
| 3.7.5 | Tab Channels trên contact đã tạo channel ở mục 2.6 | Hiện đúng "Web Widget" + external user id, không có form thêm channel |
| 3.7.6 | Tab Channels trên contact chưa có channel nào | Hiện "Chưa có kênh liên lạc nào" |
| 3.7.7 | Tab Notes → nhập nội dung → "Thêm ghi chú" | Note mới xuất hiện đầu danh sách kèm tên người tạo + thời gian |

### 3.8 Bulk action toolbar

| # | Bước | Kết quả mong đợi |
|---|---|---|
| 3.8.1 | Tick chọn 2-3 contact bất kỳ | Toolbar cam hiện ra: "N đã chọn", nút New message, Add tag, More, Clear |
| 3.8.2 | Click "New message" | Hiện toast thông báo tính năng sắp ra mắt (chưa nối chức năng thật — đúng thiết kế hiện tại) |
| 3.8.3 | Click "Add tag" (nút đứng riêng) → chọn 1 tag | Toast "Assign tag: đã áp dụng cho N contact", tag được gán cho các contact đã chọn |
| 3.8.4 | Click "More" → Archive users | Các contact đã chọn chuyển Status = Archived, biến mất khỏi view mặc định (Active) |
| 3.8.5 | Lọc Status = Archived → chọn lại các contact đó → More → Unarchive users | Contact quay lại Status = Active |
| 3.8.6 | Chọn contact → More → Unsubscribe users, rồi Subscribe users | Cột "Email subscribed" (nếu bật) đổi No → Yes tương ứng |
| 3.8.7 | Chọn contact → More → Remove tag (chọn tag đã gán ở 3.8.3) | Tag bị gỡ khỏi các contact đã chọn |
| 3.8.8 | Click "Clear" (có Popconfirm) → Xác nhận | Bỏ chọn toàn bộ, toolbar biến mất |
| 3.8.9 | Vào 1 segment tuỳ chỉnh (từ 3.2.9), tick chọn **toàn bộ dòng trên trang hiện tại** | Toolbar hiện thêm link "Áp dụng cho toàn bộ segment (N)" |
| 3.8.10 | Click link ở 3.8.9, rồi thực hiện 1 hành động (VD Archive) | Text đổi thành "Toàn bộ N contact trong segment", hành động áp dụng cho **cả segment** chứ không chỉ trang đang xem |

### 3.9 Import CSV

| # | Bước | Kết quả mong đợi |
|---|---|---|
| 3.9.1 | Click "Import" → kéo thả file `contacts-import-sample.csv` (mục 2.5) | Chuyển sang bước Preview, banner hiện đúng "2 mới · 1 trùng email · 1 không hợp lệ" |
| 3.9.2 | Xem dòng NEW | Cột "Quyết định" = "Tạo mới", không chỉnh được |
| 3.9.3 | Xem dòng DUPLICATE (Nguyễn Văn A) | Mặc định chọn "Bỏ qua", có thể đổi sang "Cập nhật {tên contact cũ}" |
| 3.9.4 | Xem dòng INVALID | Hiện lỗi đỏ (thiếu email/phone), không tính vào số dòng sẽ import |
| 3.9.5 | Đổi dòng DUPLICATE sang "Cập nhật" → Click "Import N dòng" | Bước Result hiện đúng "Đã tạo 2 · cập nhật 1 · bỏ qua 0 · lỗi 0" |
| 3.9.6 | Đóng modal ("Xong") | Danh sách contact tự refresh, thấy 2 contact mới + Nguyễn Văn A được cập nhật company = Globex Industries |
| 3.9.7 | Import lại đúng file đó lần 2, giữ mặc định "Bỏ qua" cho dòng trùng | Không tạo trùng dữ liệu, chỉ 2 dòng NEW cũ giờ thành DUPLICATE và bị bỏ qua |

### 3.10 Export CSV

| # | Bước | Kết quả mong đợi |
|---|---|---|
| 3.10.1 | Ở view mặc định (không filter) → Export | File `contacts-export.csv` tải về, mở ra đúng số dòng khớp `totalElements` đang hiện |
| 3.10.2 | Lọc Status = Archived → Export | File chỉ chứa contact Archived |
| 3.10.3 | Đang xem 1 segment → Export | File chỉ chứa contact thuộc segment đó (dùng `segmentId`, không dùng filter thường) |

### 3.11 Companies — danh sách, lọc, cột

| # | Bước | Kết quả mong đợi |
|---|---|---|
| 3.11.1 | Mở `/dashboard/companies` | Mặc định tiêu đề "All companies", hiện đủ company mẫu đã tạo |
| 3.11.2 | Gõ search theo tên company | Lọc đúng theo tên (contains, không phân biệt hoa thường) |
| 3.11.3 | Sidebar → click "Active" (Companies) | Lọc company có `createdAt` trong 7 ngày gần nhất |
| 3.11.4 | Sidebar → click "New" (Companies) | Lọc company có `createdAt` trong 30 ngày gần nhất |
| 3.11.5 | Mở Column picker | Mặc định tick sẵn: Website, Created. Có thêm option: Company industry, Company size, Tags, People |
| 3.11.6 | Tick "Company industry", "Company size" | 2 cột hiện đúng giá trị đã nhập lúc tạo company (mục 2.3) |
| 3.11.7 | Tick "People" | Hiện đúng số contact đang gán company đó (khớp số contact đã link ở mục 2.4/3.5.6) |
| 3.11.8 | Tick "Tags" | Hiện đúng tag đã gán cho company (xem 3.12.4) |

### 3.12 Companies — tạo / sửa / xoá / tag

| # | Bước | Kết quả mong đợi |
|---|---|---|
| 3.12.1 | "New company" → chỉ nhập tên (bỏ trống các field khác) → Tạo | Tạo thành công, các cột industry/size hiện "-" |
| 3.12.2 | "New company" → nhập đủ name/website/industry/size → Tạo | Company mới có đủ dữ liệu, hiện đúng trong bảng khi bật cột tương ứng |
| 3.12.3 | Click vào 1 company → Edit → đổi industry/size → Lưu | Panel chi tiết và bảng danh sách cập nhật đúng giá trị mới |
| 3.12.4 | Trong Company detail panel, tab Tags → gán "Đối tác chiến lược" | Tag xuất hiện trong tab và trong cột Tags (nếu bật) |
| 3.12.5 | Xem khối thông tin tóm tắt trong detail panel | Hiện đủ: Website, Company industry, Company size, People (số contact), Created |
| 3.12.6 | Gán 1 contact test vào company này (qua Contact detail panel) rồi quay lại xem company | Số "People" tăng lên đúng 1, không cần refresh thủ công (load lại panel) |
| 3.12.7 | Click "Delete" trên 1 company test (không phải dữ liệu mẫu chính) → Xác nhận | Company bị xoá; các contact từng gán company này tự động gỡ liên kết (companyId về null), không lỗi 500 |

---

## 4. Ma trận theo status/type (regression nhanh)

| status/type | cách tạo | dùng để test |
|---|---|---|
| ACTIVE + IDENTIFIED | contact có email, chưa archive | mặc định hiện ở mọi view |
| ARCHIVED | Bulk action → Archive | ẩn khỏi view mặc định, hiện khi filter Status=Archived |
| GUEST | tạo contact chỉ có phone, không email | test Identify (3.6) |
| MERGED | Identify với email trùng contact khác | test luồng merge (3.6.4), không hiện trong "Any" (theo comment code hiện tại) — xác nhận lại hành vi thực tế khi test |
| BLOCKED | (chưa có luồng UI tạo trạng thái này) | ghi nhận là **chưa có kịch bản UI để test** — nếu cần, phải set trực tiếp qua DB/API để kiểm tra riêng badge màu đỏ hiển thị đúng |

---

## 5. Ghi chú giới hạn đã biết (không phải bug)

- **New message**: chỉ là nút UI, click ra toast "sắp ra mắt" — chưa nối `conversation-service`. Không test được luồng gửi tin nhắn thật từ đây.
- **Conversations** ở sidebar: chỉ là placeholder tĩnh "Coming soon", không có link/hành động.
- **Company "Active"/"New"**: dùng `createdAt` làm proxy (7 ngày / 30 ngày), **không phải** hoạt động thật của company (Company entity không có field last-activity).
- **Channels tab**: chỉ đọc, không có form thêm channel thủ công trên UI admin — muốn có dữ liệu phải tạo qua API public (mục 2.6) hoặc qua luồng widget/bot thật.
- **BLOCKED status**: chưa có action nào trên UI đưa contact vào trạng thái này.
