# Hướng dẫn các việc còn lại — chỉ bạn làm được

> Nguồn: rút ra từ `knowledge-w1-master-execution-plan-v1.0.md` (Cổng E, §DEC-1). File này KHÔNG thay thế tài liệu gốc — chỉ đóng vai trò checklist thao tác + kết quả mong đợi, để bạn không phải đọc lại 600 dòng mỗi lần muốn biết "giờ làm gì".
>
> Mọi phần code/backend/test tự động **đã xong** (xem báo cáo trước). Hai việc dưới đây bị chặn vì lý do khác nhau: E cần **mắt và tay bạn trên UI thật** (chủ trương không dùng trình duyệt để tự kiểm frontend), DEC-1 cần **thời gian trôi qua thật** (không thể giả lập "site có đổi theo tuần không").

---

## Phần 1 — Cổng E: 6 điểm tự kiểm UI

Điều kiện máy đã đạt: `npm run build` 27/27 route xanh, `npm run lint` không phát sinh lỗi mới. Còn lại là bạn tự bấm.

Vào **Manage sources** trong ứng dụng, rồi làm theo thứ tự dưới (thứ tự này để E1 tạo ra dữ liệu cho E2, E3, E6 dùng luôn).

### E1 — Wizard tạo nguồn Website

**Làm:** Bấm tạo nguồn mới → chọn kiểu **Website Crawl** (không phải PDF) → đi hết wizard: URL → chọn chế độ (Single page / Sitemap / Crawl) → nếu chọn Sitemap hoặc Crawl thì có thêm bước giới hạn số trang & pattern → Review (xem lại JSON config trước khi gửi) → Tạo.

**Kỳ vọng:**
- Chọn **Single page** → wizard chỉ có 3 bước (bỏ qua bước Limits).
- Chọn **Sitemap** hoặc **Crawl** → đủ 4 bước.
- Bước Review hiển thị đúng config sẽ gửi (URL, mode, maxPages, pattern...), không phải hiện lại y nguyên form nhập.
- Sau khi tạo, nguồn mới xuất hiện ngay trong danh sách Manage sources, đúng tên/URL vừa nhập.

**Gợi ý cho DEC-1:** dùng luôn một website thật liên quan tới sản phẩm/dịch vụ của bạn (không phải trang test như `quotes.toscrape.com`) — vì số liệu từ nguồn này sẽ được tái dùng ở Phần 2. Chọn chế độ **Crawl** hoặc **Sitemap** với `maxPages` đủ lớn (>30) để câu hỏi 1 của DEC-1 có ý nghĩa.

---

### E2 — Tiến độ sync

**Làm:** Ở nguồn vừa tạo (hoặc nguồn bất kỳ), bấm **Sync**.

**Kỳ vọng:**
- Cột Progress / Last synced đổi thành thanh tiến độ ngay lập tức (không phải đứng im).
- Số **nhích lên dần** qua các lần poll (~2 giây/lần) — ví dụ 3/25 → 8/25 → 15/25...
- Khi xong, tự chuyển sang tóm tắt kiểu "X mới, Y cập nhật, Z không đổi", **không nhảy thẳng từ 0% lên 100%**.

**Nếu sai** (đứng im rồi nhảy thẳng 100%, hoặc số không đổi): đây là bug ở polling logic — báo lại cho tôi kèm ảnh chụp hoặc mô tả chính xác đã thấy gì.

---

### E3 — Sửa & xoá nguồn

**Làm:**
1. Bấm **Edit** trên một nguồn → đổi một trường (ví dụ tên) → lưu.
2. Bấm **Delete** trên một nguồn **đã có content** (không phải nguồn rỗng vừa tạo) → xem hộp thoại xác nhận, **không bấm xác nhận xoá thật nếu đó là nguồn bạn còn cần**.

**Kỳ vọng:**
- Edit: giá trị mới hiển thị lại đúng ngay sau khi lưu (không cần refresh trang).
- Delete: hộp thoại hiện đúng **số lượng content** sẽ bị xoá kèm (ví dụ "Xoá nguồn này sẽ xoá luôn 12 bài viết"), số này phải khớp với số bạn thấy trong danh sách content của nguồn đó.

**Nếu sai** (số hiển thị không khớp số thật, hoặc modal không cho lựa chọn "xoá luôn N bài"): báo bug, đừng tự xoá để "thử cho chắc" trên nguồn có dữ liệu thật.

---

### E4 — Restore version nội dung

> **Điều kiện bắt buộc, dễ bỏ sót:** version **chỉ** bắt đầu được ghi từ khi content đã **PUBLISHED ít nhất 1 lần** (`KnowledgeContentService.updateContent()`: "Chỉ nội dung ĐÃ PUBLISHED mới cần đồng bộ lại — DRAFT chưa từng được index"). Sửa hay sync lại một bài đang **DRAFT** bao nhiêu lần cũng **không** tạo version nào — không phải bug, chỉ là chưa đủ điều kiện.

**Làm:**
1. Mở một bài đang DRAFT (ví dụ bài vừa crawl ở E1) → bấm **Publish** → tạo sẵn **version #1** (trigger `PUBLISH`).
2. Sửa 1 chữ trong nội dung rồi lưu → vì giờ đã PUBLISHED, thao tác này tạo **version #2** (trigger `EDIT`).
3. Vào tab lịch sử phiên bản (`content-versions-panel`) → bấm **Restore** ở một phiên bản **không phải phiên bản mới nhất**.

**Kỳ vọng:**
- Nút Restore **không xuất hiện** ở phiên bản mới nhất (đây là chủ ý thiết kế, không phải bug — xem giải thích trong tài liệu gốc: bản ghi đầu tiên trong danh sách là ảnh của trạng thái hiện tại).
- Bấm Restore ở phiên bản cũ hơn → nội dung hiển thị trên trang **đổi ngay lập tức** sang nội dung của phiên bản đó.

**Nếu sai** (Restore hiện ở bản mới nhất, hoặc bấm xong nội dung không đổi): báo bug.

---

### E5 — Duyệt & Help Center hàng loạt

**Làm:**
1. Dùng filter **"Cần duyệt"** (Review) trong danh sách content.
2. Chọn nhiều content (bao gồm ít nhất 1 bài **không phải** Public article) → bấm bulk action **"Change Help Center state"**.

**Kỳ vọng:**
- Filter "Cần duyệt" chỉ ra đúng các bài có trạng thái `PENDING_REVIEW`, không lẫn bài khác.
- Bulk action chạy thành công cho các bài hợp lệ; bài **không phải Public article** báo lỗi **riêng lẻ cho từng item đó** (không làm hỏng cả loạt, không im lặng bỏ qua).

**Nếu sai:** báo bug kèm bạn đã chọn những item nào.

---

### E6 — Trang chi tiết nguồn (bonus, không thuộc 5 điểm gốc nhưng vẫn cần bạn kiểm)

**Làm:** Vào trang chi tiết của nguồn Website Crawl vừa tạo ở E1.

**Kỳ vọng:**
- Liệt kê đúng các trang đã crawl, đúng số lượng khớp với `pages_created` của lần sync gần nhất.
- Mỗi trang có trạng thái riêng.
- Link "Source page" mở đúng URL gốc trên site thật (không phải link nội bộ).

---

### Cổng E — coi như xong khi nào?

Khi cả 6 mục trên đều đúng như kỳ vọng. Nếu có mục sai, cứ báo cho tôi — không cần tự sửa, tôi sẽ sửa và báo lại kết quả.

---

## Phần 2 — DEC-1: quyết có làm giai đoạn G (auto-publish) không

Đây là **quyết định sản phẩm**, không phải kỹ thuật — không ai làm thay bạn được, kể cả khi có đủ số liệu.

### Điều kiện: đã dùng thật nguồn Website Crawl bạn tạo ở E1 ít nhất vài ngày, tốt nhất ≥ 3 ngày.

### 4 câu hỏi cần trả lời bằng số

| # | Câu hỏi | Cách lấy số | Khi nào làm được |
|---|---|---|---|
| **1** | Một lần crawl ra bao nhiêu trang? | Xem `pages_created` ở lịch sử run của nguồn (E2/E6) | **Ngay sau lần sync đầu tiên** — không cần chờ |
| **2** | Tỉ lệ trang cần sửa tay là bao nhiêu? | Mở **20 bài** mới crawl gần nhất, tự đọc, đếm bài có rác (menu lọt vào nội dung, trang lỗi 404 nhưng trả 200, trang trùng nội dung, trang rỗng) | **Ngay sau khi có ≥20 trang** — 1 buổi ngồi đọc là xong, không cần chờ ngày |
| **3** | Site nguồn có thật sự đổi theo thời gian không? | Sau **đúng 1 tuần** kể từ lần sync đầu, bấm Sync lại, xem `pages_updated` trong run mới | **Bắt buộc phải chờ ~1 tuần** — đây là số duy nhất không thể rút ngắn, vì nó đo tốc độ thay đổi thật của website, không phải đo hệ thống |
| **4** | Có ai chịu trách nhiệm duyệt hàng đợi "Cần duyệt" không? | Tự hỏi trong nhóm/tổ chức của bạn, không giả định | **Ngay bây giờ** — đây là câu hỏi tổ chức, không phải câu hỏi kỹ thuật |

**Luật quyết (đã định sẵn trong kế hoạch, không cần bàn lại):**
- Câu 2 là **quyền phủ quyết**: nếu ≥ 10% trang cần sửa tay → **BỎ G**, bất kể 3 câu kia ra sao.
- Nếu không rơi vào trường hợp phủ quyết: từ 2 trong 3 câu còn lại nghiêng về "bỏ" → cũng bỏ.

**Bảng tra nhanh:**

| Câu | Nghiêng LÀM G | Nghiêng BỎ G |
|---|---|---|
| 1 | > 30 trang/lần | ≤ 20 trang/lần |
| 2 | < 5% cần sửa | **≥ 10% → bỏ ngay, không cần xem câu khác** |
| 3 | có trang đổi đều đặn | ~100% `unchanged` sau 1 tuần |
| 4 | có người + có nhịp duyệt cụ thể | không ai duyệt |

### Cách làm nhanh nhất với quỹ thời gian eo hẹp

1. **Hôm nay:** tạo nguồn thật ở E1 (nếu chưa), sync lần đầu → có ngay số cho câu 1.
2. **Hôm nay hoặc ngày mai:** đọc 20 bài → có ngay số cho câu 2. **Nếu ra ≥10% rác, dừng luôn — khỏi cần chờ câu 3, kết luận đã là BỎ G (hoặc cân nhắc G0 bên dưới).**
3. **Hôm nay:** hỏi trong nhóm ai duyệt → có ngay số cho câu 4.
4. **Đúng 1 tuần sau** (đặt lịch nhắc): bấm Sync lại nguồn đó → đọc `pages_updated` → có số cho câu 3.
5. Điền cả 4 số + kết luận vào đúng đoạn `> **Kết luận DEC-1:**` trong `knowledge-w1-master-execution-plan-v1.0.md` (dòng ~358). Đây là nơi duy nhất tài liệu gốc yêu cầu ghi lại quyết định.

### Nếu phân vân, có lựa chọn thứ 3: G0

Nếu số liệu không rõ ràng (ví dụ câu 2 ra 6-9%, hoặc câu 3/4 không dứt khoát), tài liệu gốc đề xuất **G0** thay vì G: chỉ báo "trang X đã thay đổi trên nguồn" cho người dùng tự vào cập nhật, **không** tự động publish. Đạt ~80% giá trị của G với ~0% rủi ro. Chi phí build: ~4 giờ (tôi có thể làm ngay khi bạn quyết chọn hướng này, không cần chờ gì thêm).

---

## Việc không nằm trong 2 phần trên — tuỳ chọn, không bắt buộc

- **UI bật auto-sync (Stage H):** backend đã xong, nhưng chưa có ô bật/tắt trong wizard hay modal sửa nguồn — muốn bật phải gọi `PATCH /sources/{id}` bằng tay. Nếu bạn muốn dùng auto-sync qua UI, báo tôi làm thêm (không phụ thuộc DEC-1).
- **Test nguồn PDF_UPLOAD với auto-sync:** kỹ thuật cho phép nhưng gần như vô nghĩa (URL S3 của PDF không đổi) — bỏ qua, không cần làm.

---

## Tóm tắt việc bạn cần làm, theo thứ tự

1. [ ] E1: tạo 1 nguồn Website Crawl **thật** (dùng lại luôn cho DEC-1).
2. [ ] E2: Sync nguồn đó, quan sát thanh tiến độ.
3. [ ] E3: thử Edit + xem hộp thoại Delete (không cần xoá thật).
4. [ ] E4: thử Restore trên 1 bài có ≥2 version.
5. [ ] E5: thử filter "Cần duyệt" + bulk Help Center.
6. [ ] E6: xem trang chi tiết nguồn.
7. [ ] DEC-1 câu 1: đọc `pages_created` (có ngay sau bước 2).
8. [ ] DEC-1 câu 2: đọc 20 bài, đếm % rác.
9. [ ] DEC-1 câu 4: hỏi trong nhóm ai duyệt.
10. [ ] Đặt lịch nhắc 1 tuần sau → Sync lại → DEC-1 câu 3.
11. [ ] Điền kết luận DEC-1 vào tài liệu gốc.

Bất kỳ mục nào ra kết quả khác kỳ vọng — báo lại, tôi sửa và xác nhận lại với bạn.
