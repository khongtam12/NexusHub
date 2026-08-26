# Thứ tự triển khai Frontend (chốt lại sau khi thêm Ant Design + ưu tiên backend)

> Hợp nhất [`frontend-contacts-build-plan.md`](./frontend-contacts-build-plan.md) và
> [`frontend-contacts-gap-analysis.md`](./frontend-contacts-gap-analysis.md) thành 1 thứ tự thực thi
> duy nhất, sau 2 quyết định mới: (1) dùng **Ant Design** thay vì tự build UI primitive, (2)
> **backend là nguồn sự thật** — ảnh Intercom chỉ là gợi ý bố cục/tương tác, không phải đặc tả phải
> theo đúng từng chi tiết. Vẫn là bước phân tích, chưa viết code.

## 1. Ant Design thay đổi những gì trong plan cũ

Plan gốc coi `SegmentRuleBuilder`/`ColumnPicker` là 2 thành phần khó nhất vì không có primitive nào
để dùng. Với antd, phần lớn primitive đã có sẵn — việc còn lại là **ghép đúng**, không phải tự viết
từ số 0:

| Việc cần | Antd component | Ghi chú khớp với backend |
|---|---|---|
| Bảng contact/company | `Table` | `rowSelection` có sẵn checkbox chọn nhiều dòng → bulk action không cần tự xây phần chọn dòng |
| Panel chi tiết (thay `ContactDetailPanel` tự viết) | `Drawer` | Đúng y hệt pattern "slide-over 440px" đang có, thay được luôn phần CSS position tự viết |
| Tab trong Drawer (Channels/Notes/Attributes/Tags) | `Tabs` | |
| Form sửa contact/company | `Form` + `Input` | |
| **Input custom attribute theo `dataType`** | `Input` (STRING) / `InputNumber` (NUMBER) / `Switch` (BOOLEAN) / `DatePicker` (DATE) | Khớp thẳng 1-1 với `AttributeDataType` enum bên `taxonomy-service` — không cần tự viết logic chọn input type, chỉ switch component theo `dataType` |
| Chọn/gán tag | `Select` (mode `multiple` hoặc `tags`) | |
| Modal xác nhận/sửa | `Modal` | Giữ nguyên `toast.tsx` hiện có cho thông báo (dùng chung toàn app, không đổi riêng cho phần này) |
| Upload CSV | `Upload.Dragger` | |
| Bảng review import (NEW/DUPLICATE/INVALID) | `Table` + `Tag` (badge trạng thái) + `Select` inline (chọn Skip/Update) | |
| Sidebar danh sách segment | `Menu` | |
| Đếm số lượng segment | `Badge`/`Tag` | |
| `SegmentRuleBuilder` (cây AND/OR) | Ghép `Card` + `Radio.Group` (AND/OR) + `Select` (loại điều kiện: Field/Attribute/Tag) + `Form.List` (quản lý mảng `conditions` lồng nhau) + `Button` (thêm điều kiện/nhóm con) | **Vẫn phải tự thiết kế luồng** — antd không có "rule builder" dựng sẵn, chỉ cấp primitive để ghép nhanh hơn, đây vẫn là phần tốn công nhất |

### 1.1. Cô lập antd — chỉ ảnh hưởng khu Contacts, không đụng phần còn lại của app

Nguyên tắc: **ưu tiên tuyệt đối cái đã có** (Tailwind + theme tối/cam hiện tại) trên toàn app; antd
chỉ tồn tại trong 1 nhánh route riêng, không rò rỉ ra ngoài. 2 cơ chế cụ thể:

**a) Chặn xung đột CSS bằng CSS Cascade Layers (đảm bảo bằng cấu trúc, không phải may rủi thứ tự
load file).** Tailwind v4 hỗ trợ `@layer` gốc trình duyệt; antd 5 hỗ trợ inject CSS-in-JS vào 1
layer riêng qua `StyleProvider`. Khai báo thứ tự layer 1 lần ở CSS gốc, đặt layer `antd` nằm giữa
`base` (Preflight) và `utilities`:
```css
@layer theme, base, antd, components, utilities;
@import "tailwindcss";
```
Theo đặc tính CSS Cascade Layer, **layer khai báo sau luôn thắng layer khai báo trước, bất kể độ đặc
hiệu (specificity)** — nên style antd (`.ant-btn`, `.ant-table`...) luôn thắng Preflight (chỉ reset
theo thẻ HTML trần), còn `utilities` (Tailwind) vẫn là layer cuối nếu cần ghi đè tay 1 chỗ cụ thể.
Antd 5 (khác antd 4) **không có file reset CSS toàn cục** — style chỉ áp cho class `.ant-*`, tự nó đã
khó "rò rỉ" ra thẻ HTML trần ở trang khác kể cả không có layer; layer là để đảm bảo chắc chắn.

**b) Bọc `AntdRegistry` + `ConfigProvider` ở layout của 1 route-group riêng, KHÔNG bọc ở root
layout.** Route-group này chứa đúng: `contacts`, `companies`, `segments`,
`settings/tags`, `settings/attributes`. `ConfigProvider` set `theme.algorithm: darkAlgorithm` +
`token.colorPrimary` map sang cam đang dùng, `colorBgContainer` map sang `#0e0f15`... Mọi trang khác
(`/dashboard/home`, `/dashboard/inbox`, `/dashboard/settings/channels`...) hoàn toàn không import,
không chạm context, không nhận style nào từ antd.

**c) Bước xác nhận trước khi code thật (spike)**: dựng 2 cấu hình trên → thả tạm 1 `Button` + 1
`Table` antd vào `/dashboard/contacts` → xác nhận đúng tông tối/cam, không vỡ layout xung quanh →
điều hướng sang `/dashboard/home` hoặc `/dashboard/inbox` → xác nhận **không có gì thay đổi**, không
tồn dư style/font/scrollbar nào từ antd. Pass cả 2 mới coi rủi ro đã đóng.

Thêm `antd` + `@ant-design/cssinjs` vào `package.json` (chưa có trong dependency hiện tại) — việc
kỹ thuật đầu tiên, làm cùng lúc dựng spike trên.

## 2. Backend là nguồn sự thật — áp dụng cụ thể vào từng chỗ plan cũ đang bám ảnh Intercom

Rà lại `frontend-contacts-build-plan.md` mục 2, xác nhận lại hướng xử lý theo đúng tinh thần "ảnh chỉ
là gợi ý":

| Chi tiết trong ảnh Intercom | Quyết định |
|---|---|
| Checklist cột dài hàng chục field cứng (UTM, geo, browser, hard bounced...) | **Không** copy danh sách này vào code. Cột hiển thị = field chuẩn cứng (rất ít: name/email/phone/status/type/company/lastActivityAt/emailSubscribed) + `GET /attribute-definitions` động. Muốn có cột "Industry" thì tenant tự tạo attribute, UI không biết trước tên field nào sẽ tồn tại |
| Segment "Make hidden" theo từng người dùng | **Không làm** — backend không có field này, thêm ở FE sẽ là state giả, mất đồng bộ giữa các thiết bị/phiên. Bỏ hẳn khỏi phạm vi, không giả lập bằng localStorage |
| Lead vs User | **Không dịch máy móc** — hiển thị đúng theo `ContactType` thật (`GUEST`/`IDENTIFIED`), đặt nhãn tiếng Việt phù hợp ngữ nghĩa thật ("Khách vãng lai"/"Đã định danh"), không cố map sang khái niệm Lead/User của Intercom |
| Segment mặc định (All/Active/New) hiện sẵn khi vào app | Backend không tự seed. Nếu muốn có ngay, đây là việc gọi `POST /segments` (2-3 lần, rule `NOW-30d`/`NOW-1d` đã test ở Giai đoạn 3) — làm ở tầng **dữ liệu/onboarding**, không phải hardcode UI giả lập segment không tồn tại |
| Nút "New message" cạnh bảng contact | Không có backend tương ứng trong `contact-service` (thuộc `conversation-service`) — bỏ khỏi phạm vi lần này |
| Company: People count, Monthly spend | Không có sẵn (People count là aggregate chưa xây; Monthly spend là custom attribute nếu tenant tự tạo) — không hiển thị cột "People" cứng, chỉ hiện nếu tenant tự thêm attribute tương ứng |

Nguyên tắc chung khi code: **mọi màn hình lấy danh sách field/lựa chọn từ API trước, ảnh chỉ dùng để
quyết định bố cục (bảng ở đâu, filter ở đâu, nút nằm chỗ nào) chứ không quyết định nội dung field.**

## 3. Thứ tự thực thi hợp nhất (gap-fix + plan cũ → 1 danh sách duy nhất)

Nguyên tắc sắp xếp: (a) hạ tầng/rủi ro kỹ thuật trước, (b) sửa hỏng trước khi thêm mới, (c) nền tảng
dùng chung (API client, field registry) trước tính năng cụ thể, (d) tính năng đơn giản/không phụ
thuộc trước để có dữ liệu thật phục vụ test các tính năng phức tạp hơn, (e) tính năng tổng hợp nhiều
phần (Bulk, Import) làm sau cùng vì chúng dùng lại mọi thứ ở trên.

1. **Dựng cô lập antd + spike xác nhận** (mục 1.1: layer CSS + route-group riêng bọc
   `AntdRegistry`/`ConfigProvider` + thử 1 Button/Table rồi kiểm tra trang khác không đổi) — chặn
   mọi việc sau nếu vỡ, và đây cũng chính là hạ tầng route-group sẽ chứa toàn bộ trang ở bước 5-9.
2. **Hợp nhất nguồn `activeTenantId`** (gap mục 2) — sửa 1 chỗ, ảnh hưởng toàn bộ request sau này;
   làm trước để không debug nhầm "API sai" trong khi thực ra là tenant lệch.
3. **Viết lại `contact.service.ts` khớp đúng backend hiện tại** + thêm `company.service.ts`,
   `segment.service.ts`, `tag.service.ts`, `attribute-definition.service.ts` — gộp luôn việc sửa
   field `company` hỏng (gap mục 3) vào bước này vì cùng 1 file, tách ra 2 bước sẽ sửa 2 lần.
4. **`/settings/tags` + `/settings/attributes`** (CRUD đơn giản, dùng `Table`/`Form`/`Modal` antd,
   đặt trong route-group đã cô lập ở bước 1) — làm sớm dù là "phụ", vì từ đây UI có **dữ liệu tag/
   attribute thật** để test mọi màn hình sau mà không phải gọi Postman tay.
5. **Sửa `ContactTable`/`ContactDetailPanel`/`ContactEditModal` hiện có**: thay bảng/panel tự viết
   bằng antd `Table`/`Drawer`, vá cột Company, thêm tab Attributes (input theo `dataType`, dữ liệu
   thật từ bước 4) + tab Tags. Đây là lúc kiến trúc "Contacts core" hoàn thiện.
6. **`SegmentRuleBuilder` + sidebar segment thật + tích hợp filter vào trang Contacts** — phần nặng
   nhất, làm sau khi field registry (từ bước 4-5) và tag service đã có dữ liệu thật để test rule
   loại ATTRIBUTE/TAG.
7. **`/companies`** — copy lại cấu trúc bước 5-6 cho Company, nhanh hơn nhiều vì pattern đã chứng
   minh đúng ở Contacts.
8. **Bulk action toolbar + Import wizard** — làm cuối vì dùng lại tất cả: `rowSelection` (bước 5),
   segment (bước 6) cho "target theo segment", tag service (bước 4) cho gán tag hàng loạt.

## 4. Việc KHÔNG làm (giữ nguyên từ 2 tài liệu trước, nhắc lại cho rõ)

- Không thêm route `/contacts/[id]` — giữ pattern Drawer.
- Không giả lập segment "hidden theo user", không giả lập People count công ty.
- Không đổi `toast.tsx`/`confirm-modal.tsx` hiện có sang antd — chỉ dùng antd cho bề mặt mới
  (contacts/companies/segments/settings mới), tránh đổi thứ đang chạy tốt ở phần khác của app.
