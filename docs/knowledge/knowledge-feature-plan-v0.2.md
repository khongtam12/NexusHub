# Knowledge Hub — Kế hoạch v0.2: kiến trúc thông tin & frontend

> **Quan hệ với `knowledge-feature-plan-v0.1.md`:** file này **không thay thế** v0.1. v0.1 vẫn đúng và vẫn là nguồn tham chiếu cho toàn bộ backend đã code xong (Epic 0→6). v0.2 bổ sung đúng mảnh mà v0.1 **chưa từng đặc tả**: kiến trúc thông tin (IA) và frontend của Knowledge Hub, cộng thêm các khoảng cách tính năng phát hiện được khi đối chiếu với Intercom thật (tài liệu công khai + ảnh UI thật do người dùng cung cấp, 2026-08-21).
>
> Đọc v0.1 trước để hiểu mô hình dữ liệu và các quyết định đã chốt; đọc v0.2 để biết **xây frontend thế nào và còn thiếu gì**.

---

## 1. Vì sao cần v0.2

Backend Knowledge Hub đã xong (Epic 0→6, test thật end-to-end). Frontend cũng đã có đủ trang chạy được. Nhưng khi đặt UI hiện tại cạnh UI Intercom thật, khoảng cách không nằm ở tính năng thiếu — mà ở **cách tổ chức thông tin**:

- v0.1 đặc tả **dữ liệu và API** rất kỹ (§7 mô hình dữ liệu, §8 luồng đồng bộ, §9 WBS).
- v0.1 **không có một dòng nào** về: trang Sources trông ra sao, sidebar điều hướng có những mục gì, luồng "New content" mở ra cái gì, editor bài viết có những panel nào.
- Hệ quả: frontend được code đúng theo API (list phẳng + filter + bulk), nhưng ra một sản phẩm **khác hẳn hình dạng Intercom** mà dự án lấy làm chuẩn.

Đây không phải lỗi implement. Đây là **thiếu tầng đặc tả**. v0.2 lấp đúng tầng đó.

---

## 2. Nguồn đối chiếu (đã kiểm chứng, không suy đoán)

| Nguồn | Dùng để xác nhận điều gì |
|---|---|
| Intercom Help — *Knowledge explained*, *Knowledge sources to power AI…* | Cấu trúc 2 khu vực `Sources` / `Content`; folder tối đa 10 sub-folder xếp alphabet ở sidebar trang Content; tab `All sources / AI Agent / Copilot / Help Center` |
| Intercom Help — *Enable or disable content for Fin and Copilot* | Bật/tắt kênh ở **mức từng content item** (không phải mức folder/source); có bulk action đổi trạng thái theo kênh; có tính năng **Schedule availability** |
| Intercom Developer — *The article model*, *Allowed HTML for Articles* | `body` là **HTML** (danh sách thẻ hẹp), API **chấp nhận markdown thay thế** (2 field loại trừ nhau); có `state=draft\|published`, `parent_id/parent_type`, `translated_content`; **không có** field audience/segment trong article model |
| Intercom Help — *Create and manage snippets* | Snippet = nội dung ngắn, không public ra Help Center, chỉ phục vụ Fin/Copilot |
| Ảnh UI thật người dùng cung cấp (6 ảnh) | Bố cục trang Sources theo tab, sidebar cây, modal "Connect external app content", editor + panel Details, wizard Zendesk 4 bước |
| Đọc code thật `knowledge-service` + `frontend/web` (2026-08-21) | Hiện trạng chính xác, không đoán |

**Ma trận kênh × loại nội dung của Intercom** (chốt làm chuẩn cho v0.2):

| Nguồn | AI Agent (Fin) | Copilot | Help Center |
|---|---|---|---|
| Public article | ✓ | ✓ | ✓ |
| Internal article | ✓ | ✓ | ✗ |
| Snippet | ✓ | ✓ | ✗ |
| Website / PDF (import) | ✓ | ✓ | ✗ |
| Past conversations | ✗ | ✓ | ✗ |

**Đọc ma trận này cho đúng (chốt 2026-08-21):** "Internal" nghĩa là **không xuất bản lên Help Center công khai** — *không* có nghĩa "khách hàng không bao giờ chạm tới". Internal article và Snippet **được Fin dùng để trả lời khách** khi bật cờ Fin; khách không thấy link tài liệu (đã kiểm chứng: tin nhắn gửi khách chỉ chứa `final_text`, không kèm citation). Đây là cơ sở của quyết định B1.0 — xem `knowledge-b1-backend-prep-plan-v0.1.md` §11.

---

## 3. Quyết định chốt trong vòng review này (2026-08-21)

| # | Vấn đề | Quyết định | Lý do |
|---|---|---|---|
| 1 | **Audience/segment targeting** ("Fin Audience" — giới hạn bài viết theo nhóm khách hàng) | **BỎ HẲN, không đưa vào scope** | Mô hình `visibility ∈ {PUBLIC, INTERNAL, AGENT_ONLY}` hiện có đã đủ diễn đạt ý định: public thì ai cũng xem được, internal thì không. Thêm segment kéo theo cả hệ phụ thuộc `contact-service` không tương xứng lợi ích. **Không cần sửa schema.** |
| 2 | **Định dạng `body`** | **Giữ Markdown**, không đổi sang HTML/block-JSON | Đã kiểm chứng: Article API của Intercom nhận **markdown** như một dạng đầu vào hợp lệ (loại trừ với `body` HTML). Editor block-toolbar ở ảnh 5 chỉ là lớp UI sinh ra nội dung, không phải schema lưu trữ. Đổi sang HTML/block sẽ buộc sửa `chunker.py` phía `ai-service` — chi phí lớn, lợi ích không rõ. Gap thật chỉ là **UX của editor**, giải quyết ở giai đoạn F4. |
| 3 | **Help Center** (trang quản trị: theme, domain, SEO, trang public thật) | **Ngoài scope**, hiển thị "Coming soon" | Người dùng chốt. Nhất quán với v0.1 Epic 5.3 vốn đã ⬜. API public (Epic 5.2) giữ nguyên, không xoá. |
| 4 | **Luồng "New content"** | Bám đúng ảnh UI người dùng cung cấp, không tự thiết kế lại | Người dùng chốt. |
| 5 | **Connector OAuth** (Zendesk/Confluence/Notion/Guru) | **Vẫn hoãn**, nhưng phải **đặc tả trước** wizard 4 bước | Ảnh 6 cho thấy quy mô thật lớn hơn nhiều so với một dòng "hoãn" ở v0.1 Epic 6.4 — cần biết hình dạng đích để UI hiện tại không phải đập đi làm lại lần nữa. |
| 6 | **Salesforce / Freshdesk** | Không thêm vào `ConnectorKind` lúc này | Cùng nhóm với #5, chỉ khác nhà cung cấp. Thêm enum khi làm thật, tránh enum "chết" (và tránh đúng lỗi vận hành đã ghi ở v0.1 §Epic 1: đổi enum có dữ liệu phải `ALTER TABLE` tay). |
| 7 | **Past conversations làm nguồn cho Copilot** | **Ngoài scope v0.2**, ghi nhận là mảnh thiếu | Đây là nguồn dữ liệu riêng (không phải `KnowledgeContent`), cần tích hợp `conversation-service`/`message-service` — một epic độc lập, không nên nhồi vào đợt sửa IA. |

---

## 4. Hiện trạng frontend thật (đọc code 2026-08-21, không đoán)

| Thành phần | File | Đang có gì | Khoảng cách so với đích |
|---|---|---|---|
| Sidebar | `components/crm/knowledge-nav-sidebar.tsx` | **Đã có cây folder thật** (antd `Tree`, dựng cây client-side, tạo/đổi tên/xoá sub-folder, chọn folder → lọc content) | Thiếu 3 mục điều hướng cấp cao (`Sources`, nhóm `Content > Articles`, `Help Center`); thiếu **Move folder** — `FolderModalState` có mode `"move"` nhưng `submitModal()` chỉ xử lý `create`/`rename`, và menu chuột phải cũng không hiện mục Move → **backend đã có API move, UI chưa dùng tới** |
| Trang chính | `features/dashboard/knowledge/knowledge-page.tsx` | "All content": search + 3 filter + saved views + bulk toolbar + bảng + 4 nút (Analytics / Gap suggestions / Sources / New content) | Đúng bằng ảnh 1. Đích cần: đây là **trang Content**, còn màn hình mặc định của Knowledge phải là **Sources** |
| Sources | `features/dashboard/knowledge/sources-page.tsx` | Bảng phẳng liệt kê source đã tạo (Name / Type / Status / Last synced / Sync / Delete) | **Không có tab kênh**, không nhóm theo Public articles / Internal articles / Websites / More sources, không đếm số bài theo nguồn, không có CTA "Add article"/"Sync or Import" |
| New content | `components/create-content-modal.tsx` | Modal 2 field: Type (3 loại) + Title | Đích: điểm rẽ nhánh giữa **tạo thủ công** và **kết nối nguồn ngoài** (ảnh 4) — hiện 2 luồng này nằm ở 2 trang khác nhau, người dùng phải tự biết vào đâu |
| Nguồn ngoài | `components/create-source-modal.tsx` | 1 modal, 2 connector thật (Website/PDF), 4 connector disable "coming soon" | Đích: lưới chọn nguồn (ảnh 4) → wizard 4 bước (ảnh 6) |
| Editor | `features/dashboard/knowledge/content-editor-page.tsx` | Markdown editor (`@uiw/react-md-editor`) + panel 4 tab: Metadata / Tags / Translations / History | Thiếu toolbar chèn (ảnh/video/bảng/trích dẫn/đính kèm); thiếu khối Details (Article ID, Created by, Last updated by); thiếu Scheduling |
| Metadata panel | `components/content-metadata-panel.tsx` | Folder, Visibility, Authority level, Locale, 3 switch kênh, Effective from/to | Locale **chỉ có `vi`/`en`** trong khi v0.1 Epic 1.9 nói "45 thứ tiếng"; 3 switch không phản ánh **ma trận kênh × loại** (bật "Show on Help Center" cho Snippet là vô nghĩa nhưng UI vẫn cho bật) |

**Đính chính so với nhận định trước đó trong hội thoại:** tôi từng nói sidebar "chưa dựng thành cây" — **sai**. Cây folder đã có thật và hoạt động; thiếu là các mục điều hướng cấp cao và chức năng Move.

---

## 5. Khoảng cách — phân loại theo chi phí sửa

### 5.1. Nhóm A — thuần frontend/IA (không đụng schema, chi phí trung bình)
1. Màn hình mặc định của Knowledge phải là **Sources**, không phải "All content".
2. Trang Sources phải là **4 tab theo kênh tiêu thụ**, mỗi tab là các card nhóm nguồn kèm số đếm + CTA.
3. Sidebar thiếu điều hướng cấp cao và thiếu Move folder (API đã có sẵn).
4. Luồng "New content" chưa hợp nhất tạo-thủ-công và kết-nối-nguồn-ngoài.
5. Editor thiếu toolbar chèn và khối Details.

### 5.2. Nhóm B — cần đụng backend (chi phí thấp, nhưng phải làm trước Nhóm A tương ứng)
6. **Không có API đếm nội dung theo kênh/loại** → trang Sources dạng card không có số để hiển thị ("1 article", "No snippets for Fin AI Agent"). Đây là **chặn cứng** của giai đoạn F2.
7. **Ma trận kênh × loại chưa được enforce**: không có ràng buộc nào chặn `helpcenterEnabled = true` trên `INTERNAL_ARTICLE`/`SNIPPET`. Rò rỉ thật thì không (vì `KnowledgePublicContentService` lọc đủ 4 điều kiện — đã xác nhận ở v0.1 Epic 5.2), nhưng dữ liệu sẽ có trạng thái vô nghĩa và UI hiển thị sai sự thật.
8. **Scheduling** — xem kết luận điều tra ở §5.4 (B1.3 đã có đáp án).
9. Locale mới có 2 giá trị ở UI, chưa phải danh sách đầy đủ.
10. **Bulk action thiếu "đổi trạng thái kênh"**: `KnowledgeContentBulkService` chỉ có `PUBLISH/ARCHIVE/DELETE/MOVE`. Intercom có bulk "Change AI Agent state"/"Change Copilot state".

### 5.4. Kết quả điều tra B1.3 (2026-08-21) — đọc code thật, chưa chạy thử

**`effective_to` ĐƯỢC enforce ở 4 tầng:**

| Tầng | Vị trí | Cơ chế |
|---|---|---|
| Pre-filter Qdrant | `app/clients/qdrant.py:84-89` | `effective_to IS NULL` OR `>= now_ts` |
| Pre-filter OpenSearch | `app/clients/opensearch.py:92-100` | `bool.should` + `minimum_should_match: 1` |
| Verify tầng A | `app/pipeline/verification.py:99-107` | cờ `all_sources_in_date` |
| Assembler | `app/pipeline/assembler.py:78-79` | bỏ citation hết hạn sau khi lắp câu trả lời |

Lọc diễn ra **lúc truy vấn**, so với `now` — không phải snapshot lúc index (chú thích ngay trong `qdrant.py`: *"resolved at query time, never from a stale snapshot"*).

**`effective_from` KHÔNG được enforce ở bất kỳ đâu.** Nó đi suốt pipeline (`chunker.py:62,84` → `seed.py:68` ghi vào payload cả 2 index → `retrieval.py:76` → `orchestrator.py:267` / `copilot/suggest.py:98`) nhưng không một điều kiện lọc nào đọc tới. OpenSearch cũng không khai nó trong mapping tường minh (`_INDEX_BODY` chỉ có `effective_to`).

**Kết luận cho thiết kế Scheduling:**
- **Hẹn giờ TẮT: đã chạy sẵn, không tốn gì.** Đặt `effectiveTo` tương lai rồi publish → tới giờ, truy vấn tự ngừng trả về. Không cần job nền, không cần re-index.
- ~~**Hẹn giờ BẬT: không chạy.**~~ → **Đã sửa lại kết luận này (2026-08-21, xem `knowledge-b1-backend-prep-plan-v0.1.md` §5.1):** đúng là hiện tại không chạy, nhưng nguyên nhân chỉ là **thiếu một điều kiện lọc**, không phải thiếu cả cơ chế lập lịch. Chunk được nạp lúc publish và `effective_to` vốn đã so với `now` **tại thời điểm truy vấn** — thêm điều kiện `effective_from <= now` đối xứng là hẹn-giờ-bật chạy ngay, không cần job nền. Việc này thành B1.4.
- **Khác biệt mô hình không thể bỏ qua:** Scheduling của Intercom là **theo từng kênh** (hẹn riêng Fin, riêng Copilot); `effective_from/to` là **cấp nội dung**, không tách kênh. Tái dùng được cho "tắt tất cả", **không** diễn đạt được "tắt Fin nhưng giữ Copilot".

### 5.5. Lỗi đồng bộ chỉ mục phát hiện khi điều tra B1.3 — **ưu tiên cao nhất**

`publishChangedEvent()` chỉ được gọi ở **đúng 3 chỗ**: `publishContent` (`KnowledgeContentService.java:187`), `archiveContent` (`:203`), `deleteContent` (`:211`). **`updateContent()` (`:122-162`) không bắn event nào**, dù nó cho phép sửa `body`, `title`, `visibility`, `finEnabled`, `effectiveTo`… trên nội dung **đã PUBLISHED**.

Ba hệ quả thật:
1. Sửa nội dung bài đã publish → chỉ mục AI giữ **bản cũ**; Fin trả lời theo nội dung lỗi thời.
2. **Tắt `finEnabled` trên bài đã publish → chunk vẫn nằm nguyên trong Qdrant/OpenSearch.** Fin vẫn dùng bài mà UI báo đã tắt — đúng loại "chunk mồ côi vẫn retrievable" mà v0.1 §4 mục 6 đã cảnh báo và tưởng đã đóng bằng event tường minh.
3. Bật `finEnabled` trên bài đã publish → không được index; Fin không dùng dù UI báo đã bật.

Không có đường nào khác bù lại: bulk action không có hành động đổi trạng thái kênh (§5.3 mục 10), nên `updateContent()` là **lối duy nhất** để đổi 3 cờ kênh sau khi publish.

**Vì sao đây là ưu tiên cao nhất:** nó làm cả 3 switch kênh trong UI **nói dối người dùng**. F2 (đếm nguồn theo kênh) và F4 (switch theo ma trận) đều xây trên đúng 3 cờ đó — xây UI trên nền dữ liệu sai sẽ nhân lỗi lên chứ không lộ ra.

**Chưa chạy thử để xác nhận thực nghiệm** — kết luận này thuần từ đọc code (3 call site, `updateContent` không nằm trong đó). Nên dựng lại luồng thật để xác nhận trước khi sửa, đúng thói quen đã dùng suốt Epic 2/3/6.

**Đọc lại code lần 2 (2026-08-21) tìm thêm 3 lỗi cùng họ** — chi tiết đầy đủ ở `knowledge-b0-index-sync-fix-plan-v0.1.md` §2:
- **`copilotEnabled` hoàn toàn vô tác dụng** (nặng hơn cả lỗi trên): payload chunk không mang cờ kênh nào (`seed.py:60-71`), chỉ mục chỉ nạp khi `fin_enabled` (`knowledge_sync.py:49`), còn Copilot truy vấn **cùng index đó** mà chỉ lọc tenant/visibility/effective_to (`copilot/suggest.py:70-79`). Kết quả: bật Copilot mà tắt Fin → Copilot không thấy gì; bật Fin mà tắt Copilot → Copilot vẫn dùng. Ghi chú "dormant tới Epic 5" ở v0.1 §4 mục 8 nay đã hết hạn — Epic 5.1 xong rồi mà cờ vẫn chưa nối.
- **Partial update không xoá được giá trị**: `updateContent` áp dụng field theo khuôn `if (x != null)`, nên `folderId: null` và `effectiveTo: null` mà frontend đang gửi thật (`content-metadata-panel.tsx:35,135`) bị nuốt im lặng. Trường hợp `effectiveTo` nguy hiểm hơn vì `effective_to` **có** được lọc thật ở tầng index — người dùng tưởng đã gỡ hạn, tới giờ cũ nội dung vẫn biến mất.
- **Event mất khi RabbitMQ chết**: `ContentChangedEventPublisher` chỉ `log.error` sau khi transaction đã commit, không có outbox → thay đổi nằm trong Postgres nhưng không bao giờ tới chỉ mục. Ghi nhận, không sửa ở B0.

### 5.3. Nhóm C — cố ý chưa làm (ghi nhận, không lên lịch)
10. Connector OAuth (Zendesk/Confluence/Notion/Guru) + wizard 4 bước.
11. Salesforce / Freshdesk.
12. Past conversations làm nguồn cho Copilot.
13. Help Center admin (theme/domain/SEO) và trang public thật.

---

## 6. Kiến trúc thông tin đích

### 6.1. Bộ khung điều hướng

```
Knowledge
├── Sources                    ← MÀN HÌNH MẶC ĐỊNH
│   └── tab: All sources | AI Agent | Copilot | Help Center
├── Content
│   └── Articles
│       ├── <folder>
│       │   └── <sub-folder>   ← tối đa 10 cấp
│       └── …
└── Help Center                ← "Coming soon", disable
```

Hai khu vực tách bạch đúng như Intercom:
- **Sources** trả lời câu hỏi *"AI của tôi đang được nuôi bằng những nguồn nào, kênh nào dùng gì?"* — mức tổng quan, không liệt kê từng bài.
- **Content** trả lời câu hỏi *"bài viết X nằm đâu, sửa thế nào?"* — mức chi tiết, chính là trang "All content" hiện tại.

Nguyên tắc quan trọng (người dùng nêu rõ): **trang Sources chỉ hiện thông tin tổng hợp**; bấm vào một mục mới đi sâu vào chi tiết mục đó. Không đổ toàn bộ danh sách bài viết ra trang Sources.

### 6.2. Trang Sources — cấu trúc mỗi tab

| Tab | Các nhóm card hiển thị |
|---|---|
| **All sources** | Public articles · Internal articles · Snippets · Websites · Documents (PDF) |
| **AI Agent** | Chỉ nguồn đang bật `finEnabled` — Public articles · Internal articles · Snippets · Websites · Documents |
| **Copilot** | Chỉ nguồn đang bật `copilotEnabled` — cùng danh sách nhóm |
| **Help Center** | Chỉ `PUBLIC_ARTICLE` + `helpcenterEnabled` — kèm trạng thái "Coming soon" cho phần quản trị |

Mỗi dòng trong card gồm: icon nguồn · tên · **số đếm** (vd "1 article" / "No snippets for AI Agent") · nút hành động (`Add article` / `Sync or Import` / `Upload document` / `Manage`). Đúng bố cục ảnh 2 và ảnh 3.

### 6.3. Luồng "New content"

Nút `+ New content` mở điểm rẽ 2 nhánh:
- **Tạo thủ công** → Public article / Internal article / Snippet → vào thẳng editor.
- **Kết nối nguồn ngoài** → lưới chọn nguồn (ảnh 4): Website · Upload a document (2 nguồn hoạt động thật) + các nguồn OAuth hiển thị nhưng disable "coming soon" → với nguồn OAuth sau này là wizard 4 bước (ảnh 6).

Điều này hợp nhất `create-content-modal` và `create-source-modal` hiện đang tách rời thành một điểm vào duy nhất.

### 6.4. Editor bài viết

Giữ 2 cột như hiện tại (nội dung | panel phải), bổ sung:
- **Khối Data**: Type (badge) · Article ID · Language · Created + Created by · Last updated + Last updated by. Dữ liệu đã có sẵn trong `ContentResponse`, chỉ thiếu hiển thị.
- **Khối kênh**: 3 switch hiện tại, nhưng **ẩn/disable switch không áp dụng** theo ma trận §2 (Snippet và Internal article không có Help Center).
- **Khối Scheduling**: sau khi làm xong hạng mục backend #8.
- **Toolbar chèn** trong vùng soạn thảo: ảnh · video/embed · bảng · trích dẫn · divider · code · danh sách · đính kèm — tất cả đều sinh ra **cú pháp Markdown**, không đổi định dạng lưu trữ (quyết định #2).

---

## 7. WBS chia giai đoạn

Thứ tự có ý nghĩa: mỗi giai đoạn để lại một sản phẩm dùng được, và giai đoạn sau không phải sửa lại việc của giai đoạn trước.

### Giai đoạn B0 — Sửa lỗi đồng bộ chỉ mục & cờ kênh — ✅ Xong (2026-08-21), test thật end-to-end

> **Kế hoạch chi tiết + kết quả thực thi → `knowledge-b0-index-sync-fix-plan-v0.1.md` §9.** Bảng dưới chỉ là mục lục.

Không phải tính năng mới — là sửa lỗi đúng đắn. Mọi giai đoạn sau đều dựa vào 3 cờ kênh phản ánh đúng sự thật.

| # | Việc | Trạng thái |
|---|---|---|
| B0.1 | Xác nhận thực nghiệm 7 kịch bản T1–T7 trước khi sửa | ✅ Chạy trên stack thật, cả 7 kịch bản đúng như dự đoán trước khi sửa |
| B0.2 | Bắn `ContentChangedEvent` từ `updateContent()` khi nội dung đang `PUBLISHED` | ✅ T1/T2/T3 xác nhận |
| B0.3 | Cho phép xoá giá trị trong partial update (`clearFolder`/`clearEffectiveTo`) | ✅ T6/T7 xác nhận |
| B0.4 | Bulk action đổi trạng thái kênh (`SET_FIN_ENABLED`/`SET_COPILOT_ENABLED`) | ✅ Xác nhận trong T3 |
| B0.5 | Cờ `copilotEnabled` điều khiển thật — thêm vào chunk payload + filter theo `channel` ở Qdrant/OpenSearch | ✅ T4/T5 xác nhận; hồi quy track Fin khách hàng không bị phá (retrieval thật, 5/5 chunk đúng) |
| B0.6 | Version snapshot ghi thêm khi sửa bài đã publish, kèm `triggerType PUBLISH\|EDIT` | ✅ Xác nhận: 1 PUBLISH + 2 EDIT cho 1 content sửa 2 lần |

### Giai đoạn B1 — Backend dọn đường (làm TRƯỚC F2/F4)

> **Kế hoạch chi tiết → `knowledge-b1-backend-prep-plan-v0.1.md`.** Bảng dưới chỉ là mục lục.

Nhỏ, nhưng chặn frontend. Nên làm gọn trong một đợt, sau B0.

| # | Việc | Vì sao cần trước |
|---|---|---|
| ~~**B1.0**~~ | ~~**`visibility` thoái vai, cờ kênh thành cổng duy nhất**~~ — chốt 2026-08-21 theo đúng ngữ nghĩa Intercom. Trước đó `create-content-modal.tsx:39` gán cứng `visibility:"PUBLIC"` cho cả 3 loại (đã xác nhận thực nghiệm), tạo ra 2 cổng chồng lấn: một cái người dùng thấy (`finEnabled`), một cái bị gán sau lưng. Nay: `type` → Help Center, `finEnabled`/`copilotEnabled` → cổng AI duy nhất, `visibility` → metadata + `AGENT_ONLY` dormant. | ✅ **Xong 2026-08-21, hồi quy sống 2026-08-22** — chi tiết ở `knowledge-b1-backend-prep-plan-v0.1.md` §13 (data cleanup + resync đã chạy trên stack Docker thật, kịch bản internal+Fin retrievable / AGENT_ONLY bị chặn đã verify trực tiếp). **Cảnh báo bắt buộc trong UI** khi bật Fin cho nội dung internal vẫn thuộc F4, chưa làm |
| ~~B1.1~~ | ~~API thống kê nguồn theo kênh: đếm content theo (loại × nguồn gốc), trả sẵn cả 4 con số cho 4 tab~~ | ✅ **Xong 2026-08-21** — `GET /api/v1/knowledge/stats/content-counts` |
| ~~B1.2~~ | ~~Enforce ma trận kênh × loại (sau B1.0 chỉ còn đúng 1 luật: `helpcenterEnabled` chỉ cho `PUBLIC_ARTICLE`)~~ | ✅ **Xong 2026-08-21** |
| ~~B1.3~~ | ~~Xác minh `effective_from/to`~~ | ✅ **Xong 2026-08-21** — kết luận ở §5.4 |
| ~~B1.4~~ | ~~Lọc `effective_from` ở tầng index.~~ **Kết luận §5.4:** thêm điều kiện này khiến **cả hai chiều** Scheduling cấp nội dung chạy được **mà không cần job nền nào** — chunk nằm sẵn trong index và được lọc theo `now` lúc truy vấn. Chỉ Scheduling **theo từng kênh** là vẫn hoãn | ✅ **Xong 2026-08-21, hồi quy sống 2026-08-22** — mapping OpenSearch `effective_from` đã xác nhận đúng kiểu `date`, filter trước/sau hiệu lực verify sống, xem §13 tài liệu B1 |
| ~~B1.5~~ | ~~Mở rộng danh sách locale + thêm filter `locale` vào search~~ | ✅ **Xong 2026-08-21** — chỉ `vi`/`en`, hằng số dùng chung `constants/locales.ts` |

### Giai đoạn F1 — Bộ khung điều hướng — ✅ Xong (2026-08-22)

> **Kế hoạch chi tiết + kết quả thực thi → `knowledge-f1-navigation-plan-v0.1.md`.** Các gạch đầu dòng dưới chỉ là mục lục.

- Dựng sidebar 3 nhóm theo §6.1; đổi màn hình mặc định của Knowledge sang **Sources**; "All content" trở thành nhánh `Content > Articles`.
- Bổ sung **Move folder** (nối vào API đã có; hoàn thiện nốt mode `"move"` đang dở trong `knowledge-nav-sidebar.tsx`).
- Mục Help Center: hiện diện nhưng disable + nhãn "Coming soon".
- **Xong giai đoạn này** đã có đúng khung điều hướng của ảnh 3, dù nội dung bên phải vẫn là giao diện cũ.

### Giai đoạn F2 — Trang Sources theo tab kênh — ✅ Code xong (2026-08-22), chờ kiểm tra tay

> **Kế hoạch chi tiết → `knowledge-f2-sources-tabs-plan-v0.1.md`.** B2 (`knowledge-b2-content-search-channel-filters-plan-v0.1.md`) đã xong — build backend thành công, container đã redeploy. Các gạch đầu dòng dưới chỉ là mục lục.

- 4 tab · các card nhóm nguồn · số đếm (dùng B1.1) · CTA từng dòng.
- Bấm vào một dòng → điều hướng sang trang Content đã lọc sẵn đúng loại + kênh tương ứng (không hiển thị danh sách ngay tại Sources — đúng nguyên tắc §6.2).
- Giữ nguyên trang quản lý source hiện tại, chuyển thành màn chi tiết phía sau CTA `Manage`.

### Giai đoạn F3 — Luồng New content hợp nhất — ✅ Code xong (2026-08-22), chờ kiểm tra tay

> **Kế hoạch chi tiết → `knowledge-f3-unified-new-content-plan-v0.1.md`.** Các gạch đầu dòng dưới chỉ là mục lục.
- Điểm rẽ 2 nhánh theo §6.3; lưới nguồn ngoài theo ảnh 4 (2 nguồn thật + phần còn lại disable).
- Gộp `create-content-modal` + `create-source-modal` về một điểm vào.

### Giai đoạn F4 — Editor bài viết — ✅ Code xong (2026-08-22), chờ kiểm tra tay

> **Kế hoạch chi tiết → `knowledge-f4-editor-plan-v0.1.md`.** Đính chính quan trọng: toolbar chèn hầu hết đã có sẵn từ thư viện (chỉ thiếu 2 lệnh), và "Last updated by" **không** có sẵn trong `ContentResponse` như mô tả dưới đây — phải lấy từ version mới nhất. Các gạch đầu dòng dưới chỉ là mục lục.
- Khối Data đầy đủ · switch kênh theo ma trận · Scheduling (dùng B1.4) · toolbar chèn Markdown · danh sách locale (B1.5: chỉ `vi`/`en`, đọc từ một hằng số dùng chung).
- **Bắt buộc (từ quyết định B1.0):** cảnh báo rõ khi bật "Use for Fin AI" trên `INTERNAL_ARTICLE`/`SNIPPET` — *kiến thức trong nội dung này có thể được dùng để trả lời khách hàng*. Đây là biện pháp an toàn thay cho cổng `visibility` đã gỡ, không phải chi tiết trang trí.

### Giai đoạn F5 — Hoàn thiện & gắn lại các trang phụ — ✅ Code xong (2026-08-22), chờ kiểm tra tay

> **Kế hoạch chi tiết → `knowledge-f5-completion-plan-v0.1.md`.** Phát hiện quan trọng khi đọc code: không có tầng nào (gateway, `knowledge-service`) enforce quyền theo hành động cụ thể — chỉ enforce ở mức module. Đây là đặc điểm kiến trúc toàn nền tảng, ghi nhận không sửa ở F5. Các gạch đầu dòng dưới chỉ là mục lục.
- Gắn Analytics / Gap suggestions vào IA mới (hiện là 2 nút rời trên "All content").
- Rà lại Saved views + Bulk actions trong bối cảnh điều hướng mới (bulk action đổi trạng thái kênh phải tuân ma trận §2).
- Rà quyền: mọi mục điều hướng mới phải ẩn/hiện đúng theo permission key đã có (`knowledge:manage_content`, `manage_folders`, `manage_sources`, `view_analytics`, `saved_views`, `draft_articles`, `publish_articles`).

### Giai đoạn X — Hoãn có chủ đích (không lên lịch, ghi để không quên)
- X.1 Connector OAuth + wizard 4 bước (Connect → Metadata → Target → Review).
- X.2 Salesforce / Freshdesk.
- X.3 Past conversations làm nguồn Copilot.
- X.4 Help Center admin + trang public thật.
- X.5 Macro (đã thuộc domain `inbox`, xem v0.1 §Epic 7).

---

## 8. Rủi ro và điểm cần cảnh giác

1. **Đổi enum có dữ liệu**: v0.1 đã ghi lại bài học thật — Hibernate sinh CHECK constraint cho cột enum và `ddl-auto=update` **không** tự cập nhật khi thêm giá trị mới; phải `ALTER TABLE ... DROP/ADD CONSTRAINT` tay. Áp dụng cho mọi thay đổi enum ở B1 và giai đoạn X.
2. **B1.2 có thể chạm dữ liệu đang tồn tại**: trước khi thêm ràng buộc, phải kiểm tra xem đã có bản ghi nào vi phạm chưa và quyết định dọn thế nào — không để migration làm hỏng dữ liệu test đang dùng.
3. ~~B1.3 là câu hỏi chưa có đáp án~~ → đã trả lời, xem §5.4. Rủi ro còn lại chuyển sang **B1.4(b)**: nếu sau này muốn hẹn giờ BẬT bằng cách lọc `effective_from` ở tầng index, phải nhớ OpenSearch **chưa khai `effective_from` trong mapping tường minh** — mọi chunk đã index từ trước sẽ cần cân nhắc re-index.
4. **Đổi màn hình mặc định** (F1) sẽ đổi hành vi quen thuộc và có thể phá link/bookmark cũ tới `/dashboard/knowledge` — cần giữ đường dẫn cũ hoạt động (điều hướng sang nhánh Content) thay vì để lỗi 404.
5. **Toolbar Markdown (F4) dễ phình phạm vi**: video/embed không có cú pháp Markdown chuẩn — phải chốt quy ước riêng và bảo đảm `chunker.py` phía `ai-service` không hiểu nhầm cú pháp đó thành nội dung.

---

## 9. Bước tiếp theo

1. ~~Duyệt v0.2~~ → **B0 đã xong (2026-08-21)**, xem `knowledge-b0-index-sync-fix-plan-v0.1.md` §9.
2. ~~B1~~ → **Xong (2026-08-21, hồi quy sống 2026-08-22)**, xem §7 bảng trên và `knowledge-b1-backend-prep-plan-v0.1.md` §13.
3. ~~F1~~ → **Xong (2026-08-22)** — sidebar 3 nhóm, đổi màn hình mặc định sang Sources, Move folder hoàn thiện, hồi quy tay đã chạy. Xem `knowledge-f1-navigation-plan-v0.1.md`.
4. Bước tiếp theo: **F2** (trang Sources theo tab kênh — §6.2). Không còn bị chặn: dữ liệu đã có (B1.1), khung điều hướng đã có (F1). Kế hoạch chi tiết → `knowledge-f2-sources-tabs-plan-v0.1.md`.
