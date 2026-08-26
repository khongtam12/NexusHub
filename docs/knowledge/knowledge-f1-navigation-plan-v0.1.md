# F1 — Bộ khung điều hướng Knowledge Hub (kế hoạch chi tiết v0.1)

> **Trạng thái: ✅ Xong (2026-08-22).** Code F1.1–F1.5 hoàn tất. `tsc --noEmit` và `eslint` sạch trên toàn bộ file đụng tới; `curl` trên stack Docker thật xác nhận redirect/route/permission-gating đúng thiết kế. Từ phiên này, việc kiểm tra UI tương tác thật (click-through N5–N15) do người dùng tự chạy ở terminal web — không dùng browser automation cho việc này nữa (quyết định 2026-08-22). Người dùng đã tự kiểm tra và xác nhận F1 chạy đúng.

> Chi tiết hoá **Giai đoạn F1** của `knowledge-feature-plan-v0.2.md` §7. Tiền đề: **B0 và B1 đã xong, có hồi quy sống** (B0 §9, B1 §13) — 3 cờ kênh đã điều khiển thật, API đếm nội dung đã có, `effective_from/to` đã lọc đúng.
>
> Mọi mô tả hiện trạng dưới đây đến từ **đọc code thật ngày 2026-08-22**, không suy đoán. Tài liệu này **không chứa code** theo yêu cầu — chỉ nêu file, hành vi, tiêu chí xong.

---

## 1. F1 giải quyết cái gì

v0.2 §5.1 liệt kê 5 khoảng cách thuần frontend. F1 chỉ lấy **3 khoảng cách về khung điều hướng**, để lại phần nội dung cho F2/F3/F4:

| Khoảng cách (v0.2 §5.1) | F1 xử lý? |
|---|---|
| 1. Màn hình mặc định phải là Sources | ✅ Có |
| 3. Sidebar thiếu điều hướng cấp cao + thiếu Move folder | ✅ Có |
| 2. Trang Sources 4 tab theo kênh | ❌ F2 |
| 4. Hợp nhất luồng New content | ❌ F3 |
| 5. Editor thiếu toolbar + khối Details | ❌ F4 |

**Định nghĩa "xong F1":** người dùng vào `/dashboard/knowledge` thấy đúng khung điều hướng của ảnh 3 (Sources · Content > Articles + cây folder · Help Center disabled), điều hướng qua lại giữa mọi trang Knowledge mà **sidebar luôn hiện diện và không nhảy layout**, và **Move folder chạy thật**. Nội dung bên phải mỗi trang vẫn là giao diện cũ — đó là chủ ý.

---

## 2. Hiện trạng thật (đọc code 2026-08-22)

### 2.1. Phát hiện quan trọng nhất: sidebar **không nằm ở layout**

`app/dashboard/knowledge/layout.tsx` hiện chỉ bọc `CrmAntdProvider` — **không có sidebar**. `KnowledgeNavSidebar` được render **bên trong** `features/dashboard/knowledge/knowledge-page.tsx` (dòng 66), tức chỉ trang "All content" mới có sidebar.

Hệ quả đo được ngay hôm nay:

| Route | Có sidebar? |
|---|---|
| `/dashboard/knowledge` (All content) | ✅ |
| `/dashboard/knowledge/sources` | ❌ |
| `/dashboard/knowledge/analytics` | ❌ |
| `/dashboard/knowledge/gap-suggestions` | ❌ |
| `/dashboard/knowledge/contents/[id]` (editor) | ❌ |

4/5 trang không có khung điều hướng. Đó là lý do 3 trang kia phải tự mọc **nút mũi tên quay lại** (`sources-page.tsx:162`, `analytics-page.tsx:83`, `gap-suggestions-page.tsx:92`) — một dấu hiệu cổ điển của việc thiếu tầng layout. F1 phải hoist sidebar lên layout **trước** mọi việc khác; không làm bước này thì mọi mục còn lại chỉ sửa được đúng 1 trang.

### 2.2. Sidebar hiện có gì / thiếu gì

`components/crm/knowledge-nav-sidebar.tsx`:

| Hạng mục | Trạng thái thật |
|---|---|
| Cây folder (antd `Tree`, dựng client-side từ BFS) | ✅ Chạy tốt |
| Tạo root folder / sub-folder, đổi tên, xoá | ✅ Chạy tốt, có kiểm tra quyền `knowledge:manage_folders` |
| Chọn folder → lọc content | ✅ Qua query `?folderId=` |
| Mục điều hướng cấp cao | ❌ Chỉ có đúng 1 link "All content" ở đầu |
| **Move folder** | ⚠️ **Dở dang** — xem 2.3 |

### 2.3. Move folder dở dang ở đúng 3 điểm

`FolderModalState` (dòng 43-47) đã khai mode `"move"`, và tiêu đề modal (dòng 184-191) đã có nhánh `"Move folder"`. Nhưng:

1. `submitModal()` (dòng 77-95) chỉ có nhánh `create` và `rename` — chọn mode `move` thì bấm OK **không làm gì**, chỉ đóng modal và reload.
2. `menuFor()` (dòng 117-122) **không có mục "Move"** — không có cách nào mở modal ở mode này.
3. Thân modal luôn là ô `Input` tên folder, và `okButtonProps.disabled` phụ thuộc `nameInput.trim()`. Nghĩa là kể cả có mở được mode `move`, nút OK sẽ **luôn bị disable** vì không ai nhập tên khi đang di chuyển. → Đây là cái bẫy phải xử lý, không phải chỉ "thêm một nhánh if".

Backend thì **đã sẵn sàng từ lâu**: `KnowledgeFolderService.moveFolder()` xử lý đủ tính lại `depth` cho cả cây con, chặn move vào chính mình, chặn move vào hậu duệ, chặn vượt `MAX_DEPTH = 10`, và **từ chối cả thao tác** thay vì move một phần. Service frontend `knowledgeFolderService.moveFolder()` cũng đã có. Chỉ thiếu UI.

### 2.4. Sơ đồ route hiện tại

| Route | File trang | Component |
|---|---|---|
| `/dashboard/knowledge` | `app/.../knowledge/page.tsx` | `KnowledgePage` (All content) |
| `/dashboard/knowledge/sources` | `app/.../sources/page.tsx` | `SourcesPage` |
| `/dashboard/knowledge/analytics` | `app/.../analytics/page.tsx` | `AnalyticsPage` |
| `/dashboard/knowledge/gap-suggestions` | `app/.../gap-suggestions/page.tsx` | `GapSuggestionsPage` |
| `/dashboard/knowledge/contents/[id]` | `app/.../contents/[id]/page.tsx` | `ContentEditorPage` |

Chú ý: **`/dashboard/knowledge/contents` (không có `[id]`) hiện chưa tồn tại** — thư mục `contents/` chỉ chứa `[id]/`. Đây chính là chỗ trống để trang Content dọn vào.

### 2.5. Điều kiện kỹ thuật đã xác nhận

| Điều | Giá trị thật |
|---|---|
| Next.js | 16.2.10 (App Router) — `searchParams` trong server component là **Promise, phải await** |
| React | 19.2.4 |
| antd | 6.6.1 — có `TreeSelect`, dùng được cho picker Move |
| Shell ngoài | `DashboardShell` đã bọc sẵn sidebar chính + `DashboardFrame`; layout Knowledge nằm **bên trong** frame đó |
| Tiền lệ layout 2 cột | `features/dashboard/settings/settings-layout.tsx` — bọc `Suspense` quanh sidebar (vì sidebar đọc `useSearchParams`) + slot phải cuộn riêng. **F1 nên bám đúng khuôn này**, không phát minh khuôn mới |
| Permission key có sẵn | `manage_content`, `draft_articles`, `publish_articles`, `delete_content`, `manage_folders`, `manage_sources`, `view_analytics`, `saved_views` |

---

## 3. Quyết định thiết kế (chốt trước khi code)

| # | Vấn đề | Quyết định | Lý do |
|---|---|---|---|
| D1 | Đặt sidebar ở đâu | Ở `app/dashboard/knowledge/layout.tsx`, qua một component shell 2 cột mới, bám khuôn `SettingsLayout` | Một chỗ duy nhất; gỡ được cả 3 nút "mũi tên quay lại" đang mọc rải rác |
| D2 | Editor có sidebar không | **Không.** Editor giữ toàn bộ bề rộng | Giữ đúng hành vi hiện tại (ít rủi ro nhất), và F4 sẽ nhồi thêm panel phải — bóp thêm 240px nữa là hỏng |
| D3 | Cách loại trừ editor khỏi shell | Shell là client component, khai **một hằng số danh sách route full-width** và tự bỏ qua sidebar khi khớp | Rẻ hơn Route Group (`(nav)/…`) vốn phải di chuyển 4 thư mục và tách `contents` ra 2 nhóm — dễ nhầm hơn nhiều so với một hằng số đọc được |
| D4 | Trang "All content" chuyển đi đâu | `/dashboard/knowledge/contents` | Đúng nhánh `Content > Articles` của IA §6.1; thư mục đã tồn tại sẵn |
| D5 | `/dashboard/knowledge` trần | **Redirect server-side** sang `/dashboard/knowledge/sources` | Đổi màn hình mặc định đúng v0.2 §6.1, không để 404 (rủi ro #4 của v0.2) |
| D6 | `/dashboard/knowledge?folderId=X` (bookmark cũ) | **Redirect server-side** sang `/dashboard/knowledge/contents?folderId=X`, **giữ nguyên query** | Bookmark có folderId thể hiện ý định "xem nội dung folder này" — ném về Sources là phá ý định người dùng |
| D7 | Redirect có xét quyền không | **Không.** Luôn về Sources; trang Sources tự lo trạng thái rỗng/không quyền | Permission nằm ở store phía client, server component không đọc được. Rà quyền tổng thể đã được xếp vào F5 |
| D8 | Move folder — cơ chế chọn đích | `TreeSelect` trong modal, có mục **"Root (no parent)"**, ẩn chính folder đó + toàn bộ hậu duệ | Backend đã chặn 2 trường hợp này bằng lỗi 400; UI không nên mời người dùng bấm vào thứ chắc chắn lỗi |
| D9 | Kéo-thả folder trên cây | **Không làm ở F1** | Dễ move nhầm bằng một cú trượt chuột, cần confirm + undo mới an toàn. Menu "Move" đủ hoàn thành mục tiêu F1 |
| D10 | Nút "Sources" trên thanh nút trang Content | **Gỡ bỏ** | Sau F1 nó trùng lặp với mục cấp cao ở sidebar |
| D11 | Nút "Analytics" / "Gap suggestions" | **Giữ nguyên vị trí cũ ở F1** | v0.2 xếp việc gắn 2 trang này vào IA mới cho F5. F1 không lấn sang |
| D12 | Mục "Help Center" ở sidebar | Hiện diện, **disable**, nhãn "Coming soon", không có href | Quyết định #3 của v0.2 §3. Không nhầm với route public `/help/[tenantId]` đã tồn tại — đó là trang cho khách, không phải trang quản trị |

---

## 4. Kiến trúc đích sau F1

### 4.1. Sơ đồ route

| Route | Sau F1 |
|---|---|
| `/dashboard/knowledge` | Redirect → `/sources` (hoặc → `/contents?folderId=…` nếu có query folderId) |
| `/dashboard/knowledge/sources` | **Màn hình mặc định.** Nội dung vẫn là bảng phẳng cũ (F2 sẽ thay bằng 4 tab) |
| `/dashboard/knowledge/contents` | Trang "All content" chuyển từ route cũ sang, giữ nguyên toàn bộ chức năng |
| `/dashboard/knowledge/contents?folderId=…` | Content đã lọc theo folder |
| `/dashboard/knowledge/contents/[id]` | Editor — **full-width, không sidebar** |
| `/dashboard/knowledge/analytics` | Không đổi nội dung, **được thêm sidebar** |
| `/dashboard/knowledge/gap-suggestions` | Không đổi nội dung, **được thêm sidebar** |

### 4.2. Cấu trúc sidebar đích

```
KNOWLEDGE
├─ Sources                         → /dashboard/knowledge/sources
├─ CONTENT                          (nhãn nhóm, không bấm được)
│  └─ Articles                     → /dashboard/knowledge/contents
│     ├─ <folder>                  → /dashboard/knowledge/contents?folderId=…
│     │  └─ <sub-folder>            (tối đa 10 cấp — backend enforce)
│     └─ …
└─ Help Center                      (disabled · "Coming soon")
```

Quy tắc trạng thái active:

| Mục | Active khi |
|---|---|
| Sources | pathname bắt đầu bằng `/dashboard/knowledge/sources` |
| Articles | pathname là `/dashboard/knowledge/contents` **và không có** `folderId` |
| Node folder | `folderId` trong query khớp id node |
| Help Center | không bao giờ (disabled) |

Quy tắc hiển thị theo quyền:

| Mục | Điều kiện hiện |
|---|---|
| Sources | `knowledge:manage_sources` |
| Nhóm Content + Articles + cây folder | có **bất kỳ** quyền nào trong `manage_content` / `draft_articles` / `publish_articles` |
| Nút "+" tạo folder, menu chuột phải (New sub-folder / Rename / **Move** / Delete) | `knowledge:manage_folders` (đã có sẵn, giữ nguyên) |
| Help Center | luôn hiện (disabled) |

---

## 5. WBS — F1 chia 6 hạng mục

Thứ tự bắt buộc: **F1.1 phải xong trước F1.2–F1.4.** Ba mục sau độc lập với nhau.

### F1.1 — Dựng shell 2 cột, hoist sidebar lên layout

| Mục | Nội dung |
|---|---|
| **Việc** | Tạo component shell 2 cột (sidebar trái cố định + slot phải cuộn riêng), bọc `Suspense` quanh sidebar theo đúng khuôn `SettingsLayout`. Gắn vào `app/dashboard/knowledge/layout.tsx` bên trong `CrmAntdProvider`. Khai hằng số route full-width để editor không có sidebar. |
| **File đụng tới** | `app/dashboard/knowledge/layout.tsx` (sửa) · component shell mới trong `features/dashboard/knowledge/` · `features/dashboard/knowledge/knowledge-page.tsx` (gỡ render sidebar cục bộ + gỡ `flex h-full` bao ngoài) |
| **Bẫy đã biết** | `KnowledgeNavSidebar` gọi `useSearchParams()` → **bắt buộc** nằm trong `Suspense`, nếu không Next 16 sẽ lỗi lúc build tĩnh. `SettingsLayout` đã có tiền lệ với fallback là một div rỗng đúng bề rộng — chống nhảy layout. |
| **Xong khi** | Sources / Content / Analytics / Gap suggestions đều hiện sidebar, cùng một bề rộng, không nhảy khi chuyển trang. Editor vẫn full-width. Không còn 2 sidebar chồng nhau ở trang Content. |

### F1.2 — Chuyển trang Content sang `/contents` + redirect route cũ

| Mục | Nội dung |
|---|---|
| **Việc** | Tạo trang mới ở `app/dashboard/knowledge/contents/page.tsx` render `KnowledgePage` (giữ `Suspense` như hiện tại). Đổi `app/dashboard/knowledge/page.tsx` thành **server component chỉ làm redirect**: await `searchParams`; có `folderId` → `/contents?folderId=…`; không có → `/sources`. |
| **File đụng tới** | `app/dashboard/knowledge/contents/page.tsx` (mới) · `app/dashboard/knowledge/page.tsx` (viết lại) |
| **Bẫy đã biết** | Next 16: `searchParams` là **Promise** — quên `await` sẽ ra object rỗng và mọi bookmark folder đều rơi về Sources, im lặng, không báo lỗi. Đây là lỗi khó phát hiện nhất của cả F1. |
| **Xong khi** | Ba đường vào đều đúng: `/dashboard/knowledge` → Sources · `/dashboard/knowledge?folderId=X` → Content lọc đúng folder X · `/dashboard/knowledge/contents` → All content. Không route nào 404. |

### F1.3 — Dựng lại sidebar theo IA đích

| Mục | Nội dung |
|---|---|
| **Việc** | Thay khối header "All content" hiện tại bằng 3 nhóm §4.2: mục **Sources**; nhãn nhóm **CONTENT** + item **Articles** (nút "+" tạo root folder chuyển về cạnh Articles) + cây folder thụt vào dưới Articles; mục **Help Center** disabled kèm nhãn "Coming soon". Cập nhật `folderHref()` trỏ sang `/contents`. Thêm gating quyền theo bảng §4.2. |
| **File đụng tới** | `components/crm/knowledge-nav-sidebar.tsx` |
| **Bẫy đã biết** | `folderHref()` hiện sinh `/dashboard/knowledge?folderId=…` — nếu quên đổi, mỗi lần bấm folder sẽ đi qua một vòng redirect thừa (vẫn ra đúng trang, nên **lỗi này sẽ không lộ ra khi test bằng mắt**). Phải sửa tường minh. |
| **Xong khi** | Khung điều hướng khớp ảnh 3. Bấm Sources / Articles / từng folder đều tới đúng route và tô sáng đúng mục. Tài khoản thiếu quyền không thấy mục tương ứng. |

### F1.4 — Hoàn thiện Move folder

| Mục | Nội dung |
|---|---|
| **Việc** | Thêm mục **"Move"** vào menu chuột phải. Modal ở mode `move` đổi thân từ ô nhập tên sang `TreeSelect` chọn folder đích, có tuỳ chọn "Root (no parent)". Tách state đích ra khỏi `nameInput` và sửa điều kiện disable nút OK theo mode. Bổ sung nhánh `move` vào `submitModal()` gọi `knowledgeFolderService.moveFolder()`. Reload cây sau khi xong; lỗi 400 từ backend hiển thị nguyên văn thông điệp. |
| **File đụng tới** | `components/crm/knowledge-nav-sidebar.tsx` |
| **Bẫy đã biết** | (a) `okButtonProps: { disabled: !nameInput.trim() }` dùng chung cho cả 3 mode — không tách thì nút OK ở mode move **luôn disable**, đúng lỗi khiến tính năng này chết dở từ đầu. (b) Cây `TreeSelect` phải loại chính folder đó và **toàn bộ hậu duệ** — dữ liệu đã có sẵn trong danh sách phẳng từ `useKnowledgeFolders`, chỉ cần lọc trước khi dựng cây. (c) Move **không** đổi `folderId` trên URL, nên không cần điều hướng lại — chỉ reload cây. |
| **Xong khi** | Move folder lá và folder có cây con đều chạy; chọn hậu duệ không bấm được; move ra root chạy; vi phạm độ sâu 10 hiện toast đúng thông điệp backend; cây cập nhật ngay không cần F5. |

### F1.5 — Dọn điều hướng nội bộ còn sót

| Mục | Nội dung |
|---|---|
| **Việc** | Gỡ 3 nút "mũi tên quay lại" ở `sources-page.tsx:162`, `analytics-page.tsx:83`, `gap-suggestions-page.tsx:92` (sidebar đã thay vai). Editor **giữ** nút quay lại nhưng trỏ về `/contents`. Sửa mọi `router.push("/dashboard/knowledge")` còn lại — đáng chú ý `content-editor-page.tsx:51` (fallback khi content không tồn tại). Gỡ nút "Sources" khỏi thanh nút trang Content (D10). |
| **File đụng tới** | `sources-page.tsx` · `analytics-page.tsx` · `gap-suggestions-page.tsx` · `content-editor-page.tsx` · `knowledge-page.tsx` |
| **Bẫy đã biết** | Còn 2 đường tạo nội dung điều hướng sang editor (`knowledge-page.tsx:130`, và `sources-page.tsx:179` "View content" sau sync) — đích của chúng là `/contents/[id]`, **vẫn đúng**, không sửa. |
| **Xong khi** | Không còn nút quay lại thừa; không còn đường dẫn nào trỏ tới route đã redirect trừ trường hợp cố ý. |

### F1.6 — Rà lại theo checklist

Xem §6. Không có file nào để sửa, nhưng đây là hạng mục thật — mọi giai đoạn trước đều được nghiệm thu bằng chạy thật, F1 không nên là ngoại lệ.

---

## 6. Kịch bản nghiệm thu (chạy tay trên stack thật)

| # | Kịch bản | Kỳ vọng |
|---|---|---|
| N1 | Mở `/dashboard/knowledge` | Vào thẳng Sources, sidebar hiện đủ 3 nhóm |
| N2 | Mở `/dashboard/knowledge?folderId=<id thật>` | Vào Content, đã lọc đúng folder đó, node folder được tô sáng |
| N3 | Bấm lần lượt Sources → Articles → một folder → Analytics → Gap suggestions | Sidebar không nhảy, không nháy, mục active đổi đúng mỗi lần |
| N4 | Mở một content bất kỳ | Editor full-width, không sidebar; nút quay lại về `/contents` |
| N5 | Content không tồn tại (`/contents/xxx`) | Toast "Content not found" rồi về `/contents`, không rơi vào vòng redirect |
| N6 | Move folder lá sang folder khác | Cây cập nhật đúng vị trí mới ngay |
| N7 | Move folder **có cây con** | Cả cây con đi theo, không mất node nào |
| N8 | Move folder ra "Root (no parent)" | Về cấp gốc |
| N9 | Thử chọn hậu duệ của chính nó làm đích | Không chọn được trong `TreeSelect` (chặn ở UI, không cần chạm backend) |
| N10 | Move gây vượt độ sâu 10 | Toast hiện đúng thông điệp backend, cây **không** đổi (backend từ chối cả thao tác) |
| N11 | Tài khoản không có `knowledge:manage_folders` | Không thấy nút "+" và không thấy menu chuột phải |
| N12 | Tài khoản không có `knowledge:manage_sources` | Không thấy mục Sources ở sidebar |
| N13 | Bấm mục Help Center | Không đi đâu cả, hiện nhãn "Coming soon" |
| N14 | Tạo / đổi tên / xoá folder | Vẫn chạy đúng như trước F1 (hồi quy) |
| N15 | Trang Content: search, 3 filter, saved views, bulk action, phân trang | Vẫn chạy đúng như trước F1 (hồi quy) — F1 chỉ đổi route, không đụng logic |

---

## 7. Rủi ro

| # | Rủi ro | Mức | Cách phòng |
|---|---|---|---|
| R1 | **Quên `await searchParams`** ở trang redirect (Next 16) | Cao — hỏng im lặng | N2 là kịch bản duy nhất bắt được lỗi này; không được bỏ qua |
| R2 | Sidebar đọc `useSearchParams` mà không có `Suspense` → lỗi build | Trung bình | Bám khuôn `SettingsLayout` đã có tiền lệ chạy được trong repo |
| R3 | Sidebar bị render 2 lần (một ở layout, một sót lại trong `knowledge-page.tsx`) | Trung bình — lộ ngay bằng mắt | Nằm trong F1.1, N3 bắt được |
| R4 | `folderHref()` quên đổi → mỗi cú bấm folder đi thêm một vòng redirect | Thấp về hậu quả, **cao về khả năng lọt lưới** vì kết quả vẫn đúng | Kiểm bằng thanh địa chỉ, không kiểm bằng mắt nhìn nội dung |
| R5 | Người dùng cũ mất bookmark "All content" | Thấp | Chủ ý (D5). Nếu than phiền nhiều, đảo D5 chỉ tốn 1 dòng |
| R6 | `useKnowledgeFolders` BFS **một lượt gọi API cho mỗi cấp** — sau F1 chạy trên **mọi** trang Knowledge chứ không chỉ 1 trang | Thấp bây giờ, tăng dần theo số folder | Ghi nhận, chưa tối ưu. Nếu số folder lớn lên thì hướng đúng là thêm endpoint "list all" phẳng ở backend, không phải vá ở frontend |
| R7 | Move folder gây "mồ côi màn hình": đang xem `?folderId=X` rồi move X | Thấp | `folderId` không đổi khi move nên trang vẫn đúng — đã kiểm bằng đọc code, xác nhận lại ở N6 |

---

## 8. Ranh giới — F1 **không** làm

Ghi ra tường minh để không bị lấn phạm vi giữa chừng:

- **Không** đổi nội dung trang Sources thành 4 tab kênh, không dùng `GET /knowledge/stats/content-counts` — đó là **F2** (API đã sẵn từ B1.1, không chặn gì).
- **Không** hợp nhất `create-content-modal` với `create-source-modal` — **F3**.
- **Không** đụng editor ngoài việc sửa đích nút quay lại: không toolbar chèn, không khối Details, không Scheduling, không cảnh báo bật Fin cho nội dung internal — tất cả là **F4**.
- **Không** gắn Analytics / Gap suggestions vào IA mới, không rà tổng thể permission và saved views — **F5**.
- **Không** kéo-thả folder (D9), **không** đổi thứ tự folder (`sortOrder` backend có hỗ trợ nhưng UI chưa dùng — ghi nhận, chưa lên lịch).
- **Không** đụng backend. F1 là giai đoạn frontend thuần đầu tiên kể từ B0.

---

## 9. Bước tiếp theo sau F1

F2 — Trang Sources theo tab kênh. Sau F1 nó có đủ cả hai tiền đề: dữ liệu (B1.1 đã xong) và chỗ để gắn vào (khung điều hướng của F1).
