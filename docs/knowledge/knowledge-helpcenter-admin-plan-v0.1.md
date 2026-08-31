# Knowledge Hub — Help Center Admin (bản rút gọn) — v0.1

> **Bối cảnh.** `knowledge-feature-plan-v0.2.md` §3 (quyết định #3) và §7 (Giai đoạn X.4)
> đã **hoãn có chủ đích** hạng mục "Help Center admin thật (theme/domain/SEO) + trang
> public thật". Yêu cầu ngày 2026-08-30 mở lại hạng mục này nhưng ở **quy mô rút gọn**:
> không portal builder, không domain riêng, không theme engine, không SEO nâng cao.
> Tài liệu này là bản đặc tả thay thế cho X.4, thu hẹp phạm vi xuống đúng 3 khối tối
> giản mà Zendesk Guide / Intercom Help Center / HelpScout Docs đều có chung:
> **Site settings** (tên, mô tả, logo, màu) — **Category** (dùng lại Folder đã có) —
> **Article trong category** (đã xong từ Epic 5.2).
>
> **Nguyên tắc xuyên suốt:** không phát minh mô hình dữ liệu mới khi mô hình cũ đã
> diễn đạt được; không dựng lại UI đã tồn tại ở nơi khác; mọi thứ thêm vào phải nằm
> gọn trong khuôn pattern đang chạy của `knowledge-service` và `frontend/web`.

---

## 1. Hiện trạng đã kiểm chứng bằng đọc code (2026-08-30)

| Thành phần | File | Đang có gì | Khoảng cách so với đích |
|---|---|---|---|
| API public — list | `controller/KnowledgePublicContentController.java` (`@RequestMapping("/api/v1/knowledge/public/{tenantId}/contents")`) | 2 endpoint: list + get theo id | Không có endpoint branding, không có endpoint category |
| Service public | `service/KnowledgePublicContentService.java` | Lọc cứng `PUBLIC_ARTICLE` + `PUBLISHED` + `helpcenterEnabled=true`, tách riêng khỏi `KnowledgeContentService` để không rò rỉ draft/internal | Đúng thiết kế, giữ nguyên nguyên tắc này khi mở rộng |
| DTO public | `dto/response/PublicContentResponse.java` | `id, folderId, title, body, locale, translationGroupId, publishedAt` | Đã có sẵn `folderId` — **đủ để nhóm theo category ở phía client**, chỉ thiếu *tên* folder |
| Gateway | `api-gateway/config/SecurityConfig.java` (allowlist `"/api/v1/knowledge/public/**"`) | Mọi path dưới `/knowledge/public/**` đã permitAll, không cần JWT | Endpoint public mới **tự động** được allowlist, **không phải sửa gateway** |
| Gateway (module) | `api-gateway/config/AuthorizationFilter.java` (`"/api/v1/knowledge" -> "knowledge"`) | Route admin mới dưới `/api/v1/knowledge/**` tự động thuộc module `knowledge` | Endpoint admin mới **không phải sửa gateway** |
| Trang public — list | `features/help-center/help-center-list-page.tsx` | Tiêu đề tĩnh "Help center", danh sách **phẳng**, không tìm kiếm, không phân nhóm | Cần branding động + nhóm theo category + ô tìm kiếm |
| Trang public — detail | `features/help-center/help-center-detail-page.tsx` | Render Markdown + ngày cập nhật + link back | Chỉ cần nhận branding cho đồng bộ đầu trang |
| Khung trang public | `app/help/[tenantId]/page.tsx`, `[contentId]/page.tsx` | Bọc `MarketingHeader`/`MarketingFooter`, nền trắng | Giữ nguyên, không đụng |
| Service public FE | `services/knowledge-public.service.ts` | axios **trần** (cố ý không dùng `apiClient` vì interceptor 401 redirect `/login` sai với khách vãng lai) | Endpoint mới phải theo đúng khuôn axios trần này |
| Sidebar | `components/crm/knowledge-nav-sidebar.tsx` | Khối "Help Center" `cursor-not-allowed` + badge "Coming soon", **không** có link | Thay bằng `Link` thật, gate quyền |
| Permission | `membership-service/config/PermissionRegistry.java` | Đã có sẵn `knowledge:publish_articles` — "Can manage and publish Help Center articles" | **Dùng lại**, không thêm key mới |
| Deep-link Content | `features/dashboard/knowledge/knowledge-page.tsx` (`seedBoolParam`) | Đã hỗ trợ `?helpcenterEnabled=true` và `?folderId=...` từ URL | Trang admin **chỉ cần trỏ link**, không phải viết filter mới |
| Tenant hiện hành FE | `services/api.ts` (interceptor) | `localStorage["activeWorkspaceId"]` ưu tiên hơn `authStore.user.lastActiveTenantId` | Trang admin lấy `tenantId` để dựng link preview **phải theo đúng thứ tự ưu tiên này** |
| Mapper | `mapper/KnowledgeMapper.java` | MapStruct, tự khớp field trùng tên | DTO settings mới khớp tên field 1-1 với entity → không cần viết mapping tay |
| Migration | `KnowledgeContent`/`KnowledgeSource` dùng `ddl-auto=update` | Tiền lệ F7: **thêm bảng/cột nullable là an toàn**, đổi enum thì không | Bảng mới hoàn toàn → an toàn |

**Kết luận hiện trạng:** phần "quản lý bài viết Help Center" **thực chất đã xong** — bật
`helpcenterEnabled`, publish, sắp xếp folder đều làm được ở trang Content và sidebar.
Lỗ hổng thật chỉ có hai: (a) không có nơi nào cấu hình *diện mạo* trang public, và
(b) trang public quá sơ sài (tiêu đề tĩnh, danh sách phẳng, không tìm kiếm).
Phạm vi tài liệu này đúng bằng hai lỗ hổng đó, không hơn.

---

## 2. Bảng quyết định thiết kế

| # | Vấn đề | Quyết định | Lý do |
|---|---|---|---|
| D1 | Category là khái niệm mới hay dùng lại? | **Dùng lại `KnowledgeFolder`**. Một category public = một folder có ít nhất 1 content **trực tiếp** thoả `PUBLIC_ARTICLE` + `PUBLISHED` + `helpcenterEnabled=true`. Không thêm bảng, không thêm cột | Folder đã đóng đúng vai "section" trong mọi help center tham khảo. Thêm mô hình song song sẽ tạo ra hai nguồn sự thật cho cùng một thứ |
| D2 | Folder lồng nhau (tối đa 10 cấp) thể hiện thế nào trên trang public? | **Làm phẳng 1 cấp**: mỗi folder có bài là một section riêng, **không** gộp bài của folder con vào folder cha, **không** vẽ cây | Trang public là nơi đọc, không phải nơi quản trị. Cây 10 cấp cho khách vãng lai là phản tác dụng. Nếu sau này cần, mở rộng bằng cách thêm trường `parentName` chứ không phải viết lại |
| D3 | Bài không có `folderId` | Gom vào nhóm ảo **"Uncategorized"** (`folderId = null`), luôn xếp **cuối cùng** | Content sinh từ source cũ (trước F7) đều `folderId = null` — không được để chúng biến mất khỏi trang public |
| D4 | Thứ tự hiển thị | Category theo `sortOrder` của folder rồi tới `name`; bài trong mỗi category theo **`publishedAt` giảm dần** (mới nhất trước) | `sortOrder` là thứ tự người dùng đã tự sắp ở sidebar — tôn trọng nó thay vì áp alphabet riêng. Bài mới nhất lên đầu là quy ước phổ biến nhất của help center |
| D5 | Lưu site settings ở đâu | Bảng **mới** `help_center_settings`, đúng **1 row / tenant** (`tenant_id` UNIQUE) | Đơn giản hơn bảng key-value chung; một tenant chỉ cần đúng một bộ giá trị. Bảng mới → an toàn tuyệt đối với `ddl-auto=update` |
| D6 | Tenant chưa từng cấu hình thì sao? | **Admin GET**: tạo lazy một row mặc định rồi trả về. **Public GET**: **KHÔNG tạo row**, chỉ trả giá trị mặc định trong bộ nhớ | **Bẫy quan trọng**: public endpoint nhận `tenantId` tự do từ URL — nếu nó tạo row thì bất kỳ ai cũng bơm được rác vào DB bằng cách gọi endpoint với UUID ngẫu nhiên |
| D7 | Quyền vào trang admin | Dùng lại **`knowledge:publish_articles`** đã có. Không thêm permission key mới. Backend **không** tự check quyền trong service (chỉ dựa module-check ở gateway, đúng như `KnowledgeFolderController` ghi rõ); enforce hiển thị ở frontend qua `usePermissions` | Thêm key mới kéo theo sửa `PermissionRegistry` + phải seed lại cho mọi tenant đang chạy. Mô tả của key có sẵn đã đúng nghĩa. Việc "backend chưa enforce quyền chi tiết" là hiện trạng toàn nền tảng đã ghi nhận ở F5 (D11) — không giải quyết trong phạm vi một feature |
| D8 | Trang admin có tự dựng bảng danh sách bài viết không? | **Không.** Chỉ có: form Settings + khối Categories read-only + các nút điều hướng sang trang Content đã lọc sẵn (`?helpcenterEnabled=true`, `?folderId=...`) | Trang Content đã có search / 7 filter / saved views / bulk action. Dựng lại một bảng nghèo hơn ở đây là tự tạo nợ kỹ thuật |
| D9 | Trang admin có tạo/sửa/xoá folder không? | **Không.** Khối Categories chỉ đọc; muốn sửa thì dùng menu chuột phải ở sidebar (đã có đủ create / rename / move / delete từ F1) | Không để hai nơi cùng làm một việc |
| D10 | Trang admin lấy dữ liệu category từ đâu? | Gọi **chính endpoint public** `/public/{tenantId}/categories` với tenantId của mình | Con số admin nhìn thấy khi đó **đúng bằng** con số khách vãng lai nhìn thấy — đó chính là thông tin admin cần ("tôi đang public 4 bài trong Getting started"). Tiết kiệm một endpoint |
| D11 | Có thêm `folderName` vào `PublicContentResponse` thay vì làm endpoint category riêng? | **Không.** Làm endpoint `/categories` riêng | Đã cân nhắc: thêm 1 field thì ít việc hơn, nhưng (a) `PublicContentResponse` đang được MapStruct map thuần từ entity, thêm field cần join sẽ phá thế; (b) trang admin cần **số đếm**, thứ không suy ra được nếu trang chỉ có danh sách bài; (c) endpoint riêng cho phép trang public dựng khung category **trước khi** tải xong nội dung |
| D12 | Tìm kiếm trên trang public | **Lọc client-side theo `title`** trên dữ liệu đã tải, không có endpoint search backend | Một tenant có cỡ vài chục đến vài trăm bài public; endpoint list đã trả toàn bộ trong 1 request. Thêm full-text search backend là chi phí không tương xứng |
| D13 | Upload logo | **Không upload.** Chỉ nhận **URL** dạng text, validate phải bắt đầu bằng `http://` hoặc `https://` | `storage-service` có tồn tại nhưng nối vào kéo theo cả luồng presigned-URL + quota + xoá file mồ côi. Ngoài phạm vi "rút gọn". Chặn scheme lạ (`javascript:`, `data:`) là yêu cầu **bắt buộc**, không phải tuỳ chọn |
| D14 | Màu thương hiệu | Một trường duy nhất `primaryColor`, validate chặt `#RRGGBB` (6 chữ số hex). Trang public chỉ dùng nó cho vài điểm nhấn (tiêu đề, link, viền) qua inline style | Không nhận chuỗi CSS tự do — đó là đường vào của CSS injection. Một màu là đủ để trang "trông như của mình", nhiều màu thì thành theme engine |
| D15 | View count / "bài xem nhiều nhất" | **Ngoài phạm vi đợt này** (đã xác nhận 2026-08-30) | Sẽ phải thêm cột vào `knowledge_contents` (bảng có dữ liệu thật) + xử lý chống đếm trùng + chống bot. Xứng đáng một đợt riêng |
| D16 | Custom domain / SEO meta / sitemap | **Ngoài phạm vi**, giữ nguyên quyết định hoãn của v0.2 | |
| D17 | Trang detail có breadcrumb category không? | **Có**, nhưng ở mức tối giản: một dòng "‹ tên category" phía trên tiêu đề, lấy từ `folderId` của bài + danh sách category đã tải | Rẻ (không cần API mới) và là thứ khách đọc bài luôn cần. Không dựng breadcrumb đa cấp |

---

## 3. Kiến trúc đích

### 3.1. Điều hướng sau khi xong

```
Dashboard › Knowledge
  Sources
  CONTENT
    Articles
      <cây folder>
  INSIGHTS
    Analytics
    Gap suggestions
  Help Center                      <- hết "Coming soon", link thật
                                      (gate: knowledge:publish_articles)

Trang công khai (không cần đăng nhập)
  /help/{tenantId}                 <- branding + category + tìm kiếm
  /help/{tenantId}/{contentId}     <- bài viết + breadcrumb category
```

### 3.2. Hợp đồng API

Toàn bộ nằm dưới `/api/v1/knowledge/**` nên **không phải sửa api-gateway** (xem §1).

| Method | Path | Auth | Mô tả | Trả về |
|---|---|---|---|---|
| GET | `/api/v1/knowledge/helpcenter/settings` | Có (header `X-Tenant-Id`) | Đọc cấu hình của tenant hiện hành; **tạo lazy** row mặc định nếu chưa có | Settings |
| PUT | `/api/v1/knowledge/helpcenter/settings` | Có (`X-Tenant-Id`, `X-User-Id`) | Cập nhật một phần; trường `null` giữ nguyên giá trị cũ | Settings sau khi lưu |
| GET | `/api/v1/knowledge/public/{tenantId}/settings` | Không | Branding cho trang public; **không tạo row** (D6) | Settings |
| GET | `/api/v1/knowledge/public/{tenantId}/categories` | Không | Danh sách category kèm số bài | Mảng Category |
| GET | `/api/v1/knowledge/public/{tenantId}/contents` | Không | **Đã có, không đổi** | Mảng PublicContent |
| GET | `/api/v1/knowledge/public/{tenantId}/contents/{id}` | Không | **Đã có, không đổi** | PublicContent |

**Settings** — các trường và ràng buộc:

| Trường | Kiểu | Bắt buộc | Mặc định | Validate |
|---|---|---|---|---|
| `siteName` | chuỗi | có | `"Help Center"` | 1–80 ký tự sau khi trim; rỗng → lỗi 400 |
| `tagline` | chuỗi | không | `"Browse articles and guides."` | tối đa 160 ký tự |
| `logoUrl` | chuỗi | không | rỗng | rỗng, hoặc bắt đầu bằng `http://`/`https://`; tối đa 500 ký tự (D13) |
| `primaryColor` | chuỗi | có | `"#0f172a"` | khớp đúng `#` + 6 hex (D14) |
| `updatedAt` | thời điểm | — | — | chỉ đọc |
| `updatedBy` | chuỗi | — | — | chỉ đọc, lấy từ `X-User-Id` |

Ba trường đầu là thứ khách nhìn thấy; `updatedAt`/`updatedBy` chỉ để hiện dòng
"Cập nhật lần cuối …" trên trang admin. **Public GET không trả `updatedBy`** —
không lộ id người dùng nội bộ ra ngoài (cùng nguyên tắc đã ghi trong
`PublicContentResponse`).

**Category** — các trường:

| Trường | Kiểu | Ghi chú |
|---|---|---|
| `folderId` | chuỗi hoặc `null` | `null` = nhóm ảo "Uncategorized" (D3) |
| `name` | chuỗi | Tên folder; với nhóm ảo là `"Uncategorized"` |
| `articleCount` | số | Số bài public **trực tiếp** trong folder (D2) |

### 3.3. Mô hình dữ liệu mới

Bảng `help_center_settings`:

| Cột | Kiểu | Ràng buộc |
|---|---|---|
| `id` | UUID | khoá chính, sinh tự động (giống mọi entity khác trong service) |
| `tenant_id` | chuỗi | **UNIQUE**, không null |
| `site_name` | chuỗi | không null |
| `tagline` | chuỗi | cho phép null |
| `logo_url` | chuỗi (500) | cho phép null |
| `primary_color` | chuỗi (7) | không null |
| `updated_at` | thời điểm | |
| `updated_by` | chuỗi | cho phép null |

Ràng buộc UNIQUE trên `tenant_id` **giao cho Hibernate tạo** — khác với tiền lệ ở
`knowledge-schema-v0.1.md` §6b (nơi phải tạo index bằng tay), vì đây là **bảng mới
hoàn toàn, không có dữ liệu cũ** nên `ddl-auto=update` tạo được ràng buộc ngay từ
đầu, không có nguy cơ va chạm dữ liệu sẵn có.

---

## 4. Chia giai đoạn

Bảy giai đoạn, thứ tự bắt buộc backend trước (P1→P3) rồi mới frontend (P4→P6), cuối
cùng là P7 dành riêng cho việc kiểm thử tay của người dùng.

Mỗi giai đoạn có hai loại điều kiện nghiệm thu:

- **Nghiệm thu tự động** — chạy được ngay bằng lệnh, không cần mở trình duyệt. Phải
  đạt trước khi sang giai đoạn kế tiếp.
- **Hoãn tới P7** — chỉ kiểm chứng được bằng mắt trên giao diện. Ghi lại thành mục
  đánh số, dồn hết vào checklist P7.

Trần kiểm chứng của tôi ở phía frontend là **biên dịch và lint sạch**; mọi khẳng định
về giao diện đều thuộc P7 và do người dùng xác nhận.

---

### P1 — Backend: nền dữ liệu Settings

**Mục tiêu:** có entity, repository, service, DTO cho settings. Chưa lộ ra API nào.

**Việc:**
1. Entity `HelpCenterSettings` trong `model/` — các cột theo §3.3, đặt `@PrePersist`/`@PreUpdate` cập nhật `updatedAt` giống khuôn `KnowledgeFolder`.
2. Repository `HelpCenterSettingsRepository` — một phương thức tìm theo `tenantId`.
3. DTO request cập nhật (4 trường có thể null) và DTO response (7 trường theo §3.2). MapStruct tự khớp tên, không viết mapping tay.
4. Service `HelpCenterSettingsService` với ba hành vi tách bạch:
   - đọc-hoặc-tạo (dùng cho admin GET),
   - đọc-không-tạo, trả mặc định trong bộ nhớ nếu chưa có row (dùng cho public GET — D6),
   - cập nhật một phần, kèm validate theo bảng ràng buộc §3.2.

**Bẫy cần tránh:**
- Không đặt hành vi "tạo lazy" vào phương thức mà public endpoint sẽ gọi (D6). Hai phương thức phải tách tên rõ ràng để người sau không gọi nhầm — cùng tinh thần đã ghi ở đầu `KnowledgePublicContentService`.
- Cập nhật một phần: phân biệt "trường không gửi lên" (giữ nguyên) với "trường gửi lên chuỗi rỗng" (xoá giá trị, áp dụng cho `tagline`/`logoUrl`). Riêng `siteName`/`primaryColor` rỗng là **lỗi 400**, không phải xoá.
- Validate màu và URL phải nằm ở service, không phải chỉ ở annotation của DTO — public GET không đi qua DTO request nên dữ liệu bẩn lọt vào DB bằng đường khác sẽ tràn thẳng ra trang public.

**Nghiệm thu tự động:**
- `mvn -q -DskipTests package` trong `backend/knowledge-service` thành công.
- Test đơn vị mới `HelpCenterSettingsServiceTest` (đặt tên đuôi `Test` để Surefire chạy trong `mvn test`; mock repository, **không cần DB**) phủ 5 ca:
  1. chưa có row + đọc-hoặc-tạo → trả đúng 4 giá trị mặc định và có gọi lưu;
  2. chưa có row + đọc-không-tạo → trả đúng mặc định và **không** gọi lưu;
  3. cập nhật chỉ `siteName` → `tagline`/`logoUrl`/`primaryColor` giữ nguyên giá trị cũ;
  4. `primaryColor` sai định dạng (thiếu `#`, 3 hex, chuỗi CSS) → ném lỗi 400;
  5. `logoUrl` với scheme `javascript:` → ném lỗi 400.
- `mvn test` xanh, không làm hỏng 6 test sẵn có (`CrawlConfigTest`, `RobotsTxtTest`, `UrlNormalizerTest`, `HtmlContentExtractorTest`, `SourceSyncRunnerTest`, và các lớp `*IT` vẫn bị Surefire bỏ qua đúng như thiết kế).

**Hoãn tới P7:** không có.

---

### P2 — Backend: API admin Settings

**Mục tiêu:** trang admin có endpoint để gọi.

**Việc:**
1. Controller `HelpCenterSettingsController` map `/api/v1/knowledge/helpcenter/settings`, hai method GET/PUT, nhận `X-Tenant-Id` (và `X-User-Id` cho PUT) theo đúng khuôn `KnowledgeFolderController`.
2. Ghi chú đầu lớp nêu rõ: không tự check quyền, dựa vào module-check của gateway (D7) — để người đọc sau không tưởng là bỏ sót.

**Bẫy cần tránh:**
- Path phải là `/knowledge/helpcenter/settings`, **không** đặt dưới `/knowledge/public/...`. Đặt nhầm sẽ khiến endpoint ghi dữ liệu rơi vào allowlist permitAll của gateway (`SecurityConfig`) — ai cũng PUT được branding của tenant bất kỳ.
- Lỗi validate phải ra HTTP 400 với thông điệp đọc được (dùng `ResponseStatusException` như `KnowledgePublicContentService` đang làm), không để bung thành 500.

**Nghiệm thu tự động:**
- `mvn -q -DskipTests package` thành công.
- Test lát cắt controller (MockMvc, service được mock — dùng `spring-boot-starter-webmvc-test` đã có trong pom) phủ 3 ca: GET trả 200 kèm đủ trường; PUT hợp lệ trả 200; PUT với màu sai trả 400.
- Rà lại bằng `grep` rằng chuỗi `helpcenter/settings` **không** xuất hiện trong bất kỳ danh sách permitAll nào của `api-gateway`.

**Hoãn tới P7:**
- (T1) Gọi thật GET/PUT qua gateway kèm JWT hợp lệ — cần tài khoản đăng nhập, không tự động hoá được trong phạm vi này.

---

### P3 — Backend: mở rộng API public

**Mục tiêu:** trang public có branding và category để dùng.

**Việc:**
1. Thêm vào `KnowledgePublicContentService`: lấy settings (đường đọc-không-tạo của P1) và dựng danh sách category.
2. Cách dựng category: lấy đúng tập content mà endpoint list đang trả (cùng một truy vấn `PUBLIC_ARTICLE` + `PUBLISHED` + `helpcenterEnabled=true`), gom theo `folderId`, đếm; nạp tên folder theo tập id đã gom; sắp xếp theo D4; đẩy nhóm `null` xuống cuối theo D3.
3. Thêm 2 endpoint vào controller public. Vì `@RequestMapping` hiện tại của lớp đã cố định hậu tố `/contents`, phải **hạ mapping của lớp xuống `/api/v1/knowledge/public/{tenantId}`** và bù `/contents` vào từng method cũ — hoặc tạo lớp controller thứ hai. Chọn cách nào cũng được, nhưng phải giữ nguyên **y hệt** 2 đường dẫn cũ.

**Bẫy cần tránh:**
- **Rò rỉ chéo tenant:** khi nạp tên folder theo tập id, phải lọc thêm điều kiện `tenantId` khớp. Bỏ qua bước này thì một `folderId` bị sửa dữ liệu sai ở đâu đó có thể kéo tên folder của tenant khác ra trang public.
- Folder tồn tại nhưng đã bị xoá/không tìm thấy tên → phải rơi về nhóm "Uncategorized" thay vì ném lỗi làm sập cả trang.
- Không được thêm bất kỳ truy vấn nào chạm `KnowledgeContentRepository` ngoài đúng hai phương thức `...HelpcenterEnabledTrue` — nguyên tắc đã ghi ở đầu `KnowledgePublicContentService`, đây chính là hàng rào chống lộ draft/internal.
- Giữ nguyên hành vi hiện tại là tenant không tồn tại trả mảng rỗng (không phải 404) — trang list đang dựa vào đó (xem P6).

**Nghiệm thu tự động:**
- `mvn -q -DskipTests package` thành công.
- Test đơn vị mới cho phần gom nhóm (mock repository, không cần DB) phủ 4 ca: gom đúng số đếm theo folder; bài `folderId = null` vào nhóm "Uncategorized"; nhóm "Uncategorized" luôn ở cuối; folder có id nhưng không tra được tên → gom vào "Uncategorized" chứ không lỗi.
- `mvn test` xanh toàn bộ.
- Nếu `docker compose` đang chạy: gọi thẳng 4 endpoint public qua gateway `http://localhost:8080` bằng lệnh dòng lệnh, **không kèm JWT** — cả 4 phải trả 200 (không phải 401), và 2 endpoint cũ phải trả **nguyên dạng cũ** (kiểm tra hồi quy). Nếu compose không chạy, dời mục này xuống P7 dưới tên (T2).

**Hoãn tới P7:**
- (T2) Smoke test 4 endpoint public, nếu chưa chạy được ở bước trên.

---

### P4 — Frontend: lớp service và điều hướng

**Mục tiêu:** bấm được vào Help Center trong sidebar và tới một trang thật (dù còn trống).

**Việc:**
1. Service mới cho settings admin — gọi qua `apiClient` (có auth, có `X-Tenant-Id` tự động).
2. Bổ sung 2 phương thức vào `knowledge-public.service.ts` — theo đúng khuôn **axios trần** đang dùng ở file đó, không đổi sang `apiClient`.
3. Route mới `app/dashboard/knowledge/help-center/page.tsx`, bọc `Suspense` giống `analytics/page.tsx`.
4. Sidebar: thay khối "Coming soon" bằng `Link` thật, gate bằng `knowledge:publish_articles`, tô sáng khi `pathname` khớp — dùng đúng ba lớp CSS của các mục Sources/Analytics hiện có, không tự chế kiểu mới.

**Bẫy cần tránh:**
- Route `/dashboard/knowledge/help-center` **không** khớp regex full-width của `knowledge-shell.tsx` (chỉ khớp `contents/[id]`) nên sidebar sẽ hiện — đúng ý muốn, chỉ cần biết để không sửa nhầm.
- Nếu người dùng không có `publish_articles` thì mục biến mất hoàn toàn; **không** để lại phiên bản disabled — hiện trạng "Coming soon" phải biến mất hẳn khỏi mã nguồn, không còn nhánh nào render nó.

**Nghiệm thu tự động:**
- `npx tsc --noEmit` sạch.
- `npm run lint` sạch.
- `grep` toàn bộ `frontend/web/src` không còn chuỗi `Coming soon` gắn với Help Center.

**Hoãn tới P7:**
- (T3) Sidebar hiện mục Help Center, bấm vào ra trang mới, mục được tô sáng đúng.
- (T4) Tài khoản **không** có `knowledge:publish_articles` thì không thấy mục này.

---

### P5 — Frontend: trang admin Help Center

**Mục tiêu:** trang admin dùng được thật.

**Việc — bố cục trang, từ trên xuống:**
1. **Đầu trang:** tiêu đề "Help Center" + đường dẫn công khai của tenant hiện hành dưới dạng chỉ đọc, kèm nút **Copy link** và nút **Xem trang công khai** (mở tab mới). `tenantId` lấy theo đúng thứ tự ưu tiên của `services/api.ts`: `localStorage["activeWorkspaceId"]` trước, rồi mới tới store.
2. **Khối Appearance:** form 4 trường theo §3.2 — Site name, Tagline, Logo URL, Primary color. Nút Lưu chỉ bật khi có thay đổi; hiện dòng "Cập nhật lần cuối …" từ `updatedAt`. Lỗi 400 từ backend hiển thị nguyên văn qua `toast.error` (đúng khuôn `ApiError` mà sidebar đang dùng).
3. **Khối Categories (chỉ đọc):** mỗi dòng là tên category + số bài; bấm vào mở trang Content đã lọc sẵn theo `folderId`. Trạng thái rỗng ghi rõ nguyên nhân thường gặp nhất: chưa có bài nào vừa `PUBLIC_ARTICLE`, vừa `PUBLISHED`, vừa bật Help Center.
4. **Chân trang:** một nút duy nhất "Quản lý bài viết Help Center" trỏ sang `/dashboard/knowledge/contents?helpcenterEnabled=true`.

**Bẫy cần tránh:**
- Không dựng lại bảng bài viết (D8) và không dựng form sửa folder (D9).
- Khi chưa lấy được `tenantId` (đang tải phiên), phải chặn nút Preview/Copy thay vì dựng link `/help/undefined`.
- Trang này nằm trong `CrmAntdProvider` (nền tối) — form phải theo tông của các trang Knowledge hiện có, không mượn style của trang public (nền trắng).

**Nghiệm thu tự động:**
- `npx tsc --noEmit` sạch.
- `npm run lint` sạch.
- `npm run build` thành công (bắt được lỗi Server/Client Component mà `tsc` không thấy).

**Hoãn tới P7:**
- (T5) Sửa Site name/Tagline, lưu, tải lại trang → giá trị được giữ.
- (T6) Nhập màu sai định dạng → hiện lỗi rõ ràng, không lưu.
- (T7) Nhập Logo URL với `javascript:` → bị từ chối.
- (T8) Nút Copy link và Xem trang công khai trỏ đúng `tenantId` đang hoạt động; đổi workspace rồi thử lại vẫn đúng.
- (T9) Khối Categories hiện đúng số bài; bấm vào mở trang Content lọc đúng folder.
- (T10) Nút chân trang mở trang Content với filter Help Center đã bật sẵn.

---

### P6 — Frontend: nâng cấp trang công khai

**Mục tiêu:** trang `/help/{tenantId}` hết sơ sài.

**Việc:**
1. **Trang list:** tải song song settings + categories + contents. Thay tiêu đề/tagline tĩnh bằng giá trị từ settings; hiện logo nếu có; dùng `primaryColor` cho vài điểm nhấn (D14). Nhóm bài theo category đúng thứ tự D3/D4. Thêm ô tìm kiếm lọc client-side theo tiêu đề (D12): khi đang tìm thì bỏ nhóm, hiển thị danh sách phẳng kèm số kết quả; không có kết quả thì báo rõ.
2. **Trang detail:** dùng settings cho phần đầu trang cho đồng bộ; thêm breadcrumb một cấp theo D17.

**Bẫy cần tránh:**
- Ba lời gọi phải chịu lỗi **độc lập**: settings hoặc categories hỏng thì trang vẫn phải hiển thị được danh sách bài với giá trị mặc định. Chỉ khi **contents** hỏng mới hiện màn "Help center not found" — giữ đúng hành vi hiện tại.
- Giữ nguyên kiểm tra định dạng UUID của `tenantId`/`contentId` đang có ở đầu cả hai trang.
- Vẫn dùng axios trần, tuyệt đối không đổi sang `apiClient` (lý do đã ghi ngay trong `knowledge-public.service.ts`).
- Logo hiển thị phải có giới hạn kích thước và `alt` — URL do người dùng nhập, không kiểm soát được ảnh gốc.
- Ô tìm kiếm không được làm mất nhóm "Uncategorized" khi xoá từ khoá (quay lại đúng trạng thái nhóm ban đầu).

**Nghiệm thu tự động:**
- `npx tsc --noEmit` sạch.
- `npm run lint` sạch.
- `npm run build` thành công.

**Hoãn tới P7:**
- (T11) Trang public hiện đúng Site name/Tagline/logo/màu vừa cấu hình ở P5.
- (T12) Bài viết được nhóm đúng category; bài không có folder nằm ở "Uncategorized" cuối trang.
- (T13) Tìm kiếm lọc đúng theo tiêu đề; xoá từ khoá thì trở lại dạng nhóm.
- (T14) Bấm vào bài → trang detail hiện breadcrumb đúng category, nút back hoạt động.
- (T15) Mở trang public ở **cửa sổ ẩn danh** (chưa từng đăng nhập) → vẫn xem được, không bị đá về `/login`.
- (T16) Bài `DRAFT`, bài `INTERNAL_ARTICLE`, bài tắt `helpcenterEnabled` **không** xuất hiện ở bất kỳ đâu trên trang public (hồi quy quan trọng nhất).

---

### P7 — Kiểm thử thủ công (người dùng thực hiện)

Không viết thêm mã. Gồm toàn bộ mục T1–T16 dồn từ các giai đoạn trên, theo thứ tự
gợi ý:

1. **Chuẩn bị dữ liệu:** tạo 2 folder, mỗi folder 1–2 bài `PUBLIC_ARTICLE` đã `PUBLISHED` và bật Help Center; để lại ít nhất 1 bài không có folder, 1 bài `DRAFT`, 1 bài `INTERNAL_ARTICLE`.
2. **Phân quyền:** T3, T4.
3. **Trang admin:** T5, T6, T7, T8, T9, T10 (và T1 được bao trùm khi T5 chạy được).
4. **Trang công khai:** T11, T12, T13, T14, T15, T16 (và T2 được bao trùm khi T11 chạy được).

**Điều kiện kết thúc toàn bộ kế hoạch:** T1–T16 đều đạt, và không có hồi quy nào ở
trang Content / Sources / sidebar (đặc biệt: cây folder, menu chuột phải, deep-link
`?folderId=` vẫn hoạt động y như trước).

---

## 5. Rủi ro và cách xử lý

| Rủi ro | Mức | Xử lý |
|---|---|---|
| Endpoint ghi settings lọt vào allowlist public của gateway | Cao nếu xảy ra | Đã chốt path tách hẳn khỏi `/public/` (P2); có bước `grep` kiểm chứng trong nghiệm thu tự động P2 |
| Public GET settings tạo rác trong DB khi bị gọi với UUID ngẫu nhiên | Trung bình | D6 + test đơn vị ca số 2 ở P1 |
| Rò rỉ tên folder chéo tenant qua endpoint category | Trung bình | Bắt buộc lọc `tenantId` khi nạp tên folder (P3), có ghi rõ trong mục bẫy |
| `logoUrl`/`primaryColor` trở thành đường tiêm mã | Trung bình | D13/D14 validate chặt ở service (không chỉ ở DTO), test đơn vị ca 4 và 5 ở P1 |
| Sửa `@RequestMapping` của controller public làm gãy 2 đường dẫn cũ | Trung bình | Nghiệm thu P3 yêu cầu smoke test **cả 2 endpoint cũ**, không chỉ endpoint mới |
| Endpoint list public trả **toàn bộ `body`** của mọi bài (hiện trạng) — trang càng nhiều bài càng nặng | Thấp hiện tại | **Không sửa trong đợt này** (ngoài phạm vi). Ghi nhận: khi số bài public vượt khoảng vài trăm, cần một endpoint list rút gọn trả snippet thay vì `body` đầy đủ |
| `ddl-auto=update` không tạo được ràng buộc UNIQUE | Thấp | Bảng mới, không dữ liệu cũ (§3.3). Nếu vẫn hỏng: tạo tay bằng psql theo đúng tiền lệ `knowledge-schema-v0.1.md` §6b |

---

## 6. Ngoài phạm vi

Ghi rõ để không bị kéo vào trong lúc làm:

- Custom domain, chứng chỉ, SEO meta per-article, sitemap, Open Graph (D16 — giữ nguyên quyết định hoãn của v0.2).
- Theme engine: font, layout, nhiều màu, CSS tuỳ biến (D14).
- Upload logo qua `storage-service` (D13).
- View count, "bài xem nhiều nhất", analytics riêng cho Help Center (D15).
- Category đa cấp / cây folder trên trang public (D2).
- Full-text search backend cho trang public (D12).
- Đa ngôn ngữ trên trang public (`locale`/`translationGroupId` đã có trong DTO nhưng chưa dùng — một đợt riêng).
- Sửa `MarketingHeader`/`MarketingFooter` hay khung `app/help/[tenantId]/`.
- Enforce quyền chi tiết ở tầng backend (D7 — vấn đề toàn nền tảng, đã nêu ở F5 D11).
- Connector OAuth, Salesforce/Freshdesk, Past conversations — vẫn thuộc Giai đoạn X đã hoãn, không mở lại ở đây.

---

## 7. Quan hệ với các tài liệu khác

- Thay thế hạng mục **X.4** của `knowledge-feature-plan-v0.2.md` §7 bằng phiên bản rút gọn; các hạng mục X.1/X.2/X.3/X.5 **không đổi**, vẫn hoãn.
- Nối tiếp Epic 5.2 của `knowledge-feature-plan-v0.1.md` (API public + 2 trang đọc) — không xoá, không đổi hợp đồng cũ, chỉ mở rộng.
- Không đụng tới `knowledge-w1-master-execution-plan-v1.0.md` (luồng source/sync/index) — hai nhánh công việc độc lập.
