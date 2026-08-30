# Đối chiếu kế hoạch Frontend với code hiện tại

> Đọc `frontend/web/src/features/dashboard/contacts/` (toàn bộ) + `services/contact.service.ts` +
> `services/api.ts`, đối chiếu với
> [`frontend-contacts-build-plan.md`](./frontend-contacts-build-plan.md). Mục tiêu: trả lời 3 câu
> hỏi còn bỏ ngỏ ở mục 7 của plan đó, và chỉnh lại những chỗ plan đã giả định sai. **Chỉ phân tích,
> chưa sửa code.**

## 1. Trả lời 3 câu hỏi bỏ ngỏ

### 1.1. Stack UI
Next.js 16 (App Router) + React 19 + Tailwind 4 + Zustand + axios + `lucide-react`. **Không có**
component library (không shadcn/ui, không Radix, không MUI) — toàn bộ UI tự viết tay bằng Tailwind
utility class. UI kit dùng chung hiện chỉ có 2 thứ: `components/ui/toast.tsx`,
`components/ui/confirm-modal.tsx` — mọi dropdown/modal/badge khác đều viết riêng lẻ trong từng
component (`FilterDropdown` tự định nghĩa trong `contact-filters.tsx`, modal tự viết trong
`contact-edit-modal.tsx`...). → `SegmentRuleBuilder` và `ColumnPicker` (2 thành phần khó nhất trong
plan) **sẽ phải tự xây từ đầu**, không có sẵn primitive nào (tree view, multi-level dropdown) để tái
dùng.

Theme: nền tối (`#090a0d`/`#0e0f15`/`#12131a`), accent màu cam (`orange-500`), bo góc lớn
(`rounded-xl`/`rounded-2xl`), rất khác tông sáng/trung tính của Intercom trong ảnh gốc — khi xây UI
mới cần bám theme cam-tối này, không copy màu từ ảnh Intercom.

### 1.2. Nguồn `activeTenantId`
Có **2 nguồn khác nhau, không đồng bộ chắc chắn** — đây là phát hiện quan trọng nhất, xem mục 2.

### 1.3. Responsive/mobile
Không thấy breakpoint responsive nào trong các file đã đọc (`w-56 shrink-0`, `max-w-[440px]` cố
định) — xác nhận đúng giả định trong plan: **chỉ cần desktop**, không cần thiết kế mobile.

## 2. Phát hiện quan trọng: 2 nguồn tenant không đồng bộ (rủi ro bảo mật, không chỉ UX)

`services/api.ts` — interceptor tự đính `X-Tenant-Id` cho **mọi** request:
```ts
const tenantId = useAuthStore.getState().user?.lastActiveTenantId;
if (tenantId) config.headers["X-Tenant-Id"] = tenantId;
```

`contacts-page.tsx` — tự giữ **1 state tenant riêng**, ưu tiên khác:
```ts
localStorage.getItem("activeWorkspaceId") || lastActiveTenantId
```
rồi gửi giá trị này qua **query param** `?tenantId=` cho `GET /contacts` (endpoint duy nhất trong
`contactService` hiện tại dùng query param thay vì header — đúng như gap đã ghi nhận từ lúc phân
tích `ContactController` ở đầu dự án).

**Vấn đề**: nếu người dùng đổi workspace (bắn event `workspace-changed`, cập nhật
`activeWorkspaceId` trong `localStorage`) nhưng `useAuthStore`'s `lastActiveTenantId` chưa kịp cập
nhật theo (2 cơ chế lưu trạng thái độc lập, không có gì đảm bảo đồng bộ), thì:
- Gateway (`AuthorizationFilter`) xác thực quyền thành viên dựa trên **header** (tenant cũ).
- `contact-service.listContacts` lọc dữ liệu dựa trên **query param** (tenant mới).
- `ContactController.listContacts` **không tự kiểm tra lại** người gọi có phải thành viên của
  `tenantId` trong query param hay không — nó tin tưởng hoàn toàn giá trị đó.

→ Về lý thuyết, lệch pha giữa 2 nguồn này có thể khiến gateway duyệt quyền theo tenant A trong khi
dữ liệu trả về thực tế là của tenant B. Đây là lỗ hổng **đã tồn tại từ trước** (không phải do 4 giai
đoạn backend vừa làm gây ra), nhưng **toàn bộ endpoint mới ở Phase 1-4** (`attributes`, `tags`,
`company`, `bulk/*`, `import/*`, `segments`) đều chỉ dùng `X-Tenant-Id` header (qua `apiClient`,
không nhận tenant qua query/body) — nghĩa là **chúng sẽ nhất quán với `lastActiveTenantId`, không
phải `activeWorkspaceId`**. Nếu FE mới viết thêm mà không hợp nhất 2 nguồn này trước, danh sách
contact hiển thị (theo `activeWorkspaceId`) và dữ liệu tag/attribute/segment tải cho đúng contact đó
(theo `lastActiveTenantId`) có thể **thuộc 2 tenant khác nhau** trong đúng 1 lần workspace vừa đổi.
→ Cần hợp nhất về **1 nguồn tenant duy nhất** trước khi viết bất kỳ tính năng mới nào — việc này nên
làm sớm, không phải chờ tới lúc code Segment/Import.

## 3. Phát hiện: FE đang tham chiếu field mà backend đã đổi tên (Phase 2) — hỏng âm thầm

```ts
// contact.service.ts
export interface ContactResponse {
  ...
  company?: string;   // <-- backend KHONG con field nay tu Phase 2 (doi thanh companyId/companyName)
}
export interface UpdateContactRequest {
  ...
  company?: string;   // <-- backend KHONG con nhan field nay tu Phase 2 (dung PUT /{id}/company)
}
```
`contact-table.tsx` đọc `contact.company` để hiển thị cột Company; `contact-edit-modal.tsx` cho sửa
`company` trong form Edit rồi POST qua `updateContact`. Cả 2 chỗ này **đã ngừng hoạt động đúng** kể
từ khi Giai đoạn 2 đổi backend — cột Company trên bảng giờ luôn rỗng, và sửa Company qua modal Edit
không còn tác dụng (backend im lặng bỏ qua field lạ trong JSON, không báo lỗi). Đây không phải giả
định trong plan — là **regression cụ thể đã xảy ra**, cần liệt kê là việc phải sửa đầu tiên khi bắt
tay code, không phải tính năng mới.

Tương tự, `ContactStatus` phía FE (`"ACTIVE" | "MERGED" | "BLOCKED"`) thiếu `ARCHIVED` (Phase 4) —
`contact-filters.tsx` không có lựa chọn lọc theo Archived, và nếu 1 contact bị archive qua bulk
action, `ContactStatusBadge` (chưa đọc file này) nhiều khả năng không có style cho case này.

## 4. Kiến trúc trang: plan đề xuất route, thực tế là slide-over panel

Plan cũ đề xuất `/contacts/[id]` là 1 route riêng. Thực tế `ContactDetailPanel` là **panel trượt từ
phải (max-w-440px), quản lý bằng state `selectedContactId` trong `contacts-page.tsx`**, không phải
Next.js route/`app/dashboard/contacts/[id]` (route đó không tồn tại — `find` xác nhận
`app/dashboard/contacts` không có sub-folder `[id]`). Panel có sẵn 2 tab (`channels`/`notes`) theo
kiểu tab-trong-panel, không phải sub-route.

**Điều chỉnh so với plan cũ**: giữ đúng pattern hiện có (mở rộng `ContactDetailPanel` thêm tab
`Attributes`, `Tags`, đổi phần hiển thị Company tĩnh thành ô chọn company thật) thay vì tạo route
`/contacts/[id]` mới — nhất quán với cách app đang tổ chức, và tránh phải điều hướng lại toàn bộ
logic chọn contact hiện có (`selectedContactId`, `onSwitchContact` đã dùng cho luồng merge-khi-
identify). `/companies` (trang mới hoàn toàn, chưa tồn tại) vẫn có thể theo đúng pattern này —
1 trang list + panel chi tiết, không cần route con.

`/contacts/import` (wizard) là ngoại lệ hợp lý duy nhất nên vẫn là **route/modal riêng** (không nhét
vào panel 440px) — nội dung bảng review nhiều dòng cần không gian rộng hơn nhiều so với panel hiện
có.

## 5. Bảng đối chiếu: giữ nguyên / phải sửa / xây mới

| Phần | Hiện trạng | Việc cần làm |
|---|---|---|
| `contact.service.ts` | Thiếu hầu hết field mới (`companyId/Name`, `customAttributes`, `channels`, `tags`, `emailSubscribed`); thiếu toàn bộ method cho attributes/tags/company-link/bulk/import | Viết lại gần như toàn bộ interface `ContactResponse`, xoá field `company` cũ, thêm method mới |
| `contact-table.tsx` | Cột cứng 6 cột, đọc `contact.company` (hỏng) | Sửa cột Company (`companyName`), sau đó mới tính đến `ColumnPicker` động |
| `contact-filters.tsx` | 2 dropdown tĩnh (status/type), không có "Add filter"/segment | Thêm `ARCHIVED` vào status option trước; `SegmentRuleBuilder`/sidebar segment là việc lớn riêng |
| `contact-detail-panel.tsx` | Tab channels/notes, hiển thị Company dạng text tĩnh (hỏng) | Sửa hiển thị Company (dùng `companyId/companyName` + picker thật qua `PUT .../company`), thêm tab Attributes/Tags |
| `contact-edit-modal.tsx` | Form sửa gồm cả field `company` (không còn tác dụng) | Bỏ field `company` khỏi form này (đã có endpoint riêng cho company) |
| `identify-contact-modal.tsx`, luồng merge-khi-identify | Hoạt động đúng, không đụng gì ở backend | Giữ nguyên, không cần sửa |
| Sidebar segment (`People` > `All contacts`) | Tĩnh, chỉ 1 mục | Cần thay bằng danh sách segment thật (`GET /segments`) — việc lớn |
| Tag UI | Không có gì | Xây mới hoàn toàn |
| Bulk action / chọn nhiều dòng | Không có gì (table không có checkbox) | Xây mới hoàn toàn |
| Import CSV | Không có gì | Xây mới hoàn toàn, dạng route/modal riêng (mục 4) |
| `/companies` | Không tồn tại | Xây mới hoàn toàn, copy cấu trúc `/contacts` sau khi đã sửa xong phần trên |
| `/settings/attributes`, `/settings/tags` | Không tồn tại, nhưng `settings/components/{channels,inbox,teammates}` đã có sẵn pattern con-feature-theo-module tương tự | Thêm 2 module mới theo đúng pattern đang có ở `settings` |

## 6. Cập nhật lộ trình (thay cho mục 6 của plan cũ)

1. **Vá lỗi tương thích trước tiên** (mục 3): sửa `ContactResponse`/`UpdateContactRequest` khớp lại
   backend thật, bỏ field `company` khỏi edit modal, thêm hiển thị `companyName` đúng chỗ cũ đang
   hỏng. Không phải tính năng mới — là điều kiện để mọi thứ sau không xây trên nền sai.
2. **Hợp nhất nguồn tenant** (mục 2) — quyết định dùng 1 nguồn duy nhất cho toàn bộ app trước khi
   thêm bất kỳ service mới nào cần `X-Tenant-Id`.
3. Từ đây theo đúng thứ tự đã đề xuất trong plan gốc (API client layer mới → Contacts core mở rộng →
   Segment → Companies → Import/Bulk → Settings), chỉ khác ở chỗ "Contacts core" giờ là **sửa/mở
   rộng** component có sẵn, không phải viết mới từ đầu.

## 7. Việc plan cũ đã đúng, không cần đổi

- Field/attribute registry phải động theo tenant (mục 3.1 plan cũ) — vẫn đúng, không có gì trong
  code hiện tại mâu thuẫn với quyết định này.
- `SegmentRuleBuilder` là phần khó nhất, phải tự thiết kế — càng đúng hơn sau khi xác nhận không có
  UI primitive nào sẵn để tái dùng.
- Luồng Import 2 bước preview/commit — không có gì trong code hiện tại xung đột, vẫn nên làm route/
  modal riêng như đã chỉnh ở mục 4.
