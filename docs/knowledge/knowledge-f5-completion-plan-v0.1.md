# F5 — Hoàn thiện & gắn lại các trang phụ (kế hoạch chi tiết v0.1)

> **Trạng thái: ✅ Code xong (2026-08-22).** F5.1–F5.5 đã triển khai. `tsc --noEmit` sạch; dev server compile sạch; `curl` xác nhận `200` cho `/contents`, `/sources`, `/analytics`, `/gap-suggestions`. **Chưa chạy** N1–N12 bằng tay — cần bạn tự kiểm ở terminal web. Đây là giai đoạn cuối của v0.2 — sau khi bạn xác nhận N1–N12, toàn bộ v0.2 coi như hoàn thành (còn tồn đọng kiểm tra tay của F1–F4, xem §9).

> Chi tiết hoá **Giai đoạn F5** của `knowledge-feature-plan-v0.2.md` §7 — giai đoạn cuối của v0.2. Tiền đề: **F1–F4 đã code xong** (chờ kiểm tra tay). F5 không giới thiệu tính năng mới — dọn dẹp và khớp lại những gì F1–F4 cố ý để lại ("việc của F5" đã được nhắc tới 4 lần rải rác trong các tài liệu trước).
>
> Không cần ảnh UI cho giai đoạn này — mọi việc đều xác định được bằng cách đọc code hiện có, không có phần nào là "dựng UI mới từ mô tả".

---

## 1. F5 giải quyết cái gì

v0.2 §7 liệt kê 3 việc. Đọc code lộ ra **việc thứ 4** không có trong danh sách gốc nhưng phải ghi nhận:

| # | Việc | Nguồn |
|---|---|---|
| 1 | Gắn Analytics / Gap suggestions vào IA mới | v0.2 §7 |
| 2 | Rà lại Saved views + Bulk actions theo ma trận kênh | v0.2 §7 |
| 3 | Rà quyền: mọi mục điều hướng đúng permission key | v0.2 §7 |
| 4 | **Phát hiện mới:** không có bất kỳ tầng nào (gateway, `knowledge-service`) enforce quyền ở mức hành động cụ thể — chỉ enforce ở mức "có được vào module Knowledge hay không" | Đọc code 2026-08-22, §2.4 |

---

## 2. Hiện trạng thật (đọc code 2026-08-22)

### 2.1. Analytics/Gap suggestions vẫn là 2 nút rời

`knowledge-page.tsx` có 2 nút "Analytics"/"Gap suggestions" ở thanh công cụ trang Content, gate đúng bằng `view_analytics`/`manage_content`. Sidebar (F1) không có mục nào dẫn tới 2 trang này — đúng như v0.2 mô tả, chưa "gắn vào IA mới".

### 2.2. Bulk actions: 2 hành động kênh đã có ở backend, **thiếu hoàn toàn ở UI**

`BulkActionType` (frontend) đã khai đủ `"SET_FIN_ENABLED" | "SET_COPILOT_ENABLED"` (B0.4, xác nhận chạy được ở T3 — `knowledge-b0-index-sync-fix-plan-v0.1.md` §9), `BulkContentActionRequest` đã có `channelValue?: boolean`. Nhưng đọc `bulk-action-toolbar.tsx` toàn bộ: menu chỉ có **Publish / Archive / Move / Delete** — không một dòng nào gọi `SET_FIN_ENABLED`/`SET_COPILOT_ENABLED`. Backend đã sẵn sàng từ B0, UI chưa từng nối vào.

**Về "phải tuân ma trận §2" (yêu cầu của v0.2 cho mục này):** đọc lại ma trận kênh × loại — chỉ `helpcenterEnabled` bị giới hạn theo `type` (chỉ `PUBLIC_ARTICLE`). `finEnabled`/`copilotEnabled` áp dụng cho **mọi** loại nội dung, không có ràng buộc ma trận nào. Vì vậy 2 bulk action còn thiếu (Fin/Copilot) **không có gì để vi phạm ma trận** — lo ngại của v0.2 chỉ thật sự áp dụng nếu sau này có `SET_HELPCENTER_ENABLED` (chưa tồn tại ở backend, không thêm ở F5 — xem §8).

### 2.3. Saved views không lưu được 2 filter mới của F2

`toFilterJson`/`fromFilterJson` (`saved-views-dropdown.tsx`) chỉ serialize `q/type/status/finEnabled/locale`. F2 thêm `copilotEnabled`/`helpcenterEnabled` như filter **âm thầm qua URL** (không có trong `ContentFiltersValue`, không có dropdown) — đúng như F2 đã tự ghi nhận: *"không phơi thành dropdown ở ContentFilters — việc đó thuộc F5"* (`knowledge-f2-sources-tabs-plan-v0.1.md` §5 F2.6). Saved views tự nhiên cũng thiếu 2 field này vì chúng chưa từng là 1 phần của `ContentFiltersValue`.

### 2.4. Phát hiện quan trọng nhất: **không có tầng nào enforce quyền theo hành động cụ thể**

Đọc `AuthorizationFilter.java` (api-gateway) đầy đủ: cơ chế thẩm quyền duy nhất là **kiểm tra module** — map path `/api/v1/knowledge/*` → module key `"knowledge"`, chỉ chặn khi `access ∈ {NONE, OFF}` cho **cả module**. Không có logic nào đọc path cụ thể (`/sources`, `/folders`, `/contents/{id}/publish`...) để so với permission key cụ thể (`manage_sources`, `manage_folders`, `publish_articles`...).

Đọc `knowledge-service/src/main/java/` toàn bộ: **0 kết quả** cho `@PreAuthorize`/`hasPermission`/`hasAuthority`. Không service nào tự kiểm tra quyền hành động.

**Xác nhận đây không phải lỗi riêng của Knowledge**: `contact-service`, `conversation-service`, `taxonomy-service` cũng **0 kết quả** tương tự — đây là đặc điểm kiến trúc **toàn nền tảng** (gateway chỉ gác ở mức module, mọi granularity còn lại là quy ước UI), không phải khoảng trống riêng của feature này.

**Hệ quả cụ thể:** một tài khoản chỉ có `knowledge:draft_articles` (không có `manage_sources`/`manage_folders`/`delete_content`/`publish_articles`) — miễn còn quyền vào module Knowledge — **gọi thẳng API vẫn xoá được source, xoá được folder, publish được bài, bulk-delete được content**, bất kể 8 permission key trên UI đang chặn nút bấm tương ứng. Toàn bộ hàng rào phân quyền chi tiết hôm nay là **quy ước hiển thị**, không phải hàng rào thật.

**Không sửa ở F5.** Đây là một sáng kiến bảo mật xuyên nền tảng (đụng mọi service, không riêng `knowledge-service`), vượt xa phạm vi "gắn lại các trang phụ của Knowledge Hub". Ghi nhận tường minh để không ai tưởng nhầm 8 permission key đang thật sự chặn ở tầng server.

---

## 3. Quyết định thiết kế

| # | Vấn đề | Quyết định | Lý do |
|---|---|---|---|
| D1 | Analytics/Gap suggestions gắn vào đâu trong sidebar | Nhóm mới **"Insights"** trong sidebar (dưới nhóm Content, trên Help Center), đúng khuôn nhãn nhóm "Content" đã có ở F1 | 2 mục cùng bản chất "công cụ nhìn lại dữ liệu", tách khỏi Content (nội dung) và Sources (nguồn) cho rõ; dùng lại đúng pattern nhãn nhóm đã có, không phát minh kiểu mới |
| D2 | 2 nút "Analytics"/"Gap suggestions" trên trang Content | **Gỡ bỏ** sau khi vào sidebar | Đúng tiền lệ D10 của F1 (gỡ nút "Sources" trùng lặp khi Sources đã lên sidebar) |
| D3 | Quyền xem mục "Insights" ở sidebar | Hiện nếu có **bất kỳ quyền nào trong 2**: `view_analytics` HOẶC `manage_content` (Gap suggestions dùng `manage_content`). Từng mục con (Analytics/Gap suggestions) vẫn tự ẩn/hiện theo đúng key riêng | Nhóm hiện ra nếu có ít nhất 1 mục con xem được — giữ đúng khuôn permission granularity đã có, không gộp thành 1 key mới |
| D4 | Bulk Fin/Copilot đặt trong menu thế nào | Submenu lồng (antd `children`): "Fin AI" → Enable/Disable, "Copilot" → Enable/Disable — thay vì 4 mục phẳng | `MenuProps["items"]` hỗ trợ `children` sẵn, gọn hơn liệt kê phẳng 4 dòng |
| D5 | Gate quyền cho 2 bulk action mới | `knowledge:draft_articles` — **cùng key** đang gate 3 switch kênh trong `content-metadata-panel.tsx` (qua `editableFields = canDraft && !isArchived`) | Bulk toggle kênh về bản chất là chính hành động switch đó, làm hàng loạt — phải cùng ngưỡng quyền với làm từng cái một, không tạo ra đường tắt quyền thấp hơn |
| D6 | Cảnh báo B1.0 (bật Fin trên nội dung nội bộ) có áp dụng cho bulk không | **Có**, nhưng đơn giản hoá: cảnh báo **luôn hiện** mỗi khi bulk-enable Fin (không kiểm tra type từng dòng đã chọn) | `selectedIds` chỉ là mảng ID, không mang `type` — dòng đã chọn có thể nằm ở trang khác chưa tải vào bộ nhớ. Muốn chính xác tuyệt đối cần đổi cách `ContentTable` truyền dữ liệu chọn (nằm ngoài phạm vi dọn dẹp của F5). Hiện cảnh báo dư (khi toàn bộ dòng chọn đều là Public article) an toàn hơn bỏ sót |
| D7 | Mở rộng `ContentFiltersValue` thêm 2 field mới | Có — `copilotEnabled`/`helpcenterEnabled`, cùng khuôn chuỗi `"ANY"/"true"/"false"` như `finEnabled` đã dùng | Nhất quán kiểu dữ liệu, không cần đổi cách `ContentFilters` component xử lý dropdown |
| D8 | Sau khi có dropdown thật, còn giữ cơ chế "lọc âm thầm qua URL" của F2 không | **Không** — gộp vào `ContentFiltersValue`, seed từ URL đúng 1 chỗ (giống `type`/`finEnabled` đã seed) thay vì 2 hệ thống song song (`filters` + `channelFilter`) | 2 hệ thống lọc song song là nợ kỹ thuật F2 cố ý để lại đúng cho F5 dọn — không có lý do giữ cả 2 sau khi dropdown đã tồn tại |
| D9 | Nới quyền xem mục "Sources" ở sidebar | **Có** — đổi từ chỉ `manage_sources` sang `canViewContent \|\| manage_sources` (`canViewContent` = `manage_content \|\| draft_articles \|\| publish_articles`, đã định nghĩa sẵn trong sidebar) | Đúng ý đồ backend đã ghi rõ trong comment `KnowledgeStatsController.java`: *"ai vào được Knowledge Hub thì thấy được số đếm"* — F1/F2 cố ý giữ nguyên `manage_sources`-only và để F5 quyết định lại (F1 D11, F2 D11) |
| D10 | CTA/hành động **bên trong** trang Sources có đổi theo D9 không | **Không** — `canAddContent`/`canManageSources` ở `sources-page.tsx` giữ nguyên, mỗi CTA vẫn đúng key hành động của nó | D9 chỉ nới **tầm nhìn** (xem số đếm), không nới **quyền hành động** (tạo/sync/xoá source vẫn cần đúng `manage_sources`) |
| D11 | Phát hiện §2.4 (thiếu enforce backend) | **Ghi nhận, không sửa** | Ngoài phạm vi 1 feature — xem lý do đầy đủ ở §2.4 |
| D12 | Có thêm `SET_HELPCENTER_ENABLED` vào bulk action không | **Không** | Backend chưa có enum này — thêm đòi hỏi sửa `BulkActionType` (Java enum) và đối mặt đúng bẫy v0.2 §8 đã cảnh báo nhiều lần (`ALTER TABLE` tay cho cột enum có dữ liệu). Không nằm trong yêu cầu gốc của v0.2 §7, không tự ý mở rộng |

---

## 4. Kiến trúc đích

### 4.1. Sidebar sau F5

```
Sources                    (gate: canViewContent || manage_sources — D9)
CONTENT
  Articles + folder tree   (gate: canViewContent, không đổi)
INSIGHTS                   (gate: view_analytics || manage_content — D3)
  Analytics                (gate: view_analytics)
  Gap suggestions          (gate: manage_content)
Help Center                (disabled, "Coming soon" — không đổi từ F1)
```

### 4.2. `ContentFiltersValue` sau F5

```
search, type, status, finEnabled, copilotEnabled, helpcenterEnabled, locale
```
2 field mới cùng khuôn `"ANY"/"true"/"false"` như `finEnabled`. `content-filters.tsx` thêm 2 `FilterDropdown` mới ("Copilot", "Help Center"), nhãn/option y hệt "Fin AI" đã có.

### 4.3. Luồng dữ liệu Content page sau F5 (thay cho D8)

`knowledge-page.tsx` seed **toàn bộ** `filters` (kể cả 2 field mới) từ URL lúc mount trong **1** initializer duy nhất — xoá state `channelFilter` riêng biệt mà F2 tạm dùng. `loadContents()` đọc `filters.copilotEnabled`/`filters.helpcenterEnabled` giống hệt cách đang đọc `filters.finEnabled`.

### 4.4. Bulk action menu sau F5

```
Publish (publish_articles)
Archive
Move to folder… 
Fin AI ▸
  Enable   (draft_articles, D6 cảnh báo nếu enable)
  Disable  (draft_articles)
Copilot ▸
  Enable   (draft_articles)
  Disable  (draft_articles)
──────────
Delete (delete_content)
```

---

## 5. WBS

### F5.1 — Gắn Analytics/Gap suggestions vào sidebar
Thêm nhóm "Insights" vào `knowledge-nav-sidebar.tsx` theo §4.1. Gỡ 2 nút khỏi `knowledge-page.tsx` (D2).
**Xong khi:** 2 trang truy cập được từ sidebar, không còn nút trùng lặp trên Content.

### F5.2 — Nới quyền xem Sources
Đổi điều kiện `canViewSources` trong `knowledge-nav-sidebar.tsx` theo D9. Không đụng gì trong `sources-page.tsx`/`manage-sources-page.tsx` (D10).
**Xong khi:** tài khoản chỉ có `draft_articles` (không có `manage_sources`) thấy được mục Sources và xem số đếm, nhưng không thấy CTA tạo/sync/manage (vẫn đúng `manage_sources` như trước).

### F5.3 — Mở rộng filter Copilot/Help Center
Thêm 2 field vào `ContentFiltersValue` + `DEFAULT_CONTENT_FILTERS` (`content-filters.tsx`), thêm 2 dropdown UI. Xoá `channelFilter` state riêng trong `knowledge-page.tsx`, gộp seed URL vào 1 initializer duy nhất cho `filters` (D8/§4.3). Cập nhật `toFilterJson`/`fromFilterJson` (`saved-views-dropdown.tsx`) thêm 2 field.
**Bẫy:** khi gộp lại initializer, phải giữ đúng logic validate `type` hiện có (chỉ nhận 3 giá trị hợp lệ) — không quên khi viết lại.
**Xong khi:** dropdown Copilot/Help Center lọc đúng; Saved view lưu kèm 2 filter mới và áp dụng lại đúng khi chọn; deep-link từ Sources (F2) vẫn hoạt động y hệt trước (hồi quy).

### F5.4 — Bulk action Fin/Copilot
Thêm submenu theo §4.4 vào `bulk-action-toolbar.tsx`. Mở rộng `run()` nhận thêm `channelValue`. Thêm `Modal.confirm` cảnh báo (D6) trước khi gọi API khi enable Fin.
**Xong khi:** bulk enable/disable Fin/Copilot chạy đúng trên nhiều dòng chọn, kết quả succeeded/failed hiển thị qua `reportResult()` có sẵn (không viết lại).

### F5.5 — Rà quyền tổng thể (đối chiếu bảng)
Đối chiếu toàn bộ 8 permission key đã dùng (bảng dưới) với `PermissionRegistry.java` — đã xác nhận khớp 100%, không có key sai/thừa. Xác nhận không còn nút/mục điều hướng nào thiếu gate sau F5.1–F5.4.

| Key | Dùng ở đâu | Đúng phạm vi? |
|---|---|---|
| `manage_content` | +New content, Add article (Sources), Gap suggestions, nhóm Content | ✅ |
| `draft_articles` | Editor (sửa field), nhóm Content, **bulk Fin/Copilot mới (D5)** | ✅ |
| `publish_articles` | Editor (Publish/Archive), bulk Publish, nhóm Content | ✅ |
| `delete_content` | Bulk Delete | ✅ |
| `manage_folders` | Sidebar tạo/sửa/xoá/move folder | ✅ |
| `manage_sources` | +New content (nhánh nguồn ngoài), Sources CTA, Manage sources, **sidebar Sources (nới ở D9)** | ✅ |
| `view_analytics` | Analytics (nút cũ + sidebar mới) | ✅ |
| `saved_views` | Saved views dropdown | ✅ |

### F5.6 — Rà lại theo checklist
Xem §6.

---

## 6. Kịch bản nghiệm thu

| # | Kịch bản | Kỳ vọng |
|---|---|---|
| N1 | Mở sidebar, tài khoản đủ mọi quyền | Thấy nhóm "Insights" với 2 mục |
| N2 | Bấm Analytics/Gap suggestions từ sidebar | Vào đúng trang, hành vi cũ giữ nguyên (hồi quy) |
| N3 | Vào trang Content | Không còn 2 nút "Analytics"/"Gap suggestions" trên thanh công cụ |
| N4 | Tài khoản chỉ có `draft_articles` | Thấy mục Sources ở sidebar (mới — D9), xem được số đếm; vào Sources không thấy CTA "Add article"/"Sync or Import" (vẫn đúng `manage_sources`/`manage_content` riêng — D10) |
| N5 | Tài khoản không có `view_analytics` lẫn `manage_content` | Không thấy nhóm "Insights" (ẩn hẳn nhóm, không phải hiện nhóm rỗng) |
| N6 | Lọc Content theo dropdown "Copilot" = Enabled | Danh sách đúng lọc `copilotEnabled=true` |
| N7 | Lưu 1 saved view có cả 4 filter (type + fin + copilot + helpcenter) | Áp dụng lại đúng đủ 4, không rơi field nào |
| N8 | Từ Sources, bấm dòng "Snippets" ở tab Copilot (deep-link F2) | Vẫn lọc đúng như trước (hồi quy — không vỡ vì đổi cách seed URL) |
| N9 | Bulk chọn 5 content, bấm Fin AI → Enable | Cả 5 (hoặc số hợp lệ) chuyển `finEnabled=true`, `reportResult` hiện đúng succeeded/failed |
| N10 | Bulk enable Fin | Luôn hiện `Modal.confirm` cảnh báo B1.0 trước khi chạy, kể cả khi mọi dòng chọn đều là Public article (D6 chấp nhận cảnh báo dư) |
| N11 | Bulk Disable Fin/Copilot | **Không** hiện cảnh báo (chỉ cảnh báo lúc BẬT, đúng B1.0 — *"cảnh báo rõ khi BẬT"*) |
| N12 | Tài khoản chỉ có `manage_content` (không `draft_articles`) | Không thấy submenu Fin AI/Copilot trong bulk action (D5) |

---

## 7. Rủi ro

| # | Rủi ro | Mức | Cách phòng |
|---|---|---|---|
| R1 | Gộp lại `filters` initializer (F5.3) vô tình phá logic validate `type` deep-link đã có từ F2 | Trung bình | N8 kiểm tra trực tiếp đường deep-link cũ |
| R2 | Cảnh báo bulk Fin (D6) gây khó chịu nếu người dùng bulk-enable thường xuyên trên toàn Public article | Thấp, đã cân nhắc | Chấp nhận theo D6 — an toàn hơn bỏ sót; có thể tinh chỉnh sau nếu người dùng phàn nàn |
| R3 | Người đọc tài liệu này hiểu nhầm §2.4 là "đã sửa" | Thấp nhưng hậu quả cao nếu hiểu nhầm (tưởng có hàng rào bảo mật không có thật) | Đã viết rõ "Ghi nhận, không sửa" ngay dưới phát hiện, không để mập mờ |
| R4 | Nới quyền Sources (D9) có thể lộ số liệu nội bộ (bao nhiêu Internal article, Snippet) cho vai trò rộng hơn dự kiến | Thấp — đây đúng là số đếm, không phải nội dung; và đúng ý đồ đã ghi trong code backend | Nếu người dùng không đồng ý, đảo D9 chỉ tốn sửa 1 điều kiện |

---

## 8. Ranh giới — F5 **không** làm

- **Không** thêm enforce quyền ở tầng backend (§2.4/D11) — ngoài phạm vi 1 feature, cần một sáng kiến riêng xuyên nền tảng.
- **Không** thêm `SET_HELPCENTER_ENABLED` vào bulk action (D12) — backend chưa có, không tự ý mở rộng enum.
- **Không** đụng Connector OAuth, Salesforce/Freshdesk, Past conversations, Help Center admin — vẫn thuộc Giai đoạn X đã hoãn có chủ đích từ v0.2 §3/§7, F5 không phải chỗ để mở lại.
- **Không** đổi Scheduling, toolbar Markdown, Khối Data — F4 đã xong, F5 không lùi lại sửa.

---

## 9. Bước tiếp theo

F5 là giai đoạn cuối của WBS v0.2 (§7). Sau khi F5 xong và kiểm tra tay đầy đủ N1–N12 (cùng N1–N15 của F1, N1–N14 của F2, N1–N11 của F3, N1–N12 của F4 còn tồn đọng), **toàn bộ v0.2 hoàn thành**. Bước kế tiếp thật sự nằm ngoài phạm vi v0.2:
1. Nếu người dùng có 6 ảnh Intercom gốc, nên đối chiếu lại toàn bộ IA đã dựng (F1–F3) một lượt trước khi công bố xong — nhiều quyết định bố cục trong quá trình này là suy luận có cơ sở, chưa từng đối chiếu ảnh thật.
2. Giai đoạn X (đã hoãn có chủ đích, không lên lịch): Connector OAuth, Salesforce/Freshdesk, Past conversations cho Copilot, Help Center admin thật.
3. §2.4 (thiếu enforce quyền tầng backend) đáng để nêu thành một sáng kiến riêng nếu đội ngũ coi đây là rủi ro cần đóng — không phải việc của Knowledge Hub một mình.
