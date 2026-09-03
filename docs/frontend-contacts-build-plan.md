# Kế hoạch xây dựng Frontend cho Contacts/Companies/Segments

> Xác định **cần xây gì và vì sao**, dựa trên 2 nguồn duy nhất: (1) toàn bộ API backend đã xây ở 4
> giai đoạn trước (`taxonomy-service` + `contact-service`), (2) giao diện Intercom đã phân tích lúc
> đầu (13 ảnh trong `D:\screenshot-intercom`). **Chưa đọc code frontend hiện tại** — đây là bước xác
> định yêu cầu/kiến trúc trước, đối chiếu với code thật sẽ là bước triển khai sau.

## 1. Backend đã có gì — "flow" đầy đủ FE cần biết

### 1.1. Danh tính & đa tenant
Mọi request (trừ vài endpoint public) đi qua `api-gateway`, cần:
- Cookie JWT (đã có sẵn cơ chế đăng nhập, xem `google-oauth-login-plan.md`).
- Header **`X-Tenant-Id`** bắt buộc cho toàn bộ endpoint contacts/companies/segments/tags/attribute-
  definitions — thiếu header này bị chặn `403` ngay tại gateway. FE phải có 1 nguồn `tenantId` hiện
  tại (context/store) và tự động đính kèm header này ở tầng `apiClient`, không phải tự thêm tay ở
  từng lời gọi.

### 1.2. `taxonomy-service` — nền tảng dùng chung (Tag + Attribute Definition)
| Việc | Endpoint |
|---|---|
| Tạo/list/xoá tag | `POST/GET/DELETE /api/v1/tags` |
| Gán/gỡ/list tag theo 1 entity | `POST/DELETE/GET /api/v1/tags/{id}/assignments...`, `GET /api/v1/tags/assignments` |
| Batch lấy tag cho nhiều entity | `POST /api/v1/tags/assignments/batch` |
| Tạo/list/sửa tên/xoá attribute definition | `POST/GET/PATCH/DELETE /api/v1/attribute-definitions` |

**Điểm quan trọng nhất cho FE**: `entityType` là `CONTACT` hoặc `COMPANY` cho mọi API trên — nghĩa
là **tag và custom attribute là do tenant tự định nghĩa**, không có danh sách cứng trong code. FE
**không được hardcode** danh sách cột/field như bên Intercom (Industry, Plan, Utm source...) — phải
**đọc động** từ `GET /api/v1/attribute-definitions?entityType=...` mỗi khi cần hiển thị cột hoặc xây
rule segment.

### 1.3. `contact-service` — Contact
| Việc | Endpoint |
|---|---|
| List/tìm kiếm (phân trang) | `GET /api/v1/contacts?tenantId=&status=&type=&q=&page=&size=&sort=` |
| Chi tiết 1 contact (đã kèm `channels`, `tags`, `customAttributes`, `companyId/Name`) | `GET /api/v1/contacts/{id}` |
| Sửa field chuẩn | `PATCH /api/v1/contacts/{id}` |
| Tạo thủ công (409 nếu trùng email) | `POST /api/v1/contacts` |
| Xoá | `DELETE /api/v1/contacts/{id}` |
| Gán/gỡ company | `PUT /api/v1/contacts/{id}/company` |
| Set/xoá custom attribute | `PATCH /api/v1/contacts/{id}/attributes` |
| Gán/gỡ/list tag | `POST/DELETE/GET /api/v1/contacts/{id}/tags...` |
| Notes | `GET/POST /api/v1/contacts/{id}/notes` |
| **Import CSV**: xem trước → commit | `POST /api/v1/contacts/import/preview` (multipart), `POST /api/v1/contacts/import/commit` |
| **Bulk**: archive/unarchive/subscribe/unsubscribe/tag | `POST /api/v1/contacts/bulk/...` (nhận `{contactIds}` **hoặc** `{segmentId}`) |
| Export CSV | `GET /api/v1/contacts/export?...` |

### 1.4. `contact-service` — Company (song song Contact, ít field hơn)
`POST/GET/PATCH/DELETE /api/v1/companies`, `.../attributes`, `.../tags...` — cấu trúc y hệt Contact.

### 1.5. `contact-service` — Segment (rule engine)
| Việc | Endpoint |
|---|---|
| CRUD định nghĩa segment | `POST/GET/PATCH/DELETE /api/v1/segments` |
| Xem kết quả (phân trang) | `GET /api/v1/segments/{id}/results` |
| Đếm nhanh | `GET /api/v1/segments/{id}/count` |
| Thử rule chưa lưu | `POST /api/v1/segments/preview` |

`rule` là cây JSON đệ quy (`operator: AND|OR` + `conditions[]`, hoặc lá `type: FIELD|ATTRIBUTE|TAG` +
`comparator` + `value`) — **FE phải tự dựng UI xây cây này**, không có sẵn UI mẫu nào để copy.

## 2. Ánh xạ từng phần giao diện Intercom đã phân tích → khả năng backend hiện có

| Ảnh đã xem | Ý tưởng Intercom | Trạng thái backend |
|---|---|---|
| `basic-screen.png` | Bảng contact, cột tuỳ biến, nút New message/Add tag/More, toggle list/grid | Có đủ dữ liệu (`GET /contacts`) + tag (`bulk/tags`) + more-menu (bulk archive/subscribe/export). **Không có** "New message" (thuộc `conversation-service`, ngoài phạm vi) |
| `segment-basic.png` | Dropdown chọn segment nhanh (All Users/Leads/Active/New) | Không có segment mặc định được seed sẵn — FE/tenant phải tự tạo qua `POST /segments` (đã ghi rõ trong `phase-3` là *không* tự seed) |
| `detail-segments.png` | Trang quản lý segment, tab Company/People/Tags, "Make hidden" | Có CRUD segment + list tag. **Không có** khái niệm "hidden" (segment visibility theo người dùng) — backend chưa có, cần quyết định (mục 4) |
| `more-action.png` | Export/Archive/Unsubscribe/Subscribe hàng loạt | Khớp gần như 1-1 với `bulk/archive`, `bulk/unarchive`, `bulk/subscribe`, `bulk/unsubscribe`, `export` |
| `new-user-or-lead.png` | Create new user/lead, Import people | Khớp `POST /contacts` (tạo thủ công) + `import/preview` + `import/commit`. Backend không phân biệt "user" vs "lead" như Intercom (GUEST/IDENTIFIED khác concept) — xem mục 4 |
| `display-user-attributes*.png` | Checklist cột hiển thị, rất nhiều field chuẩn (UTM, geo, browser...) | Các field đó **không tồn tại sẵn** trong backend — muốn có phải tạo `AttributeDefinition` tương ứng trước (thao tác dữ liệu, không phải code). Cột chuẩn thật sự có: name/email/phone/status/type/company/lastActivityAt/createdAt/emailSubscribed |
| `display-company-attributes*.png` | Cột company (Plan, Industry, Size...) | Tương tự — đều là custom attribute `entityType=COMPANY`, không hardcode |
| `company type.png` | Sidebar Companies All/Active/New | Cần tạo Segment `entityType=COMPANY` tương ứng, không có sẵn |
| `conversation-log.png` | Tab hội thoại trong contact detail | Thuộc `conversation-service` — ngoài phạm vi FE lần này, chỉ là 1 tab sẽ tích hợp sau |

## 3. Vấn đề kiến trúc phải quyết định trước khi code FE

### 3.1. Field/Column registry phải **động theo tenant**, không hardcode
Vì cột hiển thị + field trong Segment rule builder đều phụ thuộc `AttributeDefinition` do tenant tự
tạo, FE cần 1 tầng gộp: **field chuẩn (cứng, ít, lấy từ chính response shape)** + **field động (đọc
từ `GET /attribute-definitions`)**. Cả bảng contact (chọn cột) và Segment rule builder (chọn field
để lọc) đều dùng chung nguồn field này — nên xây 1 hook/service dùng chung
(`useFieldRegistry(entityType)`), không viết riêng cho từng nơi.

### 3.2. Segment rule builder — thành phần khó nhất, cần thiết kế UI riêng
Cây AND/OR đệ quy không có mẫu UI Intercom rõ ràng để bám theo (ảnh chụp chỉ thấy được "Add filter"
button, chưa vào sâu trình xây rule). Cần tự thiết kế: mỗi nhóm là 1 khối AND/OR chứa danh sách điều
kiện, mỗi điều kiện chọn loại (Field chuẩn / Custom attribute / Tag) → hiện đúng input tương ứng
(dropdown comparator theo whitelist backend đã định: `EQUALS/NOT_EQUALS/CONTAINS/GREATER_THAN/
LESS_THAN` cho field, `EQUALS/NOT_EQUALS/IS_SET/IS_NOT_SET/CONTAINS` cho attribute, không có
comparator cho tag). Nút "+ nhóm con" để lồng nhóm — đúng cấu trúc đệ quy backend đã hỗ trợ.

### 3.3. Luồng Import phải là wizard 2 bước, khớp đúng API 2 bước
Không được thiết kế thành "upload rồi xong" — bắt buộc có màn hình **review** ở giữa (bảng liệt kê
từng dòng NEW/DUPLICATE/INVALID, dòng DUPLICATE cho chọn Skip/Update, dòng INVALID hiển thị lỗi và
tự động loại khỏi lần commit) trước khi gọi `commit`. Đây là phần bạn yêu cầu làm rõ ràng cho người
dùng — **giao diện chính là nơi thực hiện lời hứa đó của backend**, nếu FE gộp tắt thành 1 bước thì
toàn bộ thiết kế chống trùng ở backend vô nghĩa.

### 3.4. `X-Tenant-Id` + API client layer mới cần thêm
Theo đúng pattern đã thấy ở `auth.service.ts`/`apiClient` hiện có (gọi `/auth/...` qua cookie), cần
thêm các service tương ứng: `contact.service.ts`, `company.service.ts`, `segment.service.ts`,
`tag.service.ts`, `attribute-definition.service.ts` — mỗi file bọc đúng nhóm endpoint ở mục 1, tự
đính `X-Tenant-Id` từ tenant context hiện có (đã có sẵn khái niệm active tenant trong hệ thống, xem
`PUT /active-tenant` ở `identity-service`).

### 3.5. Khái niệm KHÔNG có ở backend — phải quyết định làm gì với chúng
- **Segment "hidden/visible theo người dùng"** (thấy ở `detail-segments.png`) — backend chưa hỗ trợ.
  Chọn 1 trong 2: (a) bỏ qua tính năng này ở bản đầu, mọi segment hiện với mọi thành viên tenant,
  hoặc (b) yêu cầu thêm field vào backend trước — **khuyến nghị (a)**, giữ FE bám sát backend thật,
  không giả lập tính năng chưa có.
- **Lead vs User** kiểu Intercom — backend dùng `GUEST`/`IDENTIFIED` (khác trục ý nghĩa: đã định danh
  hay chưa, không phải "đã trả tiền hay chưa"). FE nên đặt tên hiển thị theo đúng khái niệm backend
  (map "Chưa định danh" / "Đã định danh"), **không** cố dịch thành Lead/User để tránh hiểu sai model.
- **Segment mặc định** (All/Active/New) không có sẵn — nếu muốn có ngay khi tenant mới tạo, đây là
  việc **seed dữ liệu lúc tạo tenant** (gọi `POST /segments` 2-3 lần với rule tương ứng
  `lastActivityAt GREATER_THAN NOW-30d` / `createdAt GREATER_THAN NOW-1d`), không phải sửa backend.

## 4. Cấu trúc trang cần xây

```
/contacts                      - Bảng contact, sidebar segment, filter, bulk toolbar (mục 5.1)
/contacts/[id]                 - Chi tiết: profile, custom attributes, tags, company, channels, notes
/contacts/import               - Wizard: upload -> preview -> commit -> kết quả
/companies                     - Bảng company (cấu trúc y hệt /contacts)
/companies/[id]                - Chi tiết company
/segments                      - Trang quản lý (tương đương detail-segments.png), tạo/sửa rule
/settings/attributes           - Quản lý AttributeDefinition (entityType Contact/Company), CRUD
/settings/tags                 - Quản lý Tag definition, CRUD
```

## 5. Danh sách thành phần UI cần xây

### 5.1. Trang `/contacts` (và `/companies` dùng lại gần như nguyên khối)
- `ContactsSidebar` — danh sách segment (gọi `GET /segments?entityType=CONTACT`), mỗi mục hiện số
  lượng (gọi `GET /segments/{id}/count`), link "Quản lý segment" → `/segments`.
- `ContactsTable` — phân trang, chọn dòng (checkbox), sort theo field chuẩn.
- `ColumnPicker` — đọc từ field registry (mục 3.1), lưu lựa chọn cột (đề xuất: `localStorage` theo
  tenant+user, backend không có chỗ lưu preference này).
- `FilterBar` — nút "Add filter" mở `SegmentRuleBuilder` ở chế độ tạm thời (gọi `POST
  /segments/preview`, không lưu), có nút "Lưu thành segment" để chuyển thành `POST /segments` thật.
- `BulkActionToolbar` — hiện khi có dòng được chọn: Archive/Unarchive, Subscribe/Unsubscribe, Add
  tag (mở picker tag), Export — gọi đúng nhóm `bulk/*`.
- `NewContactMenu` — 2 lựa chọn: "Tạo thủ công" (mở form gọi `POST /contacts`, xử lý `409` bằng cách
  hiện link tới contact đã tồn tại) và "Import" (điều hướng `/contacts/import`).

### 5.2. `SegmentRuleBuilder` (dùng chung cho `/segments` và `FilterBar`)
Component đệ quy: `RuleGroup` (chọn AND/OR, danh sách `RuleCondition` hoặc `RuleGroup` con) +
`RuleCondition` (chọn loại FIELD/ATTRIBUTE/TAG → field registry tương ứng → comparator hợp lệ →
input giá trị đúng kiểu, kể cả input đặc biệt cho ngày tương đối `NOW`/`NOW-30d` nếu field là ngày).

### 5.3. `/contacts/import` — wizard 3 bước
1. Upload CSV (`name,email,phone,company`) → gọi `preview`.
2. Bảng review: mỗi dòng hiện badge NEW/DUPLICATE/INVALID; dòng DUPLICATE có dropdown Skip/Update
   (mặc định Skip, an toàn hơn), dòng INVALID hiện lỗi, không cho chọn gì (tự loại khỏi commit).
   Có nút áp dụng hàng loạt "Skip tất cả trùng" / "Update tất cả trùng".
3. Bấm "Import" → gọi `commit` → hiện kết quả (`created/updated/skipped/failed` + chi tiết lỗi từng
   dòng nếu có).

### 5.4. Contact/Company detail
- Profile card (field chuẩn, sửa qua `PATCH`).
- `CompanyPicker` (tìm/gán company qua `PUT .../company`).
- `CustomAttributesPanel` — render động theo `AttributeDefinition` list + giá trị hiện tại, input
  type theo `dataType` (STRING/NUMBER/BOOLEAN/DATE).
- `TagsPanel` — thêm/gỡ tag (autocomplete từ danh sách tag definition).
- `ChannelsList`, `NotesList` — đã có dữ liệu sẵn trong `ContactResponse`/endpoint riêng.

### 5.5. `/settings/attributes`, `/settings/tags`
CRUD đơn giản, 2 tab Contact/Company mỗi trang — không phức tạp, tận dụng lại y hệt pattern list/
create/delete.

## 6. Lộ trình đề xuất (song song được với nhau, không phụ thuộc cứng)

1. **Nền tảng**: API client layer (mục 3.4) + field registry (mục 3.1) — mọi thứ khác phụ thuộc đây.
2. **Contacts core**: `/contacts` (table + detail), không có filter/segment/import trước.
3. **Segment**: `SegmentRuleBuilder` + `/segments` + tích hợp `FilterBar`/sidebar vào `/contacts`.
4. **Companies**: gần như copy khối Contacts, đổi entityType.
5. **Import + Bulk**: `/contacts/import` wizard + `BulkActionToolbar`.
6. **Settings**: `/settings/attributes`, `/settings/tags`.

## 7. Việc chưa xác định được ở bước này (cần trả lời trước khi viết code)

- Framework/thư viện UI hiện có của `frontend/web` (chưa đọc code) — ảnh hưởng cách viết
  `SegmentRuleBuilder` (component library sẵn có hỗ trợ tree/nested form tốt đến đâu).
- Cách lưu tenant hiện tại ở FE (context/store nào đang giữ `activeTenantId`) — cần để nối vào
  `X-Tenant-Id`.
- Có cần responsive/mobile cho các trang quản trị này không, hay chỉ desktop (giống Intercom gốc).
