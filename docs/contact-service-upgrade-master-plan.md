# Kế hoạch tổng thể nâng cấp Contact Service (Backend)

> Tài liệu này là bản đồ tổng thể (master plan), thể hiện **mối quan hệ và thứ tự phụ thuộc**
> giữa các tính năng cần thêm. Không đi sâu vào thiết kế class/API chi tiết cho từng tính năng —
> mỗi tính năng khi triển khai thật sẽ có 1 file kế hoạch riêng (theo đúng phong cách
> `google-oauth-login-plan.md` đã có trong thư mục này).
>
> Phạm vi: **chỉ backend**. Không bao gồm frontend, không bao gồm RBAC/quyền chi tiết theo role.

## 1. Bối cảnh

Gap analysis đã thực hiện (so với Intercom Contacts) cho thấy `contact-service` hiện tại có nền
tảng tốt ở 2 việc: identity resolution đa kênh (`ContactChannel`) và merge-on-identify
(`ContactService.identifyContact` + `ContactMergedEvent` qua RabbitMQ). Phần còn thiếu, xếp theo
mức ảnh hưởng kiến trúc giảm dần:

1. Không có custom attribute (schema cứng, đổi field phải migrate DB).
2. Không có segment (nhóm động theo rule).
3. `company` chỉ là 1 cột string, không phải entity.
4. Không có tag.
5. Thiếu nhóm attribute hành vi/kỹ thuật/marketing (geo, UTM, device, trạng thái email...).
6. Không có bulk action (export/archive/subscribe hàng loạt).
7. Không có đường tạo/import contact thủ công cho admin.
8. `ChannelType` thiếu kênh, `ContactResponse` thiếu trả channels/tags/attributes.

Kế hoạch này gộp 8 mục trên thành các **khối tính năng có quan hệ phụ thuộc**, để triển khai đúng
thứ tự, tránh làm segment trước rồi phải đập đi làm lại vì thiếu attribute, hoặc làm attribute
riêng cho từng service rồi phải hợp nhất sau.

## 2. Quyết định kiến trúc bao trùm: tách phần dùng chung ra khỏi `contact-service`

Đây là quyết định ảnh hưởng đến toàn bộ các tính năng phía sau, nên chốt trước tiên.

**Hiện trạng convention của hệ thống** (đã kiểm tra `backend/*/pom.xml` và các Feign client như
`ContactServiceClient`, `WorkSpaceClient`, `MembershipClient`): mỗi bounded context là **1
microservice độc lập, tự sở hữu 1 database Postgres riêng** (`contact-service` DB riêng,
`workspace-service` DB riêng...), không có Maven module cha dùng chung code. Service này muốn dùng
dữ liệu/logic của service khác thì gọi qua **OpenFeign** (`@FeignClient(url = "${x.service.base-url}")`),
không import code trực tiếp. Đây là pattern nhất quán xuyên suốt toàn bộ `backend/`.

**Vấn đề**: bạn yêu cầu Tag (và các phần dùng chung khác) không phụ thuộc hoàn toàn vào
`contact-service`, để sau này `conversation-service` hoặc 1 domain CRM khác (deal, task...) có thể
dùng lại tag/custom-attribute mà không phải copy code hoặc gọi vòng qua `contact-service`.

**Quyết định**: tạo **1 service mới, nhỏ, dùng chung** — gợi ý tên `taxonomy-service` — sở hữu 2
khái niệm thực sự generic, không thuộc riêng domain nào:

- **Tag** (định nghĩa tag + gán tag): `entity_type` (CONTACT, COMPANY, CONVERSATION, ...) +
  `entity_id` — polymorphic, không biết gì về nghiệp vụ contact.
- **Attribute Definition** (schema của custom attribute: key, kiểu dữ liệu, entity_type áp dụng,
  ai tạo): cũng polymorphic theo `entity_type`.

**Không tách theo hướng "shared Maven library"** vì repo hiện không có multi-module cha — thêm 1
lib dùng chung sẽ phá vỡ convention "mỗi service tự build/deploy độc lập" đang dùng nhất quán, và
kéo theo phải đồng bộ version lib giữa nhiều service mỗi lần đổi. Thêm 1 REST service nhỏ, gọi qua
Feign, đúng đường mà `ContactServiceClient`/`WorkSpaceClient` đã đi — **rẻ hơn về lâu dài** dù có
thêm 1 network hop.

**Điều KHÔNG tách ra**: giá trị thật của custom attribute (`attribute values`), Company, và Segment
**ở lại trong `contact-service`**. Lý do: segment cần filter/query trên dữ liệu này liên tục
(hot path), nếu giá trị nằm ở service khác thì mỗi lần evaluate segment phải cross-service join —
chậm và phức tạp. `taxonomy-service` chỉ giữ **schema** (định nghĩa attribute có gì, tag có gì),
còn **data** (attribute value của từng contact, company entity, segment rule) thuộc về domain sở
hữu nó. `contact-service` cache/đọc definition từ `taxonomy-service` (thao tác admin, tần suất
thấp), không đọc lại mỗi request.

Tóm lại, ranh giới:

| Thuộc `taxonomy-service` (dùng chung) | Thuộc `contact-service` (riêng domain CRM) |
|---|---|
| Tag definition + Tag assignment (polymorphic) | Company (entity, thuộc tính B2B) |
| Attribute definition (schema, polymorphic) | Attribute value (JSONB gắn với từng Contact/Company) |
| | Segment (rule + evaluation) |
| | Bulk action, admin create/import |

## 3. Danh mục tính năng & quan hệ phụ thuộc

| Mã | Tính năng | Thuộc service | Phụ thuộc vào | Vì sao phụ thuộc |
|---|---|---|---|---|
| F1 | `taxonomy-service` mới: Tag + Attribute Definition | taxonomy-service (mới) | — | Nền tảng, không phụ thuộc gì, phải xong trước vì mọi thứ khác đọc definition từ đây |
| F2 | Custom Attribute Value trên Contact (cột JSONB + validate theo definition) | contact-service | F1 | Cần biết attribute nào hợp lệ, kiểu dữ liệu gì, trước khi cho ghi value |
| F3 | Company là entity riêng (tách khỏi field string) | contact-service | — (độc lập với F1/F2 về mặt kỹ thuật) | Không phụ thuộc kỹ thuật, nhưng nên làm cùng đợt với F2 vì Company cũng cần custom attribute (Plan, Industry...) qua F1/F2 — làm sau F2 để tái dùng luôn cơ chế attribute value cho Company thay vì làm 2 lần |
| F4 | Tag assignment tích hợp vào contact-service (gọi `taxonomy-service`) | contact-service (gọi F1 qua Feign) | F1 | Cần Tag definition tồn tại trước khi gán |
| F5 | Segment engine (rule definition + evaluation) cho People segment và Company segment | contact-service | F2, F3, F4 | Rule của segment filter trên: field chuẩn + attribute value (F2) + company (F3) + tag (F4) — segment chỉ có ý nghĩa khi các nguồn dữ liệu để filter đã tồn tại |
| F6 | Bulk action (export, archive, subscribe/unsubscribe hàng loạt) | contact-service | F5 (target theo segment/filter), F4 (gắn/gỡ tag hàng loạt) | Bulk action cần 1 tập hợp contact đã được xác định — tập đó chính là kết quả của filter/segment |
| F7 | Admin tạo/import contact thủ công (tạo Lead/User, import CSV) | contact-service | F2, F3, F4 (không bắt buộc F5/F6) | Khi tạo/import cần gán attribute, company, tag ngay từ đầu; import hàng loạt dùng lại validate của F2 |
| F8 | Mở rộng `ChannelType`, `ContactResponse` trả đủ channels/tags/attributes | contact-service | F2, F4 | Chỉ nên trả field khi field đó đã tồn tại thật (tránh đổi response 2 lần) |

## 4. Sơ đồ phụ thuộc

```
F1 (taxonomy-service: Tag + Attribute Definition)
 ├──> F2 (Attribute Value trên Contact)
 │      └──> F3 (Company entity — tái dùng attribute value)
 │              └──> F5 (Segment engine) ──> F6 (Bulk action)
 └──> F4 (Tag assignment) ─────────────────┘         │
                                                       ▼
                                        F7 (Admin create/import) ← F2, F3, F4
                                        F8 (Response đầy đủ)      ← F2, F4
```

Đọc sơ đồ: F1 luôn phải xong trước tiên (mọi nhánh đều bắt nguồn từ đó). F5 (Segment) là tính năng
"đắt" nhất về phụ thuộc — cần cả 3 nguồn dữ liệu (attribute, company, tag) sẵn sàng mới làm được
đúng, nên **không thể làm segment sớm** dù đây là tính năng giá trị nghiệp vụ cao nhất. F6/F7/F8 là
các nhánh lá, có thể làm song song với nhau sau khi nhánh chính xong.

## 5. Lộ trình triển khai theo giai đoạn

- **Giai đoạn 0 — Nền tảng dùng chung**: F1 (`taxonomy-service` mới — service, DB, route gateway,
  Feign client mẫu để `contact-service` gọi vào).
- **Giai đoạn 1 — Dữ liệu mô tả contact**: F2 (attribute value) song song F4 (tag assignment) —
  cả hai đều chỉ phụ thuộc F1, độc lập với nhau, làm song song được.
- **Giai đoạn 2 — Company**: F3, dùng lại cơ chế attribute value từ F2 cho thuộc tính công ty
  (Plan, Industry, Size...).
- **Giai đoạn 3 — Segment**: F5, khối trung tâm, chỉ bắt đầu khi giai đoạn 1 + 2 xong.
- **Giai đoạn 4 — Vận hành & hoàn thiện**: F6 (bulk action), F7 (admin create/import), F8 (response
  đầy đủ) — làm song song, đều là nhánh lá.

## 6. Quyết định cần chốt trước khi code (rủi ro nếu bỏ qua)

1. **Tên & DB của `taxonomy-service`** — cần 1 Postgres DB mới (`taxonomy-service`), 1 route mới ở
   `api-gateway`, đúng convention các service khác đang có.
2. **Sự kiện thay đổi qua RabbitMQ**: khi 1 Attribute Definition bị xoá/đổi kiểu dữ liệu ở
   `taxonomy-service`, `contact-service` (đang có value theo definition đó) cần biết để xử lý dữ
   liệu mồ côi — nên phát event tương tự pattern `ContactMergedEvent` (`AFTER_COMMIT`) thay vì để
   `contact-service` tự phát hiện qua polling.
3. **Giới hạn phạm vi Segment ở bản đầu tiên**: Intercom cho phép 1 People segment filter luôn theo
   thuộc tính Company (join). Bản đầu tiên nên **giới hạn** People segment chỉ filter trên field của
   chính Contact + attribute value + tag của Contact, **chưa** cho filter chéo sang Company — tránh
   over-engineering rule engine ngay từ đầu; join sang Company có thể thêm ở giai đoạn sau khi đã
   có dữ liệu thật để đánh giá nhu cầu.
4. **Định dạng lưu attribute value**: JSONB (linh hoạt, ít bảng, nhưng filter/segment trên JSONB cần
   index GIN) hay bảng EAV riêng (`contact_attribute_value` dòng-theo-dòng, dễ index từng cột hơn
   nhưng nhiều bảng/join hơn) — nên quyết định khi thiết kế chi tiết F2, dựa trên việc segment (F5)
   sẽ query attribute như thế nào.
5. **Ai gọi `taxonomy-service` khi cần hiển thị tag/attribute cho danh sách contact** — nên cache ở
   phía `contact-service` (definition ít đổi) thay vì gọi Feign mỗi request list.

## 7. Ngoài phạm vi kế hoạch này

- Frontend (bảng cột tuỳ biến, UI tạo segment, UI quản lý tag...).
- Phân quyền chi tiết theo role cho từng thao tác (dùng lại cơ chế RBAC hiện có của
  `membership-service`, không thiết kế mới).
- Tích hợp UTM/geo/device thực tế từ tracking script — F2 chỉ tạo *chỗ chứa* (attribute schema),
  không bao gồm việc xây dựng script/pixel thu thập dữ liệu này.
- Conversation history hợp nhất đa kênh trong 1 view (thuộc `conversation-service`, không phải
  `contact-service`).
