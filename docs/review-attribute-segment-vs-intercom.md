# Đánh giá Attribute Definitions & Segment — đối chiếu Intercom, đề xuất nâng cấp

> Nguồn đối chiếu: Intercom help — [Segment your contacts](https://www.intercom.com/help/en/articles/324-how-to-segment-your-contacts),
> [Custom data attributes](https://www.intercom.com/help/en/articles/179-create-and-track-custom-data-attributes-cdas).
> Phạm vi review: toàn bộ luồng đã dựng ở `taxonomy-service` (AttributeDefinition) +
> `contact-service` (Segment) + UI liên quan (`attribute-definition-settings.tsx`,
> `segments-page.tsx`, `segment-rule-builder/*`, `entity-attributes-tab.tsx`).

## 1. Kết luận nhanh

Code hiện tại **đã bao phủ phần lớn mô hình Intercom**, không cần viết lại — đây là việc **vá các
khoảng trống cụ thể**, không phải thiết kế lại kiến trúc. Đã có sẵn và đúng tinh thần Intercom:

- Trang **Settings → Segments** (`segments-page.tsx`) gần như song song với
  `Settings > Data > People > Segments` của Intercom: có "Default segments" (Active/New, có thể
  ẩn/hiện) + "Custom segments" (CRUD, cột đếm số lượng, nút "View results").
- Rule builder cây AND/OR với 3 loại điều kiện (FIELD/ATTRIBUTE/TAG), evaluate động (không cache) —
  đúng tinh thần "live segment" của Intercom.
- Attribute có 4 kiểu dữ liệu tương ứng gần 1:1 với CDA, `key` bất biến sau khi tạo, form nhập giá
  trị theo đúng kiểu (`EntityAttributesTab`) trên từng contact/company — đúng mô hình per-profile
  CDA editing.

## 2. Bảng đối chiếu mức độ hoàn thiện

| Tính năng Intercom | Trạng thái NexusHub | Đánh giá |
|---|---|---|
| CDA: 4 kiểu dữ liệu | STRING/NUMBER/BOOLEAN/DATE | Đủ |
| CDA: key bất biến | Đúng (chỉ sửa `label`) | Đủ |
| CDA: archive thay vì xoá cứng | **Không có** — `DELETE` xoá hẳn record + dọn key khỏi mọi contact/company | **Thiếu, rủi ro cao** |
| CDA: soft limit số lượng/workspace | Không giới hạn | Thiếu, rủi ro thấp-trung |
| CDA: set giá trị qua nhiều kênh (form, API, CSV import) | Chỉ có form trên profile + API ghi trực tiếp | Thiếu CSV import (đã ghi rõ "ngoài phạm vi" ở `phase-4-bulk-import-response-plan.md`) |
| Segment: rule AND/OR trên field/attribute/tag | Có (`SegmentRule` cây đệ quy) | Đủ |
| Segment: so sánh khoảng (`>`, `<`) cho field ngày | Có, kể cả giá trị tương đối `NOW-30d` | Đủ |
| Segment: so sánh khoảng cho **custom attribute** | **Không có** — `ATTRIBUTE` chỉ hỗ trợ EQUALS/NOT_EQUALS/IS_SET/IS_NOT_SET/CONTAINS | **Thiếu, đáng làm** |
| Segment: mặc định Active/New có sẵn | Có (client-side builtin filter, không phải row DB) | Đủ, cách làm hợp lý |
| Segment: cảnh báo query quá phức tạp / kết quả quá lớn | Không có | Thiếu, rủi ro trung bình khi data lớn |
| Segment: đếm số lượng cạnh mỗi segment | Có (`getCount`) | Đủ |
| Xoá CDA đang được Segment dùng | Intercom: archive an toàn vì segment cũ vẫn đọc được tên | NexusHub: **xoá cứng, không cảnh báo Segment nào đang tham chiếu key đó** | **Thiếu, rủi ro cao** |

## 3. Đề xuất theo độ ưu tiên

### P0 — Nên làm sớm (rủi ro mất dữ liệu / segment âm thầm sai)

**3.1. Đổi `DELETE /attribute-definitions/{id}` từ hard-delete sang archive**

- *Hiện trạng*: `AttributeDefinitionService.deleteAttributeDefinition` xoá thẳng row DB, publish
  event khiến `contact-service` xoá vĩnh viễn key đó khỏi `custom_attributes` của **mọi**
  contact/company. Không thể hoàn tác.
- *Rủi ro*: xoá nhầm 1 attribute đang dùng thật (vd `industry`) → mất dữ liệu toàn bộ tenant, không
  khôi phục được.
- *Đề xuất cụ thể*:
  - Thêm cột `archived_at` (nullable) vào `AttributeDefinition`.
  - `deleteAttributeDefinition` → set `archived_at = now()` thay vì `repository.delete(...)`.
  - `listAttributeDefinitions` mặc định lọc `archived_at IS NULL`; **không** publish event dọn
    `custom_attributes` nữa (giữ nguyên giá trị cũ, giống Intercom "archive không mất dữ liệu").
  - Unique constraint `(tenant_id, entity_type, attr_key)` cần cân nhắc: hoặc cho phép tạo lại
    cùng `key` sau khi archive (Intercom **không** cho phép, coi key đã archive vẫn "chiếm chỗ"),
    hoặc đổi thành unique trên `(tenant_id, entity_type, attr_key, archived_at)` để cho tạo lại —
    khuyến nghị **theo đúng Intercom: không cho tái sử dụng key đã archive**, tránh 2 attribute
    trùng key khác thời điểm gây nhầm lẫn khi đọc lịch sử.
  - Việc xoá vĩnh viễn (nếu cần) tách thành thao tác riêng, rõ ràng là "purge", không gắn vào nút
    xoá thông thường.

**3.2. Cảnh báo khi archive/xoá attribute đang được Segment tham chiếu**

- *Hiện trạng*: không có kiểm tra chéo nào. `taxonomy-service` và `Segment` (ở `contact-service`)
  là 2 service khác nhau nên không có FK — nhưng vẫn cần 1 lượt kiểm tra tại thời điểm xoá.
- *Đề xuất*: trước khi archive, `taxonomy-service` gọi (hoặc `contact-service` expose) 1 endpoint
  kiểu `GET /api/v1/segments/references?entityType=&key=` quét `SegmentRule` JSONB tìm node
  `ATTRIBUTE` có `key` trùng, trả về danh sách segment bị ảnh hưởng → hiển thị cảnh báo ở modal xoá
  trong `attribute-definition-settings.tsx` (dạng: *"Attribute này đang được dùng trong 2 segment:
  X, Y — xoá vẫn được nhưng các segment đó sẽ không còn khớp đúng ý ban đầu"*). Không cần chặn cứng
  (giữ đơn giản), chỉ cần cảnh báo minh bạch.

### P1 — Nên làm để sát tính năng thật của Intercom

**3.3. Hỗ trợ `GREATER_THAN`/`LESS_THAN` cho `ATTRIBUTE` khi `dataType = NUMBER` hoặc `DATE`**

- *Hiện trạng*: `SegmentQueryBuilder.buildAttributeLeaf` chỉ có EQUALS/NOT_EQUALS/IS_SET/IS_NOT_SET/CONTAINS.
  Đây chính là ví dụ Intercom nêu trong tài liệu CDA ("Uploaded photos more than 80" — so sánh
  khoảng trên 1 CDA số).
- *Đề xuất*: `buildAttributeLeaf` cần biết `dataType` của `key` (hiện tại rule chỉ lưu `key`, không
  lưu `dataType`) → khi build SQL, `SegmentService` tra thêm danh sách `AttributeDefinition` (đã có
  sẵn qua `TaxonomyServiceClient`) để biết cách CAST: `(custom_attributes->>'key')::numeric > ?`
  cho NUMBER, `(custom_attributes->>'key')::date > ?` cho DATE. Đúng như ghi chú "để lại làm sau"
  trong `phase-3-segment-engine-plan.md` — giờ là thời điểm hợp lý để làm, vì đây là gap rõ ràng so
  với Intercom thật.

**3.4. Soft limit số lượng attribute active / tenant**

- *Đề xuất*: thêm check đơn giản trong `createAttributeDefinition` — đếm số definition
  `archived_at IS NULL` theo `(tenantId, entityType)`, nếu vượt ngưỡng (vd 100–250, tuỳ nhu cầu
  thực tế) thì trả `400`. Tránh 1 tenant tạo tràn lan attribute làm phình JSONB và làm chậm GIN
  index.

### P2 — Cân nhắc, không cấp thiết

**3.5. Cảnh báo hiệu năng khi segment quét dữ liệu lớn**

- Intercom cảnh báo khi query "quá phức tạp" hoặc company match > 50.000. NexusHub hiện chưa có
  guard tương tự. Ở quy mô hiện tại (theo `phase-3-segment-engine-plan.md`, chưa cần cache) thì
  chưa cấp thiết, nhưng **cần xác nhận 2 GIN index đã tạo thật trên môi trường chạy**
  (`idx_contacts_custom_attributes_gin`, `idx_companies_custom_attributes_gin` — đây là 2 câu SQL
  chạy tay, không tự động qua `ddl-auto=update`). Nếu chưa chạy, mọi filter `ATTRIBUTE` đang
  full-scan JSONB — nên kiểm tra trước khi lo tới rate-limit độ phức tạp.

**3.6. Company chưa có "activity" thật**

- `builtin-filters.ts` ghi chú rõ: Company "Active" đang dùng `createdAt` trong 7 ngày làm proxy
  tạm, không phải hoạt động thật. Nếu sản phẩm cần "Company active" đúng nghĩa (có tương tác gần
  đây), cần thêm field `lastActivityAt` thật cho `Company` (đã có sẵn ở `Contact`) — việc này phụ
  thuộc nguồn cập nhật activity nào tính là "company hoạt động" (contact nào đó thuộc company
  nhắn tin? bất kỳ contact nào update?), nên đây là quyết định sản phẩm cần chốt trước khi code.

**3.7. CSV import chưa map custom attribute/tag**

- Đã ghi nhận có chủ đích ngoài phạm vi ở giai đoạn F8 (`phase-4-bulk-import-response-plan.md` dòng
  607). Nếu muốn sát Intercom (CDA populate được qua CSV import), đây là việc làm thêm ở tầng FE
  (UI ánh xạ cột) — không phải thiếu ở backend (API update attribute value đã có sẵn, chỉ cần FE
  gọi đúng khi import).

## 4. Đề xuất bước tiếp theo

Khuyến nghị làm theo đúng thứ tự ưu tiên ở trên, **bắt đầu với 3.1 (archive thay vì hard-delete)**
vì đây là rủi ro mất dữ liệu thật, không phải cải tiến trải nghiệm — nên xử lý trước khi có dữ liệu
thật bị xoá nhầm. Tôi đề xuất viết 1 doc phân tích/schema riêng cho đúng phần 3.1 + 3.2 (đổi cột DB,
đổi hành vi event, đổi API contract — có ảnh hưởng schema, cần rà kỹ trước khi code) theo đúng
quy trình plan-trước-khi-code đã dùng cho các phase trước, rồi mới đến 3.3 (so sánh khoảng cho
attribute) vì đây là phần kỹ thuật rõ ràng hơn, ít quyết định thiết kế hơn.
