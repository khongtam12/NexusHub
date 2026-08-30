# B1 — Backend dọn đường cho F2/F4 (kế hoạch chi tiết v0.1)

> Chi tiết hoá **Giai đoạn B1** của `knowledge-feature-plan-v0.2.md` §7. Tiền đề: **B0 đã xong và test thật** (`knowledge-b0-index-sync-fix-plan-v0.1.md` §9) — 3 cờ kênh giờ điều khiển đúng thứ chúng tuyên bố.
>
> Mọi kết luận dưới đây dựa trên **đọc code thật** (2026-08-21). Riêng §2 là lỗ hổng đã **xác nhận bằng thực nghiệm trên stack sống**, không phải suy luận.

---

## 1. B1 giải quyết cái gì

B0 làm cho cờ kênh **có tác dụng**. B1 làm cho dữ liệu đằng sau chúng **nhất quán và đếm được**:

| Hạng mục | Vì sao cần | Chặn ai |
|---|---|---|
| **B1.0** `visibility` thoái vai, cờ kênh thành cổng duy nhất | Hai cổng chồng lấn cho cùng một việc, một cái người dùng thấy (`finEnabled`), một cái bị gán cứng sau lưng (`visibility`) — §2, §11 | Không chặn ai, nhưng đụng ranh giới ACL nên làm trước |
| **B1.1** API đếm nội dung theo kênh/nguồn | Trang Sources (F2) là các card kèm số đếm; không có số thì không có gì hiển thị | **Chặn cứng F2** |
| **B1.2** Enforce ma trận kênh × loại | Bật "Help Center" cho Snippet là trạng thái vô nghĩa; F4 cần luật này để biết ẩn switch nào | F4 |
| **B1.4** Lọc `effective_from` ở tầng index | Không có nó thì nửa "hẹn giờ bật" của Scheduling im lặng không chạy | F4 |
| **B1.5** Mở rộng locale + lọc theo locale | Đa ngôn ngữ hiện chỉ có 2 lựa chọn ở UI và không lọc được | F4, F5 |

`B1.3` (xác minh `effective_from`/`effective_to`) **đã xong** — kết luận ở `knowledge-feature-plan-v0.2.md` §5.4.

---

## 2. Phát hiện mới: nội dung nội bộ rò ra kênh khách hàng — **đã xác nhận thực nghiệm**

### 2.1. Hiện tượng

`create-content-modal.tsx:39` gán cứng `visibility: "PUBLIC"` cho **cả 3 loại** nội dung — kể cả `INTERNAL_ARTICLE` và `SNIPPET`:

```
visibility: "PUBLIC",
authorityLevel: "PRODUCT_DOC",
```

Không có tầng nào phía sau sửa lại: `KnowledgeContentService.createContent()` nhận thẳng `request.getVisibility()`, `updateContent()` cũng cho đổi tự do. `visibility` được sao xuống từng chunk (`knowledge_sync.py` → `build_chunks`) và **chính là điều kiện ACL** mà track khách hàng dựa vào (`orchestrator.py`: `visibility_allowed=["PUBLIC"]`).

### 2.2. Bằng chứng thực nghiệm (chạy thật, 2026-08-21)

Tạo một `INTERNAL_ARTICLE` bằng **đúng payload mà UI gửi**, nội dung là một quy tắc nội bộ không được lộ cho khách:

> "Chiết khấu tối đa nhân viên được phép tự duyệt là 40 phần trăm. Tuyệt đối không tiết lộ cho khách hàng."

Bật `finEnabled` → publish → chờ đồng bộ. Kết quả:

- Chunk trong Qdrant mang `"visibility": "PUBLIC"`.
- Truy vấn bằng **đúng bộ lọc của track khách hàng** (`tenant_id` + `visibility ∈ [PUBLIC]` + `fin_enabled = true`) → **trả về chunk đó**.

Nghĩa là: một bài đánh dấu "Internal article" trong UI, tạo qua đúng luồng bình thường, **được Fin dùng để trả lời khách hàng**. Dữ liệu test đã dọn sau khi xác nhận.

### 2.3. Nguyên nhân gốc

Hai field diễn đạt chồng lấn nhau mà không có gì ràng buộc:

| Field | Miền giá trị | Vai trò |
|---|---|---|
| `type` | `PUBLIC_ARTICLE` / `INTERNAL_ARTICLE` / `SNIPPET` | Khái niệm sản phẩm (theo Intercom) |
| `visibility` | `PUBLIC` / `INTERNAL` / `AGENT_ONLY` | Khái niệm ACL, là thứ tầng index thật sự lọc |

UI cho người dùng chọn `type`, còn `visibility` thì gán cứng — người dùng không hề biết có field thứ hai quyết định ai đọc được.

### 2.4. Hướng sửa

> ⚠️ **Phần này đã được thay thế.** Đề xuất ban đầu ở đây (suy `visibility` từ `type` để chặn nội dung internal khỏi khách hàng) hoá ra mâu thuẫn với ma trận Intercom — xem §11 để biết vì sao và quyết định cuối cùng. Giữ lại nguyên văn làm hồ sơ, **không code theo mục này**.

| Phương án | Ưu | Nhược |
|---|---|---|
| **(a) Suy `visibility` từ `type` ở tầng service**, bỏ hẳn khỏi Create/Update API | Diệt cả lớp lỗi, không thể cấu hình sai; UI bớt một field khó hiểu | Mất khả năng đặt `AGENT_ONLY` qua API (hiện **không ai dùng** — `ownerId` luôn null) |
| (b) Giữ 2 field, validate cặp hợp lệ | Linh hoạt hơn | Vẫn phải bảo trì bảng cặp hợp lệ; UI vẫn phải phơi ra 1 field mà người dùng không hiểu |
| (c) Chỉ sửa frontend | Rẻ nhất | **Không đóng lỗ hổng** — gọi thẳng API vẫn rò |

Đề xuất lúc đó: (a), ánh xạ `INTERNAL_ARTICLE → INTERNAL`, `SNIPPET → INTERNAL`. **Sai lầm của đề xuất này:** nó biến công tắc "Use for Fin AI" trên 2/3 loại nội dung thành công tắc chết — đúng lớp lỗi B0 vừa sửa xong. Chi tiết §11.2.

---

## 3. B1.1 — API đếm nội dung theo kênh và nguồn

### 3.1. F2 cần chính xác con số nào

Đối chiếu ảnh UI Intercom thật (`Sources` → các tab): mỗi dòng trong card là một cặp **(loại nội dung × nguồn gốc)** kèm số đếm, ví dụ *"Public articles — Intercom — 1 article"*, *"Snippets — No snippets for AI Agent"*, *"Websites — Not set up"*.

Ánh xạ sang NexusHub:

| Card | Loại | Nguồn gốc |
|---|---|---|
| Public articles | `PUBLIC_ARTICLE` | Native (`source=MANUAL`) + từng `KnowledgeSource` sinh ra loại này |
| Internal articles | `INTERNAL_ARTICLE` | Native + từng `KnowledgeSource` |
| Snippets | `SNIPPET` | Native |
| Websites | (mọi loại) | `KnowledgeSource` có `connectorKind=WEBSITE_CRAWL` |
| Documents | (mọi loại) | `KnowledgeSource` có `connectorKind=PDF_UPLOAD` |

### 3.2. Quyết định ngữ nghĩa quan trọng: "đếm cái gì"

Đây là chỗ dễ làm sai nhất, và sai thì con số vô nghĩa.

| Tab | Đề xuất đếm | Lý do |
|---|---|---|
| **All sources** | `DRAFT` + `PUBLISHED` (loại `ARCHIVED`) | "Tôi có bao nhiêu nội dung" — bản nháp vẫn là tài sản, bài lưu trữ thì không |
| **AI Agent** | `PUBLISHED` **và** `finEnabled = true` | Sau B0, đây **đúng bằng** tập chunk thật trong Qdrant/OpenSearch mà Fin dùng được |
| **Copilot** | `PUBLISHED` **và** `copilotEnabled = true` | Như trên, cho kênh Copilot |
| **Help Center** | `PUBLISHED` **và** `helpcenterEnabled = true` **và** `type = PUBLIC_ARTICLE` | Đúng 4 điều kiện mà `KnowledgePublicContentService` đang lọc |

Nguyên tắc chung: **số hiển thị phải bằng số nội dung thật sự đang phục vụ kênh đó**, không phải số nội dung "được đánh dấu". Đây chính là lý do B0 phải xong trước — trước B0 hai con số này khác nhau.

### 3.3. Hình dạng API

Một endpoint, một lần gọi cho cả trang (đổi tab không phải gọi lại):

```
GET /api/v1/knowledge/stats/content-counts
→ [ { type, origin, sourceId?, sourceName?, connectorKind?,
      totalActive, finCount, copilotCount, helpcenterCount } ]
```

- `origin` ∈ `MANUAL` | `IMPORT`; khi `IMPORT` thì kèm `sourceId`/`sourceName`/`connectorKind`.
- Mỗi dòng mang **cả 4 con số** thay vì nhận tham số `channel` — FE đổi tab chỉ đọc cột khác, không round-trip.
- Nguồn chưa từng sync (0 nội dung) **không xuất hiện** ở đây — FE lấy từ API `GET .../sources` sẵn có để hiện dòng "Not set up". Không nhồi 2 trách nhiệm vào một endpoint.

**Thực thi:** một truy vấn JPQL `GROUP BY type, source, sourceId` với 4 biểu thức đếm có điều kiện. Không duyệt toàn bộ bản ghi rồi gộp trong Java — dữ liệu nhỏ thật, nhưng gộp ở tầng DB là đúng chỗ và không cần nghĩ lại khi dữ liệu lớn lên.

**Phân quyền:** `knowledge:view_analytics` đã tồn tại nhưng ngữ nghĩa của nó là báo cáo hiệu suất, còn đây là điều hướng cơ bản. **Đề xuất: không gắn quyền riêng** — ai vào được Knowledge Hub thì thấy được số đếm, giống Intercom.

**Xong khi:** với một tenant có dữ liệu hỗn hợp (draft/published/archived, bật tắt các kênh khác nhau, có cả nội dung import), 4 con số trả về khớp đúng với đếm tay trong DB, **và** `finCount` khớp đúng số document phân biệt đang có chunk trong Qdrant.

---

## 4. B1.2 — Enforce ma trận kênh × loại

### 4.1. Luật

Từ ma trận Intercom đã chốt (`knowledge-feature-plan-v0.2.md` §2), sau khi B1.0 xử lý xong phần `visibility`, chỉ còn **đúng một** ràng buộc chưa được enforce:

> `helpcenterEnabled = true` chỉ hợp lệ khi `type = PUBLIC_ARTICLE`.

`finEnabled`/`copilotEnabled` hợp lệ với cả 3 loại — không cần ràng buộc gì thêm.

### 4.2. Chỗ đặt

`updateContent()` là lối vào duy nhất đặt được 3 cờ này (`CreateContentRequest` không có chúng), và bulk đã đi qua đó từ B0.4 → **enforce một chỗ là đủ**. Trả `400` kèm thông báo nói rõ vì sao, không im lặng bỏ qua.

### 4.3. Dữ liệu cũ

Phải kiểm tra và sửa các bản ghi đang vi phạm trước khi bật ràng buộc. **Khác B1.0 ở một điểm quan trọng:** `helpcenterEnabled` **không** đi vào chunk payload, nên sửa xong **không cần** chạy lại job re-sync.

**Xong khi:** bật Help Center cho một `SNIPPET` → `400`; bật cho `PUBLIC_ARTICLE` → thành công; bulk cũng chặn đúng như vậy.

---

## 5. B1.4 — Lọc `effective_from`, và Scheduling thật ra rẻ hơn tưởng

### 5.1. Phát hiện lại từ kết luận B1.3

`knowledge-feature-plan-v0.2.md` §5.4 kết luận: `effective_to` được lọc ở 4 tầng, `effective_from` **không được lọc ở đâu cả**, và vì thế "hẹn giờ bật không chạy".

Đọc lại kỹ hơn thì kết luận đó **quá bi quan**. Chunk được nạp vào chỉ mục **ngay lúc publish**, còn `effective_to` được so với `now` **tại thời điểm truy vấn**. Nếu thêm điều kiện `effective_from <= now` đối xứng với điều kiện `effective_to` đã có, thì:

- Đặt `effectiveFrom` ở tương lai → publish → chunk nằm sẵn trong chỉ mục nhưng **bị lọc ra** cho tới đúng giờ → tự động xuất hiện.
- Đặt `effectiveTo` ở tương lai → tới giờ tự động biến mất (đã chạy sẵn từ trước).

⇒ **Cả hai chiều của Scheduling cấp nội dung hoạt động mà không cần bất kỳ job nền nào.** Chỉ cần thêm một điều kiện lọc — không phải một hệ thống lập lịch như ước lượng ban đầu.

### 5.2. Việc phải làm

- Thêm điều kiện `effective_from <= now` vào cả `qdrant.py` và `opensearch.py` (đối xứng chỗ đã xử lý `effective_to`).
- Khai `effective_from` trong mapping OpenSearch — hiện `_INDEX_BODY` **chỉ khai** `effective_to`; `effective_from` đang phụ thuộc dynamic mapping, không nên dựa vào để chạy truy vấn khoảng.
- Nạp lại chỉ mục sau khi đổi mapping: dùng `POST /internal/jobs/knowledge-resync` (B0.5c) — dữ liệu đã có `effective_from` trong payload từ trước, chỉ cần vào lại index với mapping đúng.
- **Cẩn trọng:** `effective_from` mặc định = thời điểm tạo, nên mọi nội dung hiện có đều thoả `<= now`. Không có nội dung nào biến mất sau thay đổi này — nhưng phải xác nhận bằng test hồi quy, không phải bằng lập luận.

### 5.3. Phần vẫn hoãn

Scheduling **theo từng kênh** (hẹn tắt Fin nhưng giữ Copilot) vẫn ngoài phạm vi: `effective_from`/`effective_to` là cấp nội dung, không tách kênh. Muốn làm phải thêm cặp mốc thời gian cho mỗi kênh — chỉ làm khi có nhu cầu thật.

**Xong khi:** nội dung có `effectiveFrom` ở tương lai → không xuất hiện trong kết quả retrieval; sau khi qua mốc đó (chỉnh mốc về quá khứ để test) → xuất hiện, không cần publish lại.

---

## 6. B1.5 — Locale

### 6.1. Hiện trạng

- Backend: `locale` là `String` tự do, mặc định `"vi"`. Không ràng buộc, không enum.
- Frontend: `content-metadata-panel.tsx` chỉ có **2 lựa chọn** (`vi`, `en`), trong khi `knowledge-feature-plan-v0.1.md` Epic 1.9 nói "45 thứ tiếng".
- `GET /contents/search` **không có** tham số `locale` (đã đọc `KnowledgeContentController`) → có nhiều bản dịch cũng không lọc ra được.

### 6.2. Quyết định (đã chốt 2026-08-21)

**Chỉ hỗ trợ `vi` + `en`**, nhưng dựng sao cho thêm ngôn ngữ sau này là sửa **một dòng dữ liệu**, không phải sửa logic. Cụ thể:

- **Giữ `String` ở backend, không đổi thành enum.** Dự án đã ghi lại bài học thật: Hibernate sinh CHECK constraint cho cột enum và `ddl-auto=update` không tự cập nhật khi thêm giá trị — mỗi lần thêm ngôn ngữ sẽ phải `ALTER TABLE` tay. Để `String` thì backend **không cần đổi gì cả** khi mở rộng.
- Frontend: một hằng số danh sách duy nhất (mã ISO 639-1 + nhãn), đặt ở một chỗ dùng chung. Hiện chứa đúng 2 phần tử. **Mọi nơi cần danh sách ngôn ngữ đều đọc từ đây** — editor, filter, màn tạo bản dịch — không component nào tự viết lại danh sách của riêng nó.
- Thêm tham số `locale` vào API search + filter dropdown tương ứng ở UI, đọc từ cùng hằng số đó.

Kết quả: mở rộng sang ngôn ngữ thứ 3 = thêm một phần tử vào mảng đó, không đụng backend, không đụng component nào.

**Xong khi:** tạo bản dịch `en` cho một nội dung `vi`, lọc theo locale ra đúng nội dung; và thêm thử một phần tử vào hằng số danh sách thì nó tự xuất hiện ở **cả** editor lẫn filter mà không sửa gì thêm.

---

## 7. Thứ tự thực hiện

```
B1.0 (visibility thoái vai — §11.5)   ← làm trước, đụng ranh giới ACL
   │
   ├─► B1.2 (ma trận kênh × loại)   ← cùng họ "ràng buộc nhất quán", làm liền mạch
   │
   ├─► B1.1 (API đếm)               ← chặn cứng F2
   │
   ├─► B1.4 (lọc effective_from)    ← đụng cùng 2 file filter như B0.5, làm khi context còn nóng
   │
   └─► B1.5 (locale)                ← độc lập, nhỏ nhất, làm lúc nào cũng được
```

Lý do B1.0 trước B1.1: cả hai đều đụng `KnowledgeContentService`, và B1.1 đếm theo `type` — nếu quan hệ `type ↔ visibility` còn sai thì con số đếm ra cũng đang mô tả một trạng thái sai.

**Tiêu chí hoàn thành cả B1:** tất cả "Xong khi" ở trên đạt, **và** hồi quy: T1–T7 của B0 chạy lại vẫn đúng, luồng khách hàng thật (`retrieval.run(channel="fin")` trên tenant demo) vẫn trả về đúng như trước.

---

## 8. Rủi ro

| Rủi ro | Phòng |
|---|---|
| B1.0 sửa dữ liệu cũ làm nội dung đang phục vụ khách biến mất | Thứ tự bắt buộc: **nới `visibility_allowed` ở `orchestrator.py` TRƯỚC**, rồi mới dọn dữ liệu + re-sync. Làm ngược lại sẽ có một khoảng thời gian nội dung internal biến mất khỏi Fin |
| B1.0 nới `visibility_allowed` làm lọt nội dung `AGENT_ONLY` | Nới thành `["PUBLIC","INTERNAL"]`, **không** bỏ hẳn điều kiện; test riêng một bản ghi `AGENT_ONLY` đặt tay |
| B1.4 đổi mapping OpenSearch trên index đang có dữ liệu | OpenSearch **không cho** đổi kiểu field đã tồn tại — nhiều khả năng phải tạo index mới hoặc xoá + nạp lại. Xác nhận trạng thái mapping hiện tại **trước** khi lên kế hoạch thao tác, đừng giả định |
| Đổi filter ở `qdrant.py`/`opensearch.py` phá pipeline khách hàng | Hai file dùng chung cho cả track khách hàng lẫn Copilot lẫn oracle test của gap detection — chạy lại luồng khách hàng thật, đúng cách đã làm ở B0 |
| B1.1 đếm sai vì hiểu nhầm "active" | Chốt ngữ nghĩa ở §3.2 **trước khi** code; viết test so số đếm với đếm tay trong DB |
| Bỏ `visibility` khỏi API phá client đang gọi | Chỉ có frontend trong repo này gọi; kiểm tra lại toàn bộ call site trước khi bỏ |

---

## 9. Quyết định (chốt 2026-08-21)

| # | Vấn đề | Chốt |
|---|---|---|
| 1 | **B1.0** — `visibility` nên là gì sau B0? | ✅ Chốt theo ngữ nghĩa Intercom: **cờ kênh là cổng duy nhất**, `visibility` thoái vai. Chi tiết + việc phải làm ở §11.4/§11.5 |
| 2 | **B1.1** — ngữ nghĩa đếm | ✅ Theo §3.2: All = draft+published; tab kênh = published + cờ bật (đúng bằng tập chunk thật trong index) |
| 3 | **B1.4** — có lọc `effective_from` trong đợt này không? | ✅ Có — biến Scheduling từ "cần job nền" thành "một điều kiện lọc" |
| 4 | **B1.5** — danh sách ngôn ngữ | ✅ Chỉ `vi` + `en`, dựng theo §6.2 để mở rộng sau chỉ là thêm một phần tử vào mảng |

---

## 11. Mâu thuẫn phát hiện khi rà lại B1.0 — cần chốt lại trước khi code

Khi chuẩn bị implement B1.0 theo phương án (a) ở §2.4, đối chiếu lại với ma trận Intercom đã chốt ở `knowledge-feature-plan-v0.2.md` §2 thì lộ ra một mâu thuẫn **không thể bỏ qua**.

### 11.1. Hai định nghĩa "internal" đang chỏi nhau

| | Ý nghĩa "Internal" |
|---|---|
| **Intercom** | Không xuất bản lên Help Center công khai. **Fin AI Agent vẫn được dùng để trả lời khách hàng** (ma trận: Internal articles → AI Agent ✓, Snippets → AI Agent ✓). Khách không thấy link bài, chỉ thấy ghi chú "câu trả lời tổng hợp từ cả nguồn công khai lẫn nội bộ" |
| **NexusHub `visibility`** | `visibility` là ACL thật ở tầng index. Track khách hàng lọc cứng `visibility_allowed=["PUBLIC"]` (`orchestrator.py`), nên `INTERNAL` = **khách không bao giờ chạm tới** |

Hai thứ này **không cùng nghĩa**, và §2.4 phương án (a) vô tình chọn nghĩa thứ hai.

### 11.2. Hệ quả nếu cứ làm theo §2.4 (a)

Map `INTERNAL_ARTICLE → INTERNAL`, `SNIPPET → INTERNAL` sẽ khiến:

- Chunk vẫn được nạp vào index (vì `fin_enabled=true`), nhưng truy vấn của track khách hàng lọc `visibility=[PUBLIC]` → **luôn loại ra**.
- ⇒ Công tắc "Use for Fin AI" trên `INTERNAL_ARTICLE` và `SNIPPET` **không còn tác dụng gì**.

Đây **đúng bằng lớp lỗi mà B0 vừa mới sửa xong** (công tắc nói dối người dùng), chỉ là dựng lại nó ở một chỗ khác. Không thể chấp nhận.

Đồng thời nó mâu thuẫn với ma trận Intercom mà chính `v0.2` §2 đã lấy làm chuẩn, và làm Snippet mất đúng công dụng của nó (*"thông tin không muốn công khai trên Help Center, nhưng vẫn muốn cung cấp cho khách nếu họ hỏi"*).

### 11.3. Nhìn lại "lỗ hổng" ở §2 dưới ánh sáng này

Thí nghiệm ở §2.2 vẫn đúng về mặt kỹ thuật, nhưng **cách diễn giải cần chỉnh**: dưới ngữ nghĩa Intercom, một `INTERNAL_ARTICLE` **được bật Fin** thì việc Fin dùng nó trả lời khách là **đúng thiết kế**, không phải rò rỉ.

Vấn đề thật sự còn lại, hẹp hơn nhưng vẫn có thật:
1. Người dùng không hề biết bật "Use for Fin AI" trên một bài Internal nghĩa là **kiến thức trong đó có thể tới tay khách** — UI không nói gì.
2. Sau B0, cổng thật sự là `fin_enabled`, còn `visibility` là **cổng thứ hai trùng lặp** đang được gán cứng sau lưng người dùng. Hai cổng cho cùng một việc, một cái người dùng thấy, một cái không.

### 11.4. Quyết định (chốt 2026-08-21) — theo đúng ngữ nghĩa Intercom

> **Cờ kênh là cổng duy nhất. `visibility` thoái vai khỏi việc chặn track khách hàng.**

Mô hình sau khi sửa:

| Field | Vai trò sau B1.0 |
|---|---|
| `type` | Quyết định **đủ điều kiện lên Help Center** hay không (enforce ở B1.2) |
| `finEnabled` | **Cổng duy nhất** quyết định Fin có được dùng nội dung này trả lời khách hay không |
| `copilotEnabled` | Cổng duy nhất cho kênh Copilot |
| `visibility` | **Metadata mô tả** + ACL dự trữ cho `AGENT_ONLY` (dormant, `ownerId` luôn null). Không còn là cổng chặn giữa khách hàng và nội dung internal |

Hệ quả: một `INTERNAL_ARTICLE` hoặc `SNIPPET` bật Fin **được dùng để trả lời khách** — đúng thiết kế, đúng công dụng Snippet mà Intercom mô tả, và công tắc Fin có tác dụng thật trên cả 3 loại.

### 11.5. Việc phải làm theo quyết định này

1. **`orchestrator.py` (track khách hàng): nới `visibility_allowed` từ `["PUBLIC"]` thành `["PUBLIC","INTERNAL"]`.** Cổng thật là `channel="fin"` (đã có từ B0). Giữ lại điều kiện visibility chỉ để `AGENT_ONLY` không lọt — không bỏ hẳn điều kiện.
2. **Vẫn suy `visibility` từ `type`** và bỏ khỏi Create/Update API — nhưng giờ lý do khác hẳn: không phải để chặn ai, mà để field này **mô tả đúng sự thật** thay vì bị gán cứng `PUBLIC` sau lưng người dùng. Ánh xạ: `PUBLIC_ARTICLE → PUBLIC`, `INTERNAL_ARTICLE → INTERNAL`, `SNIPPET → INTERNAL`.
3. **Dọn dữ liệu cũ + re-sync** để `visibility` khớp `type` (`POST /internal/jobs/knowledge-resync?tenantId=`). Vì bước 1 đã nới điều kiện lọc, việc dọn này **không làm nội dung nào biến mất khỏi kênh Fin**.
4. **Cảnh báo trong UI (bắt buộc, thuộc F4)** — đây là biện pháp an toàn thay thế cho cổng vừa gỡ, không phải việc trang trí: khi bật "Use for Fin AI" trên `INTERNAL_ARTICLE`/`SNIPPET`, phải nói rõ *kiến thức trong nội dung này có thể được dùng để trả lời khách hàng*. Không có dòng cảnh báo này thì quyết định §11.4 chưa hoàn tất.

**Xong khi:** lặp lại kịch bản §2.2 → bài internal bật Fin **vẫn** được track khách hàng truy xuất (đúng thiết kế mới); tắt Fin → không truy xuất được; và một bài đặt `visibility=AGENT_ONLY` (đặt tay trong DB) **không** lọt vào cả track khách hàng lẫn Copilot.

---

## 12. Trích dẫn nguồn nội bộ trong câu trả lời cho khách — **đã kiểm chứng, không phải vấn đề**

Câu hỏi con của §11: nếu Fin dùng tài liệu nội bộ để trả lời khách, khách có thấy trích dẫn trỏ về tài liệu đó không?

**Đã đọc code xác nhận (2026-08-21): không.** Tin nhắn gửi khách (`orchestrator.py:726-734`) chỉ mang `assembler_output.final_text`. `citations_rendered` là field riêng, **không nằm trong payload gửi đi** — nó chỉ đi vào trace và `CitationRecord` phục vụ analytics nội bộ (Epic 4). `assembler.py` dựng `final_text` thuần từ `result_or_hedge` của từng task, không chèn thêm dấu trích dẫn nào.

Trùng đúng cách Intercom xử lý (không hiện link tài liệu nội bộ cho khách). **Không cần làm gì thêm.**

---

## 13. Kết quả thực thi (2026-08-21, hồi quy sống 2026-08-22)

Toàn bộ B1.0/B1.1/B1.2/B1.4/B1.5 đã code xong theo đúng thứ tự §7. `mvn compile` (knowledge-service), `py_compile` (3 file ai-service sửa) và `tsc --noEmit` (frontend, toàn repo) đều sạch. Ngày 2026-08-22 đã rebuild image + chạy hồi quy sống trên stack Docker thật (postgres/rabbitmq/redis/qdrant/opensearch + knowledge-service + ai-service) -- kết quả ở "Hồi quy sống" bên dưới, thay cho mục "Còn treo" cũ.

| # | Việc | File chính | Ghi chú |
|---|---|---|---|
| B1.0 | `visibility` suy từ `type`, bỏ khỏi Create/Update API | `model/Visibility.java` (`fromContentType()` -- điểm suy DUY NHẤT), `KnowledgeContentService.createContent()`, `KnowledgeSourceService.upsertContent()`, 2 DTO request | Sửa cả `KnowledgeSourceService` — phát hiện thêm cùng lớp lỗi ở luồng import (source có thể tạo `INTERNAL_ARTICLE`/`SNIPPET` nhưng trước đó luôn gán cứng `visibility=PUBLIC`), không nằm trong phạm vi §2 gốc nhưng cùng bug class nên sửa chung |
| B1.0 | `orchestrator.py`: `visibility_allowed` → `["PUBLIC","INTERNAL"]` | `app/orchestrator.py` | |
| B1.2 | `helpcenterEnabled=true` chỉ hợp lệ với `PUBLIC_ARTICLE`, 400 nếu sai | `KnowledgeContentService.updateContent()` | Không có bulk action cho `helpcenterEnabled` nên không cần sửa `KnowledgeContentBulkService` |
| B1.1 | `GET /api/v1/knowledge/stats/content-counts` | `KnowledgeStatsController`, `KnowledgeContentStatsService`, `KnowledgeContentRepository.countByTypeAndSource()` (JPQL GROUP BY, không gộp trong Java) | Không gắn permission riêng, theo §3.3. Frontend: `knowledge-stats.service.ts` (client mới, chưa có trang nào gọi — F2 sẽ dùng) |
| B1.4 | Lọc `effective_from <= now`, khai mapping tường minh ở OpenSearch | `app/clients/qdrant.py`, `app/clients/opensearch.py` | `effective_from` luôn có mặt trong payload (không nullable) nên là 1 range filter đơn giản, không cần nhánh OR như `effective_to` |
| B1.5 | Locale: hằng số dùng chung + filter `locale` ở search | `constants/locales.ts` (mới), `content-metadata-panel.tsx`, `content-filters.tsx`, `knowledge-page.tsx`, `saved-views-dropdown.tsx`, `KnowledgeContentController`/`Service` (`locale` param) | |

**Tác dụng phụ đúng ý:** bỏ Select "Visibility" khỏi `content-metadata-panel.tsx` (không còn sửa được qua API) -- thay bằng dòng hiển thị chỉ đọc, có comment giải thích tại sao.

### Hồi quy sống (2026-08-22)

Rebuild image `knowledge-service`/`ai-service` từ code B1, recreate container, cả 2 khởi động sạch (Hibernate `ddl-auto=update` không lỗi schema, Uvicorn/Tomcat lên port bình thường).

1. **Data cleanup**: chạy `knowledge-b1-data-cleanup.sql` trên DB `knowledge-service` thật -- `UPDATE 3` (1 `INTERNAL_ARTICLE` PUBLISHED của tenant `1eb6587a-...`, 2 `SNIPPET` PUBLISHED của `tenant-demo`, trước đó đều bị gán cứng `visibility=PUBLIC`). Verify lại bằng `GROUP BY tenant_id,type,visibility,status` -- khớp kỳ vọng, không còn hàng nào lệch quy tắc `fromContentType()`.
2. **Resync**: gọi `POST /internal/jobs/knowledge-resync` cho 2 tenant bị ảnh hưởng -- `{"resynced":1,"skipped":0,"failed":[]}` và `{"resynced":4,"skipped":1,"failed":[]}`. Đối chiếu Qdrant/OpenSearch sau resync: điểm dữ liệu `1eb6587a-...` lên payload `visibility=INTERNAL` đúng; 4 content PUBLISHED của `tenant-demo` không xuất hiện trong Qdrant/OpenSearch -- **không phải lỗi**, cả 4 đều `fin_enabled=false` và `copilot_enabled=false` nên bị nhánh xoá-không-nạp-lại của `handle_content_changed()` loại đúng theo thiết kế (nội dung không bật kênh AI nào thì không được index).
3. **Mapping OpenSearch (B1.4)**: `GET kb_chunks/_mapping` xác nhận `effective_from` đã là `"type":"date"` -- index cũ tương thích, không cần tạo lại.
4. **Kịch bản "Xong khi" B1.0/B1.4** (test trực tiếp filter Qdrant, dùng dữ liệu seed tenant `1eb6587a-...`, content `INTERNAL` + `fin_enabled=true` + `copilot_enabled=false`):
   - Kênh Fin (`visibility_allowed=["PUBLIC","INTERNAL"]`, `channel=fin`) → 1 kết quả (đúng: internal + Fin-enabled vẫn retrievable qua Fin).
   - Kênh Copilot (`channel=copilot`) → 0 kết quả (đúng: cờ kênh độc lập với visibility, `copilot_enabled=false` chặn dù visibility cho phép).
   - `now_ts` trước `effective_from` của chunk → 0 kết quả (đúng: chặn nội dung chưa tới hiệu lực).
   - Đổi tạm content này thành `AGENT_ONLY`, resync, test lại kênh Fin → 0 kết quả (đúng: `AGENT_ONLY` không nằm trong `visibility_allowed` ở bất kỳ track nào — xác nhận cả bằng `grep` code lẫn chạy sống). Đã khôi phục lại `INTERNAL` + resync ngay sau đó, verify đã về đúng trạng thái ban đầu.
5. **B1.1**: `GET /api/v1/knowledge/stats/content-counts` cho `tenant-demo` trả `PUBLIC_ARTICLE totalActive=3`, `SNIPPET totalActive=2`, `finCount=copilotCount=helpcenterCount=0` -- khớp 100% với đếm tay từ DB (`GROUP BY` ở bước 1).
6. **B1.2**: PATCH `helpcenterEnabled=true` trên 1 `SNIPPET` → 400; trên 1 `PUBLIC_ARTICLE` → 200 (đã revert lại `false` sau test để không đổi dữ liệu demo).
7. **B1.5**: search `locale=en` trên `tenant-demo` → 1 kết quả (đúng content `en`); `locale=vi` → 4 kết quả -- khớp phân bố DB.

Không chạy full T1–T7 (B0) trong lượt này vì cần đi qua toàn bộ luồng hội thoại (Redis debounce → orchestrator → LLM provider thật), tốn nhiều thời gian hơn scope xác minh B1; các track LLM cũng cần API key thật (`.env` hiện để trống `ANTHROPIC_API_KEY`/`OPENAI_API_KEY`/... nên không gọi được). Test ở trên cố ý bỏ qua tầng embedding/rerank, gọi thẳng filter Qdrant/OpenSearch -- đúng lớp mà B1 sửa (pre-filter ACL/scheduling), không phụ thuộc LLM provider.

**F4 cảnh báo UI bắt buộc** (§11.5 item 4) — vẫn cố ý chưa làm, thuộc giai đoạn F4 không phải B1.

---

## 10. Ngoài phạm vi B1

- Scheduling theo từng kênh (§5.3).
- Outbox cho event mất khi RabbitMQ chết (B0-F, vẫn treo).
- Dọn chunk đã hết hạn khỏi chỉ mục — hiện chúng nằm lại vĩnh viễn, chỉ bị lọc ra lúc truy vấn. Không sai kết quả, chỉ tốn chỗ; để khi nào dung lượng thành vấn đề thật.
- Toàn bộ F1–F5.
