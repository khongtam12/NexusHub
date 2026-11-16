# Kế hoạch hoàn thiện Settings › General

> Ngày lập: 2026-11-16 · Nhánh gốc: `dev` · Phạm vi: `frontend/web/src/features/dashboard/settings/components/general-settings.tsx` và các service liên quan.

## 1. Hiện trạng

### 1.1 Đã hoạt động

| Hạng mục | Ghi chú |
|---|---|
| Tải / lưu settings | `GET/PUT /api/v1/tenant/{tenantId}/settings` (`TenantController`, `TenantService.updateWorkspaceSettings`), cache Redis `REDIS_CONFIG_PREFIX + tenantId`. |
| Phân quyền lưu | Gateway: `settings:general` (`ActionPermissionRegistry`). Service: `workspaceAccessGuard.requireOwnerOrAdmin`. |
| Tên workspace | Lưu vào `Tenant.name`. |
| App ID | Tự sinh khi chưa có (`generateAppId`), nút Copy chạy, widget dùng để nhận diện tenant (`TenantDomainService`). |
| Xoá workspace | Chỉ Owner thấy (FE), gateway `settings:delete_workspace`, service `requireOwner`; đặt `DELETING`, `deletedAt = now + 14 ngày`. |
| Trạng thái lỗi | Màn riêng cho workspace bị khoá (`TENANT_LOCKED`) và nút Retry. |

### 1.2 Lưu được nhưng không có tác dụng

| Trường | Tình trạng thực tế |
|---|---|
| `timezone` | FE **có dùng** qua `utils/timezone.ts › getActiveTenantTimezone()` (Reports, Profile performance, CSV Outbound, Email auto-reply), nhưng giá trị lấy từ dữ liệu đăng nhập trong `auth-store` → đổi xong phải đăng nhập lại mới có hiệu lực. Dropdown chỉ có 4 múi giờ cứng. Backend không đọc timezone của tenant. |
| `customerFacingName` | Chỉ dùng **một lần** trong `BrandService.createDefaultBrand`. Widget/email lấy tên từ `Brand`, sửa sau không có hiệu lực. |
| `enableCompanies`, `preventCompanyUpdates` | Module Company có trong `contact-service` (`CompanyController`) nhưng không đọc hai cờ này. |
| `enableTestWorkspace` | Hệ thống chưa có khái niệm test workspace. |
| `showAttribution` | Widget và email chưa có dòng attribution nào. |
| `disableTeamMentions` | Mention trong note hiện **chỉ có teammate** (`mention-autocomplete.tsx`, `MentionableAgent`), chưa có mention team → không có gì để tắt. |
| `hideCsatScores` | Toàn hệ thống chưa có tính năng CSAT. |

### 1.3 Lỗi / thiếu sót UI trong `general-settings.tsx`

1. Nút **Save** hiện với mọi người; không có quyền thì chỉ nhận toast "Failed to save".
2. State khởi tạo có giá trị giả (`appId: "dwjh59ys"`, `name: "NexusHub Workspace"`); thiếu `activeWorkspaceId` thì form hiện dữ liệu giả, không báo lỗi.
3. Toast lỗi chung chung, không hiển thị message từ backend (400 sai tên xác nhận, 409 đã `DELETING`…).
4. Save luôn bật kể cả khi chưa sửa gì; không cảnh báo rời trang khi có thay đổi chưa lưu.
5. Validate tên: FE so sánh tên xác nhận phân biệt hoa thường, BE dùng `equalsIgnoreCase` → nên thống nhất. Tên rỗng bị BE bỏ qua im lặng.
6. Sau khi lưu tên/timezone, các nơi khác (sidebar workspace switcher, `auth-store`) không được cập nhật.

## 2. Quyết định (đã chốt 2026-11-16)

> Chốt: D1 = đồng bộ sang brand mặc định · D2 = làm thật · D3–D5 = Coming soon + khoá · D6 = làm, không gắn gói.

| # | Câu hỏi | Đề xuất |
|---|---|---|
| D1 | `customerFacingName` có còn cần khi đã có Settings › Brands? | **Giữ và đồng bộ sang brand mặc định** khi lưu (đổi tên brand mặc định nếu brand đó đang dùng tên cũ). Phương án khác: bỏ trường, trỏ link sang Brands. |
| D2 | Companies: làm thật hay ẩn? | Làm thật nếu Company đã hiện trong UI contact; nếu không thì ẩn. |
| D3 | Test workspace | **Ẩn** (gắn "Coming soon") – quá lớn so với giá trị. |
| D4 | Hide CSAT | **Ẩn** cho tới khi có tính năng CSAT. |
| D5 | Team mentions | **Ẩn**, hoặc làm luôn mention team rồi mới có cờ tắt (khối lượng lớn). |
| D6 | Attribution | Làm dòng "Powered by NexusHub" ở widget và footer email, có thể gắn với gói subscription (gói Free không được tắt). |

## 3. Kế hoạch theo giai đoạn

### Giai đoạn 1 — Sửa form General (chỉ FE, nhỏ)

- [x] Khoá form theo quyền: `canManage = OWNER || ADMIN` (khớp `WorkspaceAccessGuard.requireOwnerOrAdmin` ở BE; role tuỳ chỉnh có `settings:general` vẫn mở được tab nhưng chỉ xem). Không có quyền → input `disabled`, ẩn Save, hiện dòng thông báo chỉ xem.
- [x] Bỏ giá trị giả trong state khởi tạo; thiếu `activeWorkspaceId` → hiện màn lỗi.
- [x] Theo dõi `isDirty` (so với bản đã tải); Save chỉ bật khi có thay đổi; thêm nút Discard.
- [x] Cảnh báo `beforeunload` khi còn thay đổi chưa lưu.
- [x] Hiện message lỗi thật từ `ApiError` cho lưu và xoá (dùng `lib/action-error.ts` nếu phù hợp).
- [x] Validate tên: bắt buộc, trim, giới hạn độ dài; so khớp tên xác nhận xoá không phân biệt hoa thường cho giống BE.
- [x] Sau khi lưu: cập nhật tên/timezone trong `auth-store` và danh sách workspace để sidebar và `getActiveTenantTimezone()` nhận giá trị mới ngay.

**Nghiệm thu:** Member không quyền mở trang chỉ xem được; Admin sửa tên → sidebar đổi ngay không cần reload; lỗi backend hiện đúng nội dung.

### Giai đoạn 2 — Time zone dùng được thật

- [x] Dropdown đầy đủ múi giờ từ `Intl.supportedValuesOf("timeZone")`, có tìm kiếm (Ant Design `Select showSearch`), hiện offset UTC.
- [x] BE validate `ZoneId.of(timezone)` trong `updateWorkspaceSettings`, sai → 400.
- [x] `getActiveTenantTimezone()` ưu tiên giá trị vừa lưu (store cập nhật ở GĐ1).
- [x] Timezone workspace làm **mặc định** cho office hours của team inbox chưa đặt giờ (thay `Asia/Ho_Chi_Minh` hardcode); danh sách team inbox hiện `UTC` khi inbox chưa có timezone cho khớp fallback của `OfficeHoursEvaluator`.
- [ ] (Tuỳ chọn) Các job theo ngày ở backend (SLA, báo cáo định kỳ) đọc timezone tenant khi không có timezone riêng.

> Ghi chú: ICU của Chrome/Node trả tên cũ (Asia/Saigon…) → `utils/timezone.ts` đổi sang tên IANA hiện hành. BE chỉ nhận ID trong `ZoneId.getAvailableZoneIds()` (không nhận `+07:00`).

**Nghiệm thu:** Đổi timezone → Reports nhóm theo giờ mới ngay; tạo team inbox mới có sẵn timezone workspace.

### Giai đoạn 3 — Customer-facing name (theo D1)

- [x] `TenantService.updateWorkspaceSettings`: khi `customerFacingName` đổi, cập nhật tên brand mặc định (tôn trọng unique `uk_brand_tenant_name`, giới hạn `MAX_NAME_LENGTH`).
- [x] Chuỗi rỗng → dùng tên workspace.
- [ ] (Không làm) Đồng bộ sang Telegram — giữ nút đồng bộ tay ở Settings › Brands như khi đổi tên brand trực tiếp. ~~Đồng bộ sang Telegram nếu brand mặc định đang gắn bot (tái dùng luồng "đồng bộ brand lên Telegram" đã có).~~
- [x] Test: `TenantServiceTest` cho đồng bộ tên, trùng tên brand.

**Nghiệm thu:** Đổi customer-facing name → widget hiện tên mới.

### Giai đoạn 4 — Attribution (theo D6)

- [x] Widget: thêm footer "Powered by NexusHub" khi `showAttribution = true` (widget cần đọc cờ qua API config công khai theo App ID).
- [x] Email gửi đi (`notification-service`): chèn footer attribution khi bật.
- [ ] (Không làm — D6: không gắn gói) Nếu gắn với gói: thêm feature key trong `plan-features.ts` và kiểm tra entitlement ở BE khi tắt.

> Thực hiện: channel-service `TenantAttributionResolver` đọc cache `ws:config:{tenantId}` (hụt thì Feign), trả `showAttribution` trong `GET /public/widget/config/{channelId}`; `widget.js` vẽ footer. notification-service `EmailAttributionAppender` (cache 60s, Feign sang workspace-service) chèn footer trong `SmtpOutboundAdapter`; cần env `WORKSPACE_SERVICE_BASE_URL`.

**Nghiệm thu:** Tắt cờ → widget và email mới không còn dòng attribution.

### Giai đoạn 5 — Companies (theo D2)

- [x] `enableCompanies = false` → ẩn cột/trang Company trong Contacts và sidebar hội thoại.
- [x] **Chốt 2026-11-16: gắn Coming soon + khoá.** Widget/channel-service không có đường nào cập nhật company (SDK identify chỉ nhận tên/email), nên chưa có gì để chặn. Chỉ làm khi có tính năng widget identify kèm company và xác thực danh tính. ~~`preventCompanyUpdates = true` → API cập nhật contact từ widget/Messenger bỏ qua các trường company.~~
- [x] `contact-service` đọc cờ qua cache config tenant (Redis) hoặc Feign sang `workspace-service`.

> Thực hiện (enableCompanies): FE hook `useCompaniesEnabled` (`hooks/use-workspace-settings.ts`, General nạp lại cache khi lưu) ẩn mục Companies trong sidebar Contacts, trang /dashboard/companies hiện màn "đã tắt", ẩn cột/ô Company ở bảng contact, form tạo contact, chi tiết contact, sidebar inbox. BE `CompanyFeatureGuard` (cache 30s, Feign) chặn ghi /api/v1/companies/**, gắn company cho contact, tạo contact kèm companyId (403); import CSV bỏ qua cột company. Đọc vẫn cho phép.

### Giai đoạn 6 — Ẩn các tuỳ chọn chưa có nền tảng

- [x] Test workspace, Hide CSAT, Team mentions (theo D3–D5): gắn badge "Coming soon" + disable, hoặc ẩn hẳn khỏi form.
- [x] Giữ cột DB để không phải viết migration xoá.

## 4. Thứ tự đề xuất và ước lượng

| Thứ tự | Giai đoạn | Khối lượng |
|---|---|---|
| 1 | GĐ1 – Sửa form | Nhỏ (FE) |
| 2 | GĐ6 – Ẩn tuỳ chọn chưa có | Rất nhỏ |
| 3 | GĐ2 – Time zone | Vừa (FE + BE nhẹ) |
| 4 | GĐ3 – Customer-facing name | Nhỏ (BE) |
| 5 | GĐ4 – Attribution | Vừa (widget + notification) |
| 6 | GĐ5 – Companies | Vừa (contact-service + FE) |

## 5. File liên quan

- FE: `features/dashboard/settings/components/general-settings.tsx`, `services/workspace.service.ts`, `utils/timezone.ts`, `stores/auth-store`, `features/dashboard/settings/components/security/security-settings.tsx` (mẫu khoá quyền).
- BE workspace: `controller/TenantController.java`, `service/TenantService.java`, `service/BrandService.java`, `dto/request/UpdateWorkspaceSettingsRequest.java`, `model/Tenant.java`.
- Gateway: `api-gateway/.../config/ActionPermissionRegistry.java`.
- Khác: `identity-service/.../AuthenticationService.java` (đưa timezone vào dữ liệu đăng nhập), `contact-service` (Companies), `notification-service` (footer email), widget.
