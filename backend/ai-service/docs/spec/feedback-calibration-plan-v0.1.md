# Thu tín hiệu & hiệu chuẩn ngưỡng — kế hoạch v0.1

> **Loại tài liệu:** kế hoạch có quyết định cần chốt (cùng khuôn [`persistence-plan-v0.1.md`](./persistence-plan-v0.1.md)). Thi công xong thì ghi `✅ Chốt (ngày)` dưới từng đề xuất, không xoá file.
>
> **Nguồn hình dạng entity:** [`schema-v0.1.md`](./schema-v0.1.md) §8.1 (`FeedbackSignal`) và §3.6 (`ConfidenceThreshold`). File này không định nghĩa lại field nào.
>
> **Phụ thuộc:** cần `feedback_signals` tồn tại thật ⇒ **phải làm sau đợt 2 của [`persistence-plan-v0.1.md`](./persistence-plan-v0.1.md) §5**. Viết trước là đúng, code trước là sai thứ tự.
>
> **Trạng thái:** viết 2026-08-26. Chưa chốt gì, chưa code gì.

---

## 1. Vấn đề: hệ thống đang tự chấm điểm bằng những con số không ai kiểm chứng

Hai sự thật, cả hai đều kiểm chứng được bằng cách đọc code:

**(a) Không có một nhãn nào.** `FeedbackSignal` được `schema-v0.1.md §8.1` mô tả đầy đủ, kèm hẳn một đoạn tiêu đề "**Vì sao không còn hoãn được**", và tới hôm nay có **0 dòng code**. Không có bảng, không có module ghi, không có endpoint nhận. Toàn bộ mục đích của shadow mode (`design-criteria §10`) là sinh nhãn — nên ở trạng thái hiện tại, chạy shadow mode bao lâu cũng không tích luỹ được gì.

**(b) Ba ngưỡng chọn tay, một cái đang dùng thật, hai cái chết.** `seed_data/confidence_thresholds.py`:

| `signal_scope` | Giá trị | Thực tế trong code |
|---|---|---|
| `ANSWERABILITY` | `0.65` | **Đang dùng thật, 3 chỗ:** `orchestrator.py` (gate answerable của track INFO), `copilot/suggest.py`, `analytics/gap_detection.py` (oracle test). Nó là cổng quyết định "trả lời hay leo thang" |
| `ROUTER` | `0.75` | **Không nơi nào đọc.** `router.py` có tính `RoutedTask.confidence` (chỉ cho track READ/ACTION — INFO gán hằng số `_INFO_CONFIDENCE`), nhưng không gate nào so nó với ngưỡng này |
| `GROUNDING` | `0.80` | **Không nơi nào đọc.** Grounding hiện được quyết định bằng verdict rời rạc của verify B (`SUPPORTED`/`UNSUPPORTED`/`CONFLICTING`), không phải bằng điểm số so ngưỡng |

Điểm quan trọng của (b) không phải "hai ngưỡng thừa" — mà là: **con số duy nhất đang thật sự chặn/mở câu trả lời cho khách hàng là `0.65`, và nó là số chọn tay.** Docstring của chính file đó viết "deliberately high… biased toward escalate-when-unsure" — tức là một *ý định* được biểu đạt bằng một con số chưa từng được đo. Có thể nó đang leo thang quá nhiều (khách bị đẩy sang người thật một cách không cần thiết), có thể quá ít (bot trả lời khi không nên) — **hiện không có cách nào biết**.

Đây đúng là điều `design-criteria §6.7` đã lường trước: ngày 0 dùng ngưỡng mặc định thận trọng, rồi thay bằng `CALIBRATED` khi có 300–500 lượt gán nhãn. Vế thứ hai chưa bao giờ được bắt đầu.

---

## 2. Nguồn nhãn — bốn ứng viên, xếp theo chi phí thật

| # | Nguồn | Chi phí để có | Chất lượng nhãn | Có sẵn hôm nay? |
|---|---|---|---|---|
| **A** | **Agent chấp nhận / sửa / bỏ gợi ý Copilot** | Thấp nhất. Agent **đã** thao tác sẵn rồi; chỉ cần không vứt kết quả đi | Cao — có cả nhãn (`ACCEPTED_AS_IS`/`EDITED`/`REJECTED`) lẫn "lời giải vàng" (câu agent sửa thành) | Luồng đã chạy từ 22/08. **Tín hiệu bị vứt ngay sau khi trả response** |
| **B** | Suy ra từ shadow mode: so message `INTERNAL` (bot gợi ý) với message `OUTBOUND` agent gửi sau đó | Trung bình — cần đọc lại message-service và so chuỗi | Cao, và **không bắt agent bấm nút gì** — đúng quy tắc đã ghi sẵn ở `schema §8.1` | Chưa. Cần shadow mode chạy có traffic thật |
| **C** | Kết cục của handoff (`handoffs` đã có từ Epic 3) | Đã có dữ liệu, chỉ chưa gán nhãn | Trung bình — biết "bot đã bỏ cuộc" nhưng không biết bỏ cuộc *đúng hay sai* | Dữ liệu có sẵn. Nhưng cần người xem lại mới thành nhãn |
| **D** | `THUMBS` / `CSAT` từ end-user | Cao — cần UI, cần khách chịu bấm | Thấp và lệch (chỉ người rất hài lòng hoặc rất bực mới bấm) | Không. `schema §8.1` đã đánh dấu dormant |

**Đề xuất: làm A trước, B ngay sau, C khi có người rảnh, D không làm ở v0.1.**

Lý do A đứng đầu không phải vì nó dễ nhất, mà vì nó là nguồn duy nhất **đang tạo ra tín hiệu thật mỗi ngày mà ta đang chủ động ném đi**. Mọi nguồn khác đều cần dựng thêm thứ gì đó trước khi có tín hiệu đầu tiên.

### 2.1. Vấn đề chặn A — Copilot hiện không có gì để gắn nhãn ngược lại

Đọc `app/copilot/suggest.py`: `CopilotSuggestion` trả về `{confident, suggestion?, citations?}` — **không có định danh nào**. Agent nhận gợi ý, sửa, gửi đi; không có `suggestion_id` để nói "nhãn này thuộc gợi ý kia". Docstring quyết định 4 của module cũng nói rõ nó cố ý không ghi gì ra ngoài.

Đó là quyết định đúng lúc đó (Epic 5.1 là module cộng thêm, không đụng gì) và là thứ **phải mở lại bây giờ**. Việc tối thiểu:

1. `CopilotSuggestion` thêm `suggestion_id: UUID` (sinh lúc trả về), trả kèm response.
2. Ghi lại chính gợi ý đó (query, text, citations, `bot_version_id`, các tín hiệu đã tính: `rerank_score` đỉnh, số câu `SUPPORTED`/`UNSUPPORTED`) — **không** ghi vào `feedback_signals`, vì đó chưa phải nhãn; nhãn đến sau.
3. Một endpoint nhận kết cục: `suggestion_id` + `agent_action` + `agent_final_text`.

**Chỗ dễ sai:** `FeedbackSignal.turn_id` là `No` (không nullable) ở `schema §8.1`, mà gọi Copilot **không có `Turn` nào** — đúng như docstring quyết định 4 đã chỉ ra. Hai lựa chọn: nới `turn_id` thành nullable + thêm `source` phân biệt (`CONVERSATION` / `COPILOT`), hoặc tạo `Turn` cho mỗi lần gọi Copilot. **Đề xuất: nới nullable + thêm `source`.** Tạo `Turn` giả cho Copilot sẽ làm hỏng mọi thống kê đếm theo lượt hội thoại — một loại ô nhiễm dữ liệu rất khó phát hiện về sau.

---

## 3. Nhãn dùng để hiệu chuẩn cái gì — và nó **không** phải "độ chính xác của bot"

Chỗ này dễ nhầm nhất trong cả kế hoạch, nên nói rõ trước khi bàn mô hình.

Hiệu chuẩn không nhằm làm bot trả lời đúng hơn. Nó nhằm làm cho **điểm số mà bot tự chấm cho mình khớp với thực tế**: khi hệ thống nói "0.7", chuyện đó phải thật sự tương ứng với ~70% khả năng câu trả lời dùng được. Có tính chất đó rồi thì ngưỡng mới là một lựa chọn *đánh đổi có thể tranh luận được* (chấp nhận sai bao nhiêu % để đổi lấy bao nhiêu % câu được trả lời) thay vì một con số cãi nhau bằng cảm giác.

Cụ thể với `ANSWERABILITY`:

- **Đầu vào (x):** `top_chunk_rerank_score` — điểm rerank của chunk cao nhất, do Cohere `rerank-v4.0-pro` trả về.
- **Nhãn (y):** gợi ý/câu trả lời đó có dùng được không (`ACCEPTED_AS_IS`/`EDITED` nhẹ ⇒ 1; `REJECTED` ⇒ 0; `EDITED` nặng ⇒ cần quy ước, xem §5).
- **Kết quả:** một hàm ánh xạ điểm thô → xác suất, rồi mới chọn ngưỡng trên **xác suất**, không phải trên điểm thô.

---

## 4. Quyết định 1 — mô hình hiệu chuẩn

| Hướng | Nhận xét |
|---|---|
| **(a) Platt scaling / hồi quy logistic 1 biến** ✅ **Đề xuất** | Hai tham số, chịu được cỡ mẫu 300–500 mà không học vẹt. Đơn ánh tăng dần nên **thứ tự xếp hạng của reranker được giữ nguyên** — quan trọng, vì reranker vốn giỏi xếp hạng hơn là ra điểm tuyệt đối |
| (b) Isotonic regression | Linh hoạt hơn, bám dữ liệu sát hơn — và chính vì thế **học vẹt ở cỡ mẫu vài trăm**. Đây là lựa chọn đúng ở 5.000 nhãn, không phải 400 |
| (c) Chia bin + đếm tần suất | Dễ hiểu nhất, dựng nhanh nhất, và là **cách kiểm tra tốt** cho (a): vẽ đường quan sát so với đường mô hình. Dùng làm công cụ chẩn đoán, không làm mô hình chính |

**Đề xuất cụ thể:** (a) làm mô hình, (c) làm biểu đồ kiểm tra kèm theo. Ghi `sample_size` + `calibrated_at` vào `ConfidenceThreshold` (`schema §3.6` đã có sẵn hai field này — chúng tồn tại đúng cho việc này), đổi `source` từ `DEFAULT_CONSERVATIVE` sang `CALIBRATED`.

**Quy tắc dừng, chốt trước khi bắt đầu thu:** dưới **300 nhãn thì không hiệu chuẩn**, cứ giữ `0.65`. Hiệu chuẩn trên 80 mẫu cho ra một con số *trông có vẻ khoa học* nhưng nhiễu hơn hẳn số chọn tay ban đầu — và tệ hơn nữa, nó tạo cảm giác vấn đề đã giải quyết xong.

---

## 5. Quy ước gán nhãn — chốt trước khi thu, không chốt sau

Nhãn thu rồi mới định nghĩa là nhãn phải thu lại. Bốn quy ước, chốt một lần:

1. **`EDITED` là 1 hay 0?** Đề xuất: dùng **độ tương đồng** giữa `suggestion` và `agent_final_text` với một ngưỡng cố định — sửa nhẹ (đổi vài từ, thêm lời chào) tính **1**, viết lại gần như toàn bộ tính **0**. Chọn thước đo đơn giản, ghi rõ, và **không đổi giữa chừng** — đổi thước giữa chừng làm hỏng cả tập nhãn theo cách không sửa được.
2. **`IGNORED` không phải nhãn.** Agent không dùng gợi ý có thể vì nó sai, mà cũng có thể vì khách đã tự trả lời hoặc agent bận. Nhập nhằng ⇒ **loại khỏi tập huấn luyện**, đếm riêng như một chỉ số vận hành.
3. **Chỉ lấy nhãn của những lượt `confident=true`.** Lượt `confident=false` không sinh gợi ý nên không có gì để agent đánh giá — đưa vào sẽ làm lệch tập.
4. **Một lượt một nhãn.** Agent bấm lại nhiều lần trên cùng `suggestion_id` ⇒ lấy thao tác cuối.

---

## 6. Quyết định 2 — ngưỡng gắn với cái gì

`0.65` **không phải một con số phổ quát**. Nó là điểm trên thang riêng của Cohere `rerank-v4.0-pro`. Đổi reranker (hoặc Cohere đổi phiên bản model) thì thang điểm đổi và ngưỡng trở nên vô nghĩa — **im lặng**, không lỗi, không cảnh báo, bot chỉ đơn giản bắt đầu leo thang nhiều hơn hoặc ít hơn.

Cùng lý do đó áp cho cả bộ prompt và model generator: cùng một điểm rerank có thể dẫn tới câu trả lời dùng được hay không tuỳ generator.

**Đề xuất: mỗi hàng `ConfidenceThreshold` chỉ có hiệu lực cho một cặp `(bot_version_id, model bộ retrieval)`.** `schema §3.6` đã có `bot_version_id` — vế còn thiếu là ghim **model reranker** vào chính `bot_version` (thuộc `runtime_limits` hoặc một field cạnh nó). Chưa ghim thì ngưỡng đã hiệu chuẩn vẫn có thể bị dùng nhầm cho một cấu hình khác.

**Hệ quả không dễ chịu, nói thẳng:** đổi reranker ⇒ ngưỡng cũ **không mang theo được**, phải thu lại nhãn. Đó là giá thật của việc dùng model bên thứ ba làm cổng quyết định, và giá này phải được biết trước khi đổi model chứ không phải phát hiện sau.

---

## 7. Hai ngưỡng chết — nối vào hay xoá đi

`ROUTER: 0.75` và `GROUNDING: 0.80` đang tồn tại mà không nơi nào đọc (§1b). Để nguyên là tệ nhất trong ba lựa chọn: người đọc code tin rằng có một cổng router đang chạy, trong khi không có.

| | `ROUTER` (0.75) | `GROUNDING` (0.80) |
|---|---|---|
| **Nối vào** | Có ý nghĩa **từ M3.2 trở đi** — track READ/ACTION mới có `confidence` tính thật (`router.py`: INFO gán hằng số). Router chọn sai tool ở tier hành động là loại lỗi đắt | Không rõ nối vào đâu. Grounding hiện quyết định bằng verdict rời rạc của verify B; ép thành điểm số để so ngưỡng là **thêm một tầng số giả** giữa hai đầu vốn đã rời rạc |
| **Đề xuất** | **Giữ, và nối vào ở M3.2** — kèm một dòng ghi chú trong `seed_data/confidence_thresholds.py` nói rõ "chưa nối, dùng từ M3.2", để không ai tưởng nó đang chạy | **Xoá khỏi seed** và ghi vào `schema §3.6` rằng `GROUNDING` là giá trị enum dormant. Khi nào có tín hiệu grounding liên tục thật (vd tỉ lệ câu `SUPPORTED`) thì thêm lại — lúc đó nó mới có ý nghĩa |

---

## 8. Thứ tự thi công & tiêu chí xong

| # | Việc | Xong khi |
|---|---|---|
| C.1 | Bảng `feedback_signals` (+ nới `turn_id` nullable + thêm `source`), cập nhật `schema §8.1` | Migration chạy sạch; `schema §8.1` phản ánh đúng hình dạng thật |
| C.2 | `CopilotSuggestion` thêm `suggestion_id`, ghi lại gợi ý + tín hiệu đã tính | Gọi Copilot 1 lần ⇒ có 1 bản ghi tra lại được bằng `suggestion_id`, kèm `top_chunk_rerank_score` |
| C.3 | Endpoint nhận kết cục (`suggestion_id`, `agent_action`, `agent_final_text`) + hợp đồng vào `api-contract-v0.1.md §2.2` | Frontend gọi được theo doc mà không phải đọc Python |
| C.4 | Frontend gắn tín hiệu vào thao tác có sẵn của agent | **Agent không phải làm thêm thao tác nào** — nhãn sinh ra từ việc họ vốn đã làm |
| C.5 | Chờ đủ ≥300 nhãn hợp lệ (theo §5) | Có số đếm nhìn được, không phải đoán |
| C.6 | Script hiệu chuẩn + biểu đồ kiểm tra, ghi hàng `ConfidenceThreshold` mới | Có biểu đồ quan sát-so-mô hình; `source=CALIBRATED`, `sample_size`/`calibrated_at` điền thật |
| C.7 | Suy nhãn từ shadow mode (nguồn B) | So `INTERNAL` vs `OUTBOUND` theo quy tắc `schema §8.1`, sinh nhãn `derived_automatically=true` |

C.4 là chỗ dễ hỏng nhất và không phải vì lý do kỹ thuật: nếu việc gán nhãn tốn thêm một cú bấm của agent, tập dữ liệu sẽ nhỏ và **lệch** (chỉ những ca đáng bực mới được bấm). `schema §8.1` đã chọn đúng hướng ngay từ đầu — "suy ra tự động, không bắt agent bấm nút" — giữ đúng nguyên tắc đó.

---

## 9. Cái cố ý KHÔNG làm

- **Không** làm `THUMBS`/`CSAT` (nguồn D). Chi phí cao, nhãn lệch, và đã dormant trong schema.
- **Không** hiệu chuẩn `ROUTER`/`GROUNDING` ở đợt này — xem §7.
- **Không** tự động đổi ngưỡng theo dữ liệu (online calibration). Ngưỡng đổi phải là hành động có chủ ý, gắn với một `bot_version` cụ thể; ngưỡng tự trôi là thứ không rollback được.
- **Không** dùng LLM để chấm nhãn thay người. Nhãn là điểm neo với thực tế; để mô hình tự chấm cho mình là bỏ mất chính cái neo đó.

---

## 10. Việc cần bạn xác nhận trước khi code

1. **§2.1 — mở lại quyết định 4 của `copilot/suggest.py`** (module đang cố ý không ghi gì ra ngoài) để thêm `suggestion_id` + ghi lại gợi ý? (Đề xuất: có. Đây là nguồn nhãn rẻ nhất đang có và hiện đang bị vứt đi.)
2. **§2.1 — `FeedbackSignal.turn_id` nới thành nullable + thêm `source`, thay vì tạo `Turn` giả cho Copilot?** (Đề xuất: nới nullable.)
3. **§5.1 — quy ước `EDITED` nhẹ = 1 / `EDITED` nặng = 0 bằng độ tương đồng có ngưỡng cố định?** (Đề xuất: có, và chốt thước đo trước khi thu nhãn đầu tiên.)
4. **§7 — xoá `GROUNDING` khỏi seed, giữ `ROUTER` kèm ghi chú "dùng từ M3.2"?** (Đề xuất: có.)
