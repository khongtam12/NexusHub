# Giải thích tính năng: Attribute Definitions & mối liên hệ với Segment

> Phạm vi tài liệu: trả lời 3 câu hỏi — (1) trang
> `http://localhost:3000/dashboard/settings?tab=attributes` làm gì, (2) backend đã hoàn chỉnh
> chưa, (3) vì sao "Key" là khoá kỹ thuật bất biến và nó liên hệ thế nào với Segment. Đọc kèm
> code tại `frontend/web/src/features/dashboard/settings/components/data/attribute-definition-settings.tsx`.

## 1. Trang này là gì?

`AttributeDefinitionSettings` là màn hình quản trị **custom attribute** (thuộc tính tuỳ biến) cho
2 loại thực thể: **Contact** và **Company**. Mỗi tenant có thể tự định nghĩa thêm các trường dữ
liệu ngoài các field chuẩn có sẵn (`name`, `email`, `status`...), ví dụ: `utm_source`,
`industry`, `renewal_date`, `is_vip`...

Giao diện gồm 2 tab (Contacts / Companies), mỗi tab là 1 bảng liệt kê attribute đã tạo, với 3
hành động:

- **New attribute** — mở modal tạo mới, nhập `key`, `label`, `dataType`.
- **Sửa (icon bút)** — chỉ cho sửa `label` (tên hiển thị).
- **Xoá (icon thùng rác)** — xoá định nghĩa, kèm cảnh báo "Giá trị đã lưu trên mọi contact/company
  sẽ bị xoá theo".

Dòng mô tả ngay dưới tiêu đề đã tóm tắt đúng bản chất: *"hiển thị dưới dạng cột trong bảng, dùng
được trong Segment"* — đây chính là 2 nơi attribute này được tiêu thụ (xem mục 4).

## 2. Kiến trúc / luồng đi của dữ liệu

Attribute definition được sở hữu bởi **`taxonomy-service`** (không phải `contact-service`), vì nó
là khái niệm dùng chung cho nhiều loại thực thể (`EntityType`: `CONTACT`, `COMPANY`,
`CONVERSATION`, `KNOWLEDGE_CONTENT`).

```
Browser (settings?tab=attributes)
   │  attributeDefinitionService (frontend/web/src/services/attribute-definition.service.ts)
   ▼
api-gateway   /api/v1/attribute-definitions/**  (route [12], có AuthorizationFilter tenant-scoped)
   ▼
taxonomy-service
   AttributeDefinitionController → AttributeDefinitionService → AttributeDefinitionRepository
   (bảng attribute_definitions, unique theo (tenant_id, entity_type, attr_key))
   │
   │  khi contact-service cần validate/đọc giá trị attribute:
   ▼
contact-service --Feign(TaxonomyServiceClient)--> taxonomy-service
   AttributeValueService.applyUpdates(...)  // validate kiểu dữ liệu khi ghi contact/company
   │
   │  khi 1 attribute definition bị XOÁ:
   ▼
taxonomy-service publish event "taxonomy.attribute-definition.deleted" (RabbitMQ)
   ▼
contact-service AttributeDefinitionDeletedEventListener
   → xoá key mồ côi khỏi contacts.custom_attributes / companies.custom_attributes
```

Điểm quan trọng: **giá trị thật của attribute không nằm ở `taxonomy-service`.** `taxonomy-service`
chỉ giữ *định nghĩa* (schema). Giá trị cụ thể (`utm_source = "facebook"` của 1 contact) nằm trong
cột JSONB `custom_attributes` ngay trên bảng `contacts`/`companies` ở `contact-service`. Đây là lý
do khi tạo/sửa contact, `contact-service` phải gọi sang `taxonomy-service` để lấy danh sách
definition rồi validate kiểu dữ liệu (`AttributeValueService.matchesDataType`) trước khi cho phép
ghi.

## 3. Vì sao "Key" là khoá kỹ thuật, không đổi được sau khi tạo?

Nhìn vào 3 nơi `key` được dùng:

1. **Ràng buộc unique ở DB**: `uk_attrdef_tenant_entity_key` = `(tenant_id, entity_type, attr_key)`
   — `key` là định danh nghiệp vụ (business key), giống `email` của user hay `slug` của bài viết.
2. **Là tên field JSON thật sự trong `custom_attributes`**: khi bạn tạo attribute `key = "utm_source"`,
   giá trị được lưu là `contacts.custom_attributes = {"utm_source": "facebook"}`. `key` không phải
   metadata mô tả — nó **chính là tên cột logic** trong document JSON đó.
3. **Được Segment rule tham chiếu trực tiếp**: một điều kiện lọc segment kiểu `ATTRIBUTE` lưu
   `key` (không lưu `id` của định nghĩa) và biên dịch thành SQL `custom_attributes @> '{"<key>": ...}'::jsonb`
   (xem `SegmentQueryBuilder.buildAttributeLeaf`, mục 4 bên dưới).

Vì `key` vừa là unique constraint, vừa là tên trường dữ liệu đã ghi vào hàng nghìn bản ghi
contact/company, vừa là thứ mọi Segment rule đang trỏ tới — nếu cho đổi `key` sau khi tạo thì:

- Dữ liệu cũ (`custom_attributes` đã lưu với key cũ) sẽ **mồ côi** — không còn khớp với definition
  mới, vì key JSON cũ ≠ key mới.
- Mọi Segment đang có rule `ATTRIBUTE key=<key cũ>` sẽ **âm thầm sai** (không lỗi, nhưng lọc ra kết
  quả rỗng hoặc sai ý), vì SQL sinh ra `custom_attributes @> {"key_cu": ...}` không còn khớp bản ghi
  nào.

Do đó `key` được thiết kế giống hệt "technical key" quen thuộc (analytics event name, DB column
name, feature flag key...): **đặt cẩn thận 1 lần, không cho sửa** — muốn đổi tên hiển thị thì sửa
`label` (cho phép sửa tự do), còn muốn đổi `key` thì phải xoá và tạo attribute mới (chấp nhận mất
liên kết dữ liệu cũ, đúng như cảnh báo khi xoá).

Cùng lý do đó, `dataType` (Text/Number/Yes-No/Date) cũng **không đổi được sau khi tạo** — vì dữ
liệu đã lưu (kiểu JSON: string/number/boolean) sẽ không tự chuyển kiểu, và Segment rule (`EQUALS`,
`CONTAINS`...) được biên dịch dựa trên giả định kiểu dữ liệu cố định của `key` đó.

Regex validate `^[a-z0-9_]+$` (chữ thường, số, gạch dưới) là quy ước đặt tên kiểu "snake_case
machine key", tránh khoảng trắng/ký tự đặc biệt/hoa-thường lẫn lộn — giống quy ước đặt tên cột SQL
hoặc key JSON mà nhiều hệ thống áp dụng.

## 4. Mối liên hệ với Segment

**Segment** (nằm ở `contact-service`, xem `docs/phase-3-segment-engine-plan.md`) là một "bộ lọc đã
đặt tên" giúp nhóm Contact/Company theo điều kiện, tương tự khái niệm "Segment" của Intercom/HubSpot
(ví dụ segment "Active" = liên hệ có `lastActivityAt` trong 30 ngày gần nhất).

Một Segment gồm:

- `name`, `entityType` (`CONTACT`/`COMPANY`).
- `rule`: cây điều kiện đệ quy, node nhóm (`AND`/`OR`) hoặc node lá 1 trong 3 loại:
  - **`FIELD`** — lọc theo field chuẩn có sẵn (`status`, `email`, `createdAt`...), whitelist cứng
    trong `SegmentFieldRegistry`.
  - **`ATTRIBUTE`** — lọc theo **custom attribute do người dùng tự định nghĩa** ở chính trang này.
    Node lưu `key` (khớp `AttributeDefinition.key`) + `comparator` (`EQUALS`, `NOT_EQUALS`,
    `IS_SET`, `IS_NOT_SET`, `CONTAINS`) + `value`.
  - **`TAG`** — lọc theo tag đã gán (tag cũng là khái niệm của `taxonomy-service`, resolve qua
    Feign trước khi build SQL).

Khi evaluate 1 Segment có điều kiện `ATTRIBUTE`, `SegmentQueryBuilder.buildAttributeLeaf` sinh SQL
native trên cột JSONB, ví dụ với `key = "utm_source"`, `comparator = EQUALS`, `value = "facebook"`:

```sql
custom_attributes @> '{"utm_source":"facebook"}'::jsonb
```

hoặc với `IS_SET`:

```sql
jsonb_exists(custom_attributes, 'utm_source')
```

Đây là lý do UI rule builder (`rule-condition-editor.tsx`) khi người dùng chọn loại `ATTRIBUTE` sẽ
gọi `attributeDefinitionService.listAttributeDefinitions(...)` để hiển thị dropdown đúng những
`key`/`label` đã tạo ở trang Settings này (`options={attributeDefs.map(d => ({ value: d.key, label: d.label }))}`)
— tức là **Segment không tự "biết" có những attribute nào, nó phụ thuộc hoàn toàn vào danh sách
định nghĩa từ trang `?tab=attributes`.** Tạo attribute mới ở đây → ngay lập tức xuất hiện trong
dropdown xây rule Segment.

Vòng đời xoá cũng nối 2 tính năng lại với nhau: xoá 1 attribute definition → event
`taxonomy.attribute-definition.deleted` → `contact-service` xoá key mồ côi khỏi
`custom_attributes` của mọi contact/company. **Nhưng** — đây là một khoảng trống cần lưu ý (xem
mục 6): hệ thống **không** tự động dọn hoặc cảnh báo các Segment đang có rule tham chiếu `key` vừa
bị xoá; rule đó sẽ tồn tại và khi evaluate sẽ không khớp bản ghi nào (không lỗi, nhưng silently
trở nên vô nghĩa).

## 5. Backend đã hoàn chỉnh chưa?

**Đã hoàn chỉnh cho phạm vi CRUD attribute definition + tiêu thụ ở contact-service + Segment**,
cụ thể đã có đủ:

| Thành phần | File | Trạng thái |
|---|---|---|
| Model + unique constraint | `taxonomy-service/model/AttributeDefinition.java` | ✅ |
| CRUD service | `taxonomy-service/service/AttributeDefinitionService.java` | ✅ Create/List/Update(label)/Delete |
| REST controller | `taxonomy-service/controller/AttributeDefinitionController.java` | ✅ 4 endpoint khớp với frontend service |
| Event khi xoá | `AttributeDefinitionDeletedEvent(Publisher)` | ✅ publish qua RabbitMQ |
| Validate khi ghi giá trị | `contact-service/service/AttributeValueService.java` | ✅ check unknown key + đúng kiểu dữ liệu |
| Dọn dữ liệu mồ côi | `contact-service/listener/AttributeDefinitionDeletedEventListener.java` | ✅ |
| Route qua gateway + tenant auth | `api-gateway/application.properties` route [12], `AuthorizationFilter` | ✅ |
| Tiêu thụ trong Segment rule | `SegmentQueryBuilder.buildAttributeLeaf`, `rule-condition-editor.tsx` | ✅ |

**Các điểm còn giới hạn / chưa làm (không phải lỗi, mà là phạm vi cố ý để lại)**:

1. **`optionsJson`** — cột đã có trong model (`AttributeDefinition.optionsJson`) và DTO response,
   nhưng **không có nơi nào set giá trị này** (không route/logic nào ghi). Đây rõ ràng là chỗ để
   dành cho tương lai (kiểu dữ liệu `SELECT`/enum với danh sách option cố định), hiện tại 4
   `dataType` hỗ trợ (`STRING`, `NUMBER`, `BOOLEAN`, `DATE`) đều không cần nó.
2. **Không so sánh khoảng giá trị (`GREATER_THAN`/`LESS_THAN`) cho custom attribute** trong Segment
   — chỉ hỗ trợ cho field chuẩn. Lý do ghi rõ trong plan: so sánh khoảng cho JSONB cần biết
   `dataType` để `CAST` đúng, để lại làm sau.
3. **Xoá attribute không cảnh báo/chặn nếu đang được Segment nào đó sử dụng** — như nêu ở mục 4,
   đây là khoảng trống UX (không phải backend thiếu chức năng, mà là chưa có bước kiểm tra
   ràng buộc chéo giữa `taxonomy-service` và `Segment` của `contact-service`, vốn ở 2 service
   khác nhau nên không thể FK trực tiếp).
4. **Segment không filter chéo Company↔Contact** (vd lọc Contact theo attribute của Company liên
   kết) — giới hạn phạm vi đã chốt từ đầu, không phải thiếu sót.

Kết luận: với đúng những gì trang `?tab=attributes` đang thao tác (tạo/sửa tên/xoá attribute, dùng
trong bảng và trong Segment), **backend đã đầy đủ và khớp 100% với frontend hiện tại** — không có
endpoint nào frontend gọi mà backend thiếu.
