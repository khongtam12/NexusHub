# Kế hoạch hoàn thiện giao diện Help Center (v0.1)

Tài liệu này nối tiếp `knowledge-helpcenter-admin-plan-v0.1.md` (P1–P7 đã xong,
đã test tay không lỗi). Đánh số quyết định tiếp tục từ **D18** và giai đoạn tiếp
tục từ **P8** để không đụng số cũ.

Phạm vi: chỉnh lại **bố cục** trang Help Center công khai và trang quản trị theo
3 ảnh mẫu người dùng cung cấp, bỏ phần tuỳ biến logo/màu, và bổ sung thông tin
"ai đưa bài lên Help Center, lúc nào". **Không copy màu trong ảnh** — chỉ copy
bố cục.

---

## 1. Năm yêu cầu gốc

| # | Yêu cầu (nguyên văn rút gọn) | Xử lý ở |
|---|---|---|
| R1 | Bỏ logo và phần màu | D18, P8, P13 |
| R2 | Help Center nằm ngoài giao diện chính -> bỏ header/footer NexusHub | D19, P10 |
| R3 | Trang admin: categories phải có icon/hiệu ứng khi hover cho biết click được | D28, P13 |
| R4 | So khớp 3 ảnh với code hiện tại rồi sửa bố cục | §3, P10–P12 |
| R5 | Muốn biết ai đã "Show on Help Center" và lúc nào; chỉnh lại breadcrumb | D22–D25, P8, P9, P12, P13 |

---

## 2. Hiện trạng đã kiểm chứng

Đọc trực tiếp từ code, không suy đoán.

| File | Hiện trạng |
|---|---|
| `frontend/web/src/app/help/[tenantId]/page.tsx` | Bọc `MarketingHeader` + `MarketingFooter` quanh trang public |
| `frontend/web/src/app/help/[tenantId]/[contentId]/page.tsx` | Bọc `MarketingHeader` + `MarketingFooter` |
| `components/shell/marketing-shell.tsx` | Header có nav Product/Solutions/Pricing + nút Login/Register/View dashboard/Start trial; footer 3 cột về NexusHub |
| `features/help-center/help-center-list-page.tsx` | 1 cột `max-w-3xl`: logo -> siteName (tô `primaryColor`) -> tagline -> `Input.Search` -> danh sách bài phẳng nhóm theo tiêu đề category chữ hoa nhỏ |
| `features/help-center/help-center-detail-page.tsx` | Link "Back to help center" + 1 dòng tên category viết hoa + tiêu đề + "Last updated" + body markdown |
| `features/dashboard/knowledge/help-center-settings-page.tsx` | Form 4 field (Site name, Tagline, Logo URL, Primary color) + danh sách Categories dạng `<button>` phẳng, không có dấu hiệu click được |
| `services/knowledge-public.service.ts` | 4 hàm public: `listContents`, `getContent`, `getSettings`, `listCategories` |
| `dto/response/PublicContentResponse.java` | `id, folderId, title, body, locale, translationGroupId, publishedAt` — cố ý không có `authorId` |
| `dto/response/HelpCenterCategoryResponse.java` | `folderId, name, articleCount` |
| `model/KnowledgeContent.java` | Có `authorId`, `ownerId`, `updatedAt`, `publishedAt`, `helpcenterEnabled`. **Không có** trường nào ghi ai bật `helpcenterEnabled` và lúc nào |
| `model/KnowledgeFolder.java` | Có `createdBy`, `sortOrder`, `name`. **Không có** `description` |
| `service/KnowledgeContentService.java:241–250` | Điểm duy nhất set `helpcenterEnabled` — bulk cũng đi qua đây (`KnowledgeContentBulkService.java:68`) |
| `KnowledgeServiceApplication.java` | Đã có `@EnableFeignClients`; đã có sẵn 2 Feign client (`TaxonomyServiceClient`, `StorageServiceClient`) |
| `conversation-service/client/MembershipClient.java` | Khuôn mẫu có sẵn: `GET /api/v1/member/tenant/{tenantId}` trả `TeammateClientResponse{userId, name, email, avatarUrl}` |
| `frontend/web/src/lib/datetime.ts` | Có `serverTime()`/`formatServerTime()`, **chưa** nạp plugin `relativeTime` |

---

## 3. Đối chiếu 3 ảnh mẫu với code hiện tại

### 3.1 Ảnh 1 — trang chủ Help Center

| Thành phần trong ảnh | Code hiện tại | Kết luận |
|---|---|---|
| Dải hero màu đặc phủ hết chiều ngang | Không có (nền trắng, cột hẹp) | **Thêm mới** |
| Tên site nhỏ ở góc trên trái hero | Có `siteName` nhưng là tiêu đề lớn giữa cột | **Đổi vị trí** |
| Tiêu đề lớn giữa hero ("Advice and answers from the … Team") | `tagline` đang là dòng phụ nhỏ | **Đổi vai trò**: tagline thành tiêu đề lớn trong hero |
| Ô tìm kiếm to, bo tròn, giữa hero | `Input.Search` mặc định của antd, nằm trong luồng nội dung | **Chuyển vào hero, đổi kiểu** |
| Thẻ category: icon thư mục + tên + mô tả + avatar + "By X • N article" | Chỉ có tiêu đề chữ hoa nhỏ rồi liệt kê thẳng bài viết | **Viết lại thành thẻ category** |
| Header/footer NexusHub | Đang có | **Bỏ** (R2) |
| Footer chỉ hiện tên site ở giữa | Không có | **Thêm mới** |
| Logo khách hàng | Có `logoUrl` | **Bỏ** (R1) |

Điểm quan trọng: ảnh 1 **không liệt kê bài viết**, chỉ liệt kê category. Đây là
khác biệt lớn nhất so với hiện tại (đang liệt kê toàn bộ bài viết theo nhóm).

### 3.2 Ảnh 2 — trang một category

| Thành phần trong ảnh | Code hiện tại | Kết luận |
|---|---|---|
| Toàn bộ trang | **Không tồn tại** | **Route mới** |
| Breadcrumb "All Collections > General" | Không có | **Thêm mới** |
| Icon thư mục + tên category cỡ lớn + mô tả | Không có | **Thêm mới** (mô tả: xem D26) |
| Avatar + "By X • N article" | Không có | **Thêm mới** |
| Danh sách bài: 1 hàng viền, tiêu đề bên trái, mũi tên bên phải | Danh sách có tiêu đề + đoạn trích, phân cách bằng đường kẻ | **Đổi kiểu**, bỏ đoạn trích |

### 3.3 Ảnh 3 — trang bài viết

| Thành phần trong ảnh | Code hiện tại | Kết luận |
|---|---|---|
| Hero + ô tìm kiếm (giống ảnh 2) | Không có | **Thêm mới** |
| Breadcrumb 3 cấp "All Collections > General > Tiêu đề" | 1 dòng tên category chữ hoa + link "Back to help center" | **Viết lại** (R5) |
| Tiêu đề lớn + dòng mô tả phụ | Có tiêu đề, không có dòng mô tả | Xem D27 |
| Avatar + "Written by X" + "Updated in the last 15 minutes" | Chỉ có "Last updated <ngày>" | **Thêm tên người + thời gian tương đối** (R5) |
| Nội dung markdown | Đã có, giữ nguyên | Giữ |

---

## 4. Quyết định thiết kế

### Nhóm A — bỏ logo và màu (R1)

- **D18.** Bỏ `logoUrl` và `primaryColor` khỏi: form admin, `HelpCenterSettingsResponse`,
  `PublicHelpCenterSettingsResponse`, `UpdateHelpCenterSettingsRequest`, và
  `PublicHelpCenterSettings` phía frontend.
- **D19.** **Không xoá cột DB** `logo_url` / `primary_color`. Lý do: `primary_color`
  đang `nullable = false`; nếu bỏ trường khỏi entity thì bản ghi mới sẽ vi phạm
  NOT NULL, còn `ddl-auto=update` thì không bao giờ tự xoá cột. Giữ nguyên 2
  trường trong `HelpCenterSettings.java` (vẫn nhận giá trị mặc định lúc tạo),
  chỉ cắt đường ra API. Việc xoá cột (nếu muốn) là một migration SQL tay riêng,
  ngoài phạm vi.
- **D20.** Màu dải hero là **hằng số trong code** (một token duy nhất trong
  `help-center-shell.tsx`), không phải cấu hình theo tenant. Người dùng đã nói
  rõ không cần copy màu trong ảnh, chỉ copy bố cục.
- **D21.** Sau khi bỏ 2 field, thẻ "Appearance" của trang admin chỉ còn Site name
  + Tagline. Đổi nhãn mô tả của Tagline thành thứ phản ánh đúng vai trò mới:
  nó là **dòng tiêu đề lớn hiển thị trong hero**, không còn là chú thích nhỏ.

### Nhóm B — bỏ vỏ NexusHub (R2)

- **D22.** Tạo `app/help/[tenantId]/layout.tsx` **không** bọc `MarketingHeader`/
  `MarketingFooter`; chỉ đặt nền và `min-h-screen`. Hai file `page.tsx` hiện tại
  bỏ hẳn import từ `marketing-shell`. Không sửa `marketing-shell.tsx` (trang chủ
  `app/page.tsx` vẫn dùng).
- **D23.** Hero + footer của Help Center do một component dùng chung
  `features/help-center/help-center-shell.tsx` vẽ, dùng lại ở cả 3 trang. Lý do
  không đặt vào `layout.tsx`: layout là server component, còn hero cần
  `siteName`/`tagline` lấy bằng fetch client-side (route public không có
  session, đang gọi bằng axios trần theo đúng `knowledge-public.service.ts`).

### Nhóm C — thông tin người và thời gian (R5)

- **D24.** Thêm 2 cột nullable vào `knowledge_contents`: `helpcenter_enabled_by`
  (id người dùng) và `helpcenter_enabled_at`. Cột nullable thì `ddl-auto=update`
  thêm được an toàn — đúng tiền lệ đã dùng trong dự án.
- **D25.** Đóng dấu tại **một chỗ duy nhất**: `KnowledgeContentService.updateContent()`
  ở đoạn xử lý `helpcenterEnabled` (dòng 241–250). Bulk đã đi qua đúng hàm này
  nên không cần sửa `KnowledgeContentBulkService`. Quy tắc:
  - chuyển `false -> true`: ghi `by = userId`, `at = now`;
  - chuyển `true -> false`: xoá cả hai về null (trường mang nghĩa "ai đang cho
    hiển thị", không phải nhật ký lịch sử — muốn lịch sử thì đã có bảng version);
  - gửi `true` khi đang `true`: **không ghi đè**, giữ nguyên người/lúc đầu tiên.
- **D26.** Phân vai rõ hai thông tin, tránh nhầm:
  - **Trang public** hiển thị `Written by <tác giả bài viết>` (từ `authorId`) —
    đúng ngữ nghĩa "ai viết", giống ảnh 3.
  - **Trang admin** hiển thị `Shown on Help Center by <người bật> · <thời điểm>`
    (từ 2 cột mới ở D24) — đúng câu hỏi người dùng đặt ra.
- **D27.** Tên người trên trang public phải do **backend** quy đổi, không phải
  frontend: trang public không đăng nhập nên không gọi được
  `membershipService.getTeammates()` (hook `use-teammate-names.ts` chỉ dùng được
  trong dashboard). Thêm `MembershipClient` (Feign) vào knowledge-service theo
  đúng khuôn `TaxonomyServiceClient` đã có.
- **D28.** Ràng buộc bảo mật cho việc quy đổi tên ở route public — bắt buộc:
  - chỉ trả `name` và `avatarUrl`; **không bao giờ** trả `userId`, `email`,
    `agentId` ra API public;
  - chỉ quy đổi cho những id **thực sự xuất hiện** trên bài đã publish + bật
    Help Center (hoặc trên folder đang hiện công khai); không trả danh bạ tenant;
  - có **cache trong bộ nhớ theo tenant, TTL ngắn** (đề xuất 5 phút) để một
    endpoint không xác thực không thể biến thành đòn bẩy gọi dồn membership-service;
  - **fail-soft**: membership-service lỗi/timeout thì bỏ dòng byline, tuyệt đối
    không làm hỏng cả trang Help Center.
- **D29.** Thời gian hiển thị dạng tương đối ("Updated 15 minutes ago") lấy từ
  `updatedAt` của content (thêm vào DTO public), không phải `publishedAt` — ảnh
  3 ghi "Updated", và `publishedAt` không đổi khi sửa bài.

### Nhóm D — bố cục và điều hướng (R3, R4)

- **D30.** Route mới cho trang category: `/help/[tenantId]/collections/[collectionId]`.
  `collectionId` là `folderId`, riêng nhóm ảo dùng chuỗi cố định `uncategorized`.
  Giữ nguyên đường dẫn bài viết `/help/[tenantId]/[contentId]` để không vỡ link
  đã chia sẻ và không phải sửa `bulk-action-toolbar.tsx:182`.
- **D31.** Trang chủ public **chỉ liệt kê category** (giống ảnh 1), không liệt kê
  bài viết nữa — trừ khi đang tìm kiếm thì hiện thẳng kết quả bài viết. Ngoại lệ
  an toàn: nếu endpoint categories lỗi (đang có cơ chế rơi về "chế độ phẳng"),
  vẫn liệt kê bài viết phẳng để **không bao giờ giấu mất nội dung** — giữ nguyên
  nguyên tắc đã ghi ở P6 của kế hoạch trước.
- **D32.** Breadcrumb dùng chung một component, gốc luôn là **"All Collections"**
  trỏ về `/help/{tenantId}`. Trang category: 2 cấp. Trang bài viết: 3 cấp, cấp
  cuối là tiêu đề bài (không phải link, cắt bớt nếu dài). Nếu không tra được
  category của bài (folder đã xoá / bài không có folder), rút còn 2 cấp
  "All Collections > Tiêu đề" — **không đoán tên** (giữ nguyên tinh thần D17 cũ).
- **D33.** Ô tìm kiếm xuất hiện trong hero ở cả 3 trang. Ở trang chủ nó lọc tại
  chỗ; ở trang category và trang bài viết, gõ rồi Enter sẽ điều hướng về
  `/help/{tenantId}?q=…`. Trang chủ đọc `q` từ query string làm giá trị khởi tạo.
  Phạm vi tìm kiếm giữ nguyên như hiện tại: **lọc theo tiêu đề, phía client**.
- **D34.** **Không thêm** cột `description` cho `knowledge_folders` ở lần này.
  Dòng mô tả trong ảnh 1/ảnh 2 sẽ bỏ trống; thẻ category hiển thị tên + byline +
  số bài là đủ. Lý do: thêm mô tả kéo theo sửa entity, DTO, form tạo/đổi tên
  folder trong cây thư mục — lệch khỏi yêu cầu "chỉnh giao diện". Ghi lại đây
  như một việc nối tiếp nếu sau này muốn.
- **D35.** Dòng mô tả phụ dưới tiêu đề bài viết (ảnh 3) cũng bỏ — `KnowledgeContent`
  không có trường excerpt/subtitle, và trích tự động từ body sẽ ra chuỗi vô nghĩa
  với bài ngắn.
- **D36.** Bỏ `body` khỏi response của `GET /public/{tenantId}/contents` (danh
  sách). Sau khi thiết kế lại, cả trang chủ lẫn trang category **đều không hiện
  đoạn trích** nữa, nên đang tải toàn văn mọi bài chỉ để vứt đi. `body` vẫn giữ ở
  endpoint chi tiết. Hàm `snippet()` trong `help-center-list-page.tsx` bị xoá theo.
- **D37.** Hiệu ứng hover cho danh sách Categories ở trang admin (R3): nền sáng
  nhẹ khi hover, con trỏ `pointer`, và một icon mũi tên phải hiện ra khi hover.
  Kèm `focus-visible` ring để dùng được bằng bàn phím (hiện đang là `<button>`
  nên đã đúng thẻ, chỉ thiếu tín hiệu thị giác).
- **D38.** Trang admin bổ sung khối **"Live articles"** (chỉ đọc): tiêu đề bài,
  category, người bật, thời điểm bật. Đây chính là chỗ trả lời câu hỏi "ai đã
  show on Help Center và lúc nào". **Không cần endpoint mới** — dùng lại
  `GET /knowledge/contents?helpcenterEnabled=true&status=PUBLISHED&type=PUBLIC_ARTICLE`
  đã có; chỉ cần 2 trường mới của D24 xuất hiện trong `ContentSummaryResponse`.
  Quyết định này cố ý nới D9 cũ ("không vẽ lại bảng bài viết ở trang admin"):
  vẫn không phải bảng quản lý (không sửa/xoá/phân trang), chỉ là danh sách đọc.

---

## 5. Kiến trúc thay đổi

### 5.1 Cơ sở dữ liệu

| Bảng | Cột | Kiểu | Ghi chú |
|---|---|---|---|
| `knowledge_contents` | `helpcenter_enabled_by` | varchar, null | Mới. `ddl-auto=update` thêm được |
| `knowledge_contents` | `helpcenter_enabled_at` | timestamp, null | Mới |
| `help_center_settings` | `logo_url`, `primary_color` | giữ nguyên | Không xoá (D19), chỉ ngừng lộ ra API |

Bản ghi cũ đã bật Help Center trước thay đổi này sẽ có 2 cột mới = null. Giao
diện phải hiển thị "—" cho các bài đó, **không được** vì thế mà ẩn bài đi.

### 5.2 Hợp đồng API sau thay đổi

| Method | Path | Thay đổi |
|---|---|---|
| GET | `/api/v1/knowledge/helpcenter/settings` | Bỏ `logoUrl`, `primaryColor` |
| PUT | `/api/v1/knowledge/helpcenter/settings` | Bỏ `logoUrl`, `primaryColor` khỏi request (client cũ gửi thừa vẫn không lỗi — Spring Boot mặc định bỏ qua field lạ) |
| GET | `/api/v1/knowledge/public/{tenantId}/settings` | Bỏ `logoUrl`, `primaryColor` |
| GET | `/api/v1/knowledge/public/{tenantId}/categories` | Thêm `ownerName`, `ownerAvatarUrl` (quy đổi từ `folder.createdBy`; null với nhóm Uncategorized) |
| GET | `/api/v1/knowledge/public/{tenantId}/contents` | Bỏ `body`; thêm `authorName`, `authorAvatarUrl`, `updatedAt` |
| GET | `/api/v1/knowledge/public/{tenantId}/contents/{id}` | Giữ `body`; thêm `authorName`, `authorAvatarUrl`, `updatedAt` |
| GET | `/api/v1/knowledge/contents` (admin, đã có) | `ContentSummaryResponse` thêm `helpcenterEnabledBy`, `helpcenterEnabledAt` |
| GET | `/api/v1/knowledge/contents/{id}` (admin, đã có) | `ContentResponse` thêm 2 trường trên |

Không thêm endpoint public mới nào. Trang category lấy dữ liệu bằng cách gọi
`categories` (tìm đúng 1 mục) + `contents` (lọc theo `folderId` phía client) —
đủ ở quy mô hiện tại và tránh nở thêm bề mặt API công khai.

### 5.3 Route frontend

| Route | Trạng thái |
|---|---|
| `/help/[tenantId]` | Có — viết lại (hero + lưới category) |
| `/help/[tenantId]/collections/[collectionId]` | **Mới** |
| `/help/[tenantId]/[contentId]` | Có — viết lại phần đầu trang (breadcrumb + byline) |
| `/help/[tenantId]/layout.tsx` | **Mới** (thay chỗ của Marketing header/footer) |
| `/dashboard/knowledge/help-center` | Có — bỏ 2 field, thêm hover, thêm Live articles |

---

## 6. Bug đã phát hiện khi đọc code (sửa luôn trong kế hoạch này)

| # | Vị trí | Mô tả |
|---|---|---|
| B1 | `help-center-detail-page.tsx:78` | Gọi thẳng `dayjs(content.publishedAt)`. `lib/datetime.ts` ghi rõ mọi timestamp do server sinh phải đi qua `serverTime()`, nếu không sẽ **lệch đúng 7 giờ** với người xem ở ICT. Đây là bug hiển thị đang tồn tại trên trang public |
| B2 | `help-center-settings-page.tsx:200` | `new Date(settings.updatedAt).toLocaleString()` — cùng lỗi múi giờ như B1, ở dòng "Last updated" của trang admin |
| B3 | `lib/datetime.ts` | Chưa nạp plugin `relativeTime` của dayjs. Cần bổ sung một hàm dạng `fromNowServer()` (đi qua `serverTime()` rồi mới `.fromNow()`) để làm "Updated 15 minutes ago" ở ảnh 3 — không được tự gọi `dayjs(x).fromNow()` vì sẽ tái phạm B1 |

---

## 7. Các giai đoạn

Mỗi giai đoạn có nghiệm thu tự động chạy được ngay; phần nào bắt buộc nhìn bằng
mắt thì hoãn tới **P14** đúng như thoả thuận từ kế hoạch trước.

Lưu ý công cụ: máy không có `mvn` trên host — test backend chạy qua image
`maven:3.9.6-eclipse-temurin-17` với `.m2` gắn volume, đúng cách đã làm ở P1–P6.

### P8 — Backend: cắt logo/màu, thêm dấu vết "ai bật Help Center"

**Mục tiêu.** Xong toàn bộ thay đổi backend không phụ thuộc membership-service.

**Việc.**
1. Bỏ `logoUrl`/`primaryColor` khỏi `UpdateHelpCenterSettingsRequest`,
   `HelpCenterSettingsResponse`, `PublicHelpCenterSettingsResponse`; xoá nhánh
   validate hex color và validate logo URL trong `HelpCenterSettingsService`.
   Giữ nguyên entity và hằng số `DEFAULT_PRIMARY_COLOR` (D19).
2. Thêm `helpcenterEnabledBy` / `helpcenterEnabledAt` vào `KnowledgeContent`.
3. Đóng dấu theo đúng 3 nhánh của D25 trong `updateContent()`.
4. Thêm 2 trường vào `ContentResponse` và `ContentSummaryResponse` (+ mapper).
5. Thêm `updatedAt` vào `PublicContentResponse`; bỏ `body` khỏi nhánh danh sách
   (D36) — cách gọn nhất là để hàm map danh sách trả DTO không set `body`, giữ
   `body` ở nhánh chi tiết.

**Bẫy cần tránh.**
- Không sửa `KnowledgeContentBulkService`: nó đã gọi `updateContent()`; sửa cả
  hai chỗ sẽ tạo hai nguồn sự thật.
- Không đổi `primary_color` thành nullable, không viết SQL xoá cột.
- Đừng để nhánh "gửi true khi đang true" ghi đè người bật đầu tiên.
- `body` là `nullable = false` ở entity chứ không phải ở DTO — bỏ khỏi DTO không
  ảnh hưởng DB, nhưng phải kiểm tra không còn chỗ nào ở FE đọc `body` từ danh sách.

**Nghiệm thu tự động.**
- Unit test mới cho `updateContent()`: bật lần đầu ghi đủ by/at; bật lại lần hai
  không đổi by/at; tắt thì cả hai về null.
- Test cũ `HelpCenterSettingsServiceTest` phải được sửa: 2 ca kiểm tra màu/logo
  không còn hợp lệ, thay bằng ca "request có siteName/tagline vẫn hoạt động".
- `mvn -o test` của knowledge-service xanh.

### P9 — Backend: quy đổi tên tác giả cho trang public

**Mục tiêu.** Trang public có `authorName` / `authorAvatarUrl` mà vẫn an toàn.

**Việc.**
1. Thêm `client/MembershipClient.java` (Feign) + DTO `TeammateClientResponse`
   nội bộ, theo đúng khuôn `TaxonomyServiceClient`.
2. Thêm `membership.service.base-url=${MEMBERSHIP_SERVICE_BASE_URL:http://localhost:8083}`
   vào `application.properties`, và biến môi trường tương ứng trong compose.
3. Thêm một lớp tra cứu (ví dụ `TeammateDirectory`) giữ cache theo tenant với
   TTL 5 phút, trả `Map<userId, {name, avatarUrl}>`, nuốt mọi exception và trả
   map rỗng khi lỗi (D28).
4. Gắn tên vào `PublicContentResponse` (từ `authorId`) và
   `HelpCenterCategoryResponse` (từ `folder.createdBy`).

**Bẫy cần tránh.**
- Tuyệt đối không đưa `userId`/`email` vào DTO public (D28).
- Không gọi membership-service trong vòng lặp từng bài — gọi một lần cho cả
  tenant rồi tra map.
- Cache phải có TTL và giới hạn theo tenant; không cache vĩnh viễn (đổi tên
  người dùng sẽ không bao giờ cập nhật).
- Không để `@FeignClient` mới làm hỏng context test: các test slice hiện có
  không nạp Feign, nhưng test nào nạp cả context thì cần mock bean.

**Nghiệm thu tự động.**
- Unit test: membership trả danh sách -> content có `authorName` đúng;
  membership ném exception -> `authorName` null nhưng danh sách bài **vẫn trả
  đủ** (fail-soft).
- Unit test khẳng định DTO public không chứa `authorId`/`email` (kiểm tra bằng
  serialize ra JSON rồi assert không có khoá đó — chốt chặn hồi quy cho D28).
- `mvn -o test` xanh.

### P10 — Frontend: vỏ Help Center (bỏ header/footer NexusHub)

**Mục tiêu.** Hết dấu vết giao diện nội bộ trên `/help/**`.

**Việc.**
1. Thêm `app/help/[tenantId]/layout.tsx`; xoá import `marketing-shell` khỏi 2
   file `page.tsx`.
2. Tạo `features/help-center/help-center-shell.tsx`: dải hero (tên site nhỏ góc
   trái, tagline làm tiêu đề lớn ở trang chủ, ô tìm kiếm bo tròn) + vùng nội
   dung nền trắng + footer một dòng ở giữa hiển thị tên site.
3. Shell nhận prop để bật/tắt tiêu đề lớn: chỉ trang chủ có (ảnh 1); trang
   category và trang bài viết chỉ có tên site + ô tìm kiếm (ảnh 2, 3).
4. Cập nhật `knowledge-public.service.ts` theo hợp đồng mới (bỏ 2 field settings,
   bỏ `body` khỏi kiểu danh sách, thêm `authorName`/`authorAvatarUrl`/`updatedAt`).

**Bẫy cần tránh.**
- Không sửa `marketing-shell.tsx` (trang chủ marketing vẫn dùng).
- Shell là client component nhưng vẫn render phía server ở lượt đầu — không đọc
  `window` trong thân render (đúng lỗi đã gặp và sửa ở P5).
- Ba trang cùng gọi `getSettings` sẽ thành 3 request; chấp nhận được, nhưng đừng
  để hero nháy khi chưa tải xong: dựng sẵn bằng giá trị mặc định.

**Nghiệm thu tự động.** `npx tsc --noEmit`, `npm run lint`, `npm run build` sạch.
`grep` xác nhận không còn `MarketingHeader` trong thư mục `app/help`.

### P11 — Frontend: trang chủ theo thẻ category + trang category mới

**Mục tiêu.** Ảnh 1 và ảnh 2 khớp về bố cục.

**Việc.**
1. Viết lại `help-center-list-page.tsx`: lưới thẻ category (icon thư mục, tên,
   byline "By X • N article(s)"), xoá `snippet()`, xoá logo/màu.
2. Giữ nguyên nhánh dự phòng: categories lỗi -> liệt kê bài phẳng (D31).
3. Nhánh tìm kiếm: có `q` thì hiện danh sách bài khớp thay cho lưới category.
4. Thêm `app/help/[tenantId]/collections/[collectionId]/page.tsx` và
   `features/help-center/help-center-collection-page.tsx`: breadcrumb 2 cấp,
   icon + tên category, byline, danh sách bài dạng hàng viền có mũi tên phải.
5. Thêm `features/help-center/help-center-breadcrumb.tsx` dùng chung.

**Bẫy cần tránh.**
- `collectionId = "uncategorized"` là chuỗi cố định, không phải UUID — hàm kiểm
  tra UUID hiện có sẽ loại nó nếu áp dụng máy móc.
- Va chạm route: `/help/{tenantId}/collections` (2 đoạn) vẫn khớp
  `[contentId]="collections"` và sẽ ra "Article not found". Không bao giờ link
  tới URL đó; chấp nhận hành vi này, không cần chặn thêm.
- Category id không tồn tại (folder vừa bị xoá) phải ra trạng thái rỗng lịch sự,
  không phải trang trắng hay lỗi JS.
- Số ít/số nhiều: "1 article" / "N articles" — logic này đã có sẵn ở trang admin,
  dùng lại cùng cách.

**Nghiệm thu tự động.** `tsc`, `lint`, `build` sạch.

### P12 — Frontend: trang bài viết (breadcrumb + byline)

**Mục tiêu.** Ảnh 3 khớp về bố cục; sửa B1/B3.

**Việc.**
1. Bổ sung `relativeTime` vào `lib/datetime.ts` + hàm `fromNowServer()` (B3).
2. Viết lại phần đầu `help-center-detail-page.tsx`: breadcrumb 3 cấp thay cho
   link "Back to help center" + nhãn category chữ hoa; khối byline gồm avatar
   tròn (ảnh nếu có, chữ cái đầu nếu không), "Written by X", "Updated <tương đối>".
3. Thay `dayjs(...)` bằng `serverTime()`/`fromNowServer()` (B1).
4. Không có `authorName` (fail-soft từ P9) thì ẩn cả dòng byline, vẫn giữ dòng
   "Updated".

**Bẫy cần tránh.**
- Breadcrumb rút còn 2 cấp khi không tra được category (D32) — không hiển thị
  ô trống hay chữ "undefined".
- Tiêu đề dài phải cắt bớt ở breadcrumb, không được đẩy vỡ hàng.
- `fromNow()` chạy phía client sẽ khác kết quả render phía server -> cảnh báo
  hydration. Tính chuỗi thời gian tương đối sau khi mount (giống cách xử lý
  `origin` ở trang admin).

**Nghiệm thu tự động.** `tsc`, `lint`, `build` sạch.

### P13 — Frontend: trang admin

**Mục tiêu.** R1, R3, R5 phía dashboard; sửa B2.

**Việc.**
1. Bỏ field Logo URL và Primary color khỏi form; xoá `HEX_COLOR_RE`,
   `isValidLogoUrl` và các nhánh validate liên quan; sửa lại `hasChanges`.
2. Sửa dòng "Last updated" dùng `formatServerTime()` (B2).
3. Danh sách Categories: thêm hover nền, `cursor-pointer`, mũi tên phải hiện khi
   hover, `focus-visible` ring (D37).
4. Thêm khối "Live articles" (D38): gọi endpoint contents có sẵn với bộ lọc
   `helpcenterEnabled=true&status=PUBLISHED&type=PUBLIC_ARTICLE`; mỗi dòng hiện
   tiêu đề, tên category, "Shown by <tên>" (quy đổi bằng `useTeammateNames()`),
   thời điểm bật (`formatServerTime`), và nút mở trang public của bài đó.
5. Bổ sung "Shown on Help Center by/at" vào `content-metadata-panel.tsx` — đây là
   nơi người dùng nhìn khi đang mở một bài cụ thể.

**Bẫy cần tránh.**
- Bài bật từ trước khi có D24 sẽ có by/at = null: hiện "—", không ẩn dòng.
- `useTeammateNames()` mặc định chỉ lấy 10 người nếu không truyền `limit` — hook
  đã xử lý sẵn (limit 200), đừng gọi `membershipService` trực tiếp ở chỗ mới.
- Danh sách Live articles phải có giới hạn số dòng hoặc phân trang mềm; tenant
  có 200 bài công khai thì không đổ hết ra một khối.
- Giữ nguyên nguyên tắc D8/D9: không thêm sửa/xoá/đổi folder ở trang này.

**Nghiệm thu tự động.** `tsc`, `lint`, `build` sạch.

### P14 — Kiểm thử tay (người dùng)

Viết một file hướng dẫn riêng theo đúng khuôn
`knowledge-helpcenter-admin-p7-test-guide-v0.1.md` (mục Làm / Kỳ vọng / Nếu sai),
phủ tối thiểu:
- trang public không còn header/footer NexusHub ở cả 3 trang;
- trang chủ hiện thẻ category, bấm vào ra đúng trang category;
- breadcrumb 3 cấp trên trang bài viết, mỗi cấp bấm được đúng đích;
- byline hiện đúng tên tác giả và thời gian tương đối hợp lý;
- **hồi quy bảo mật**: DRAFT / INTERNAL_ARTICLE / SNIPPET / bài tắt Help Center
  vẫn không lộ; API public không trả `userId`/`email`;
- trang admin: hover vào category thấy rõ click được; khối Live articles hiện
  đúng người bật và thời điểm; form không còn Logo/Primary color;
- múi giờ: thời gian hiển thị khớp giờ máy (+7), không lệch 7 tiếng (B1/B2).

---

## 8. Rủi ro

| Rủi ro | Mức | Giảm thiểu |
|---|---|---|
| Endpoint public gọi sang membership-service trở thành điểm khuếch đại tải | Trung bình | Cache TTL theo tenant + fail-soft (D28) |
| Lộ thông tin nhân sự qua route không xác thực | Trung bình | Chỉ trả name/avatar, chỉ cho id thực sự xuất hiện công khai; có test hồi quy JSON (P9) |
| Bỏ `body` khỏi danh sách làm hỏng chỗ khác đang dùng | Thấp | Chỉ `help-center-list-page.tsx` dùng; kiểm bằng `tsc` (kiểu bắt được ngay) |
| Trang chủ chỉ hiện category -> người dùng tưởng mất bài | Thấp | Nhánh dự phòng phẳng khi categories lỗi (D31) + ô tìm kiếm luôn tìm toàn bộ bài |
| `ddl-auto=update` thêm cột trên bảng đang có dữ liệu | Thấp | Cả 2 cột đều nullable — đúng loại thay đổi mà tiền lệ dự án cho phép |
| Cảnh báo hydration vì thời gian tương đối | Thấp | Tính sau khi mount (P12) |

---

## 9. Ngoài phạm vi (ghi rõ để không trôi)

- Mô tả cho category và dòng mô tả phụ của bài viết (D34, D35).
- Xoá vật lý cột `logo_url` / `primary_color` (D19).
- Tuỳ biến theme/màu theo tenant, tên miền riêng, SEO nâng cao, đa ngôn ngữ trên
  trang public.
- Tìm kiếm phía server (hiện vẫn là lọc tiêu đề phía client — D33).
- Phân cấp category lồng nhau trên trang public (vẫn phẳng một cấp như D1 cũ).
- Bảng quản lý bài viết đầy đủ trong trang admin Help Center (chỉ có danh sách
  đọc — D38).

---

## 10. Liên hệ tài liệu khác

- `knowledge-helpcenter-admin-plan-v0.1.md` — D1–D17, P1–P7 (nền của tài liệu này).
- `knowledge-helpcenter-admin-p7-test-guide-v0.1.md` — khuôn viết hướng dẫn test
  cho P14.
- `knowledge-f4-editor-plan-v0.1.md` — nguồn của `use-teammate-names.ts` dùng lại
  ở P13.
