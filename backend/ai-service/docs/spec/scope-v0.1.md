# Phạm vi MVP (v0.1) — AI CSKH

> Tài liệu con của [design-criteria.md](../reference/design-criteria.md). Đây là bước 1 trong lộ trình: chốt phạm vi cụ thể trước khi thiết kế schema (bước 2) và hợp đồng API (bước 3).

---

## 1. Ngành mẫu

**SaaS/phần mềm** — tenant là một công ty bán phần mềm theo gói (subscription), end-user là khách hàng của họ.

Lý do chọn: đây là ngành đại diện, không phải khách hàng thật của NexusHub tại thời điểm này. Chọn SaaS vì độ phức tạp dữ liệu vừa phải (không nhiều thực thể như e-commerce — không có đơn hàng/vận chuyển/tồn kho), đủ để thiết kế đầy đủ 3 track (info/read/action) mà không bị ngợp bởi số lượng entity. Khi schema/pipeline đã chạy được với SaaS, việc mở sang ngành khác là đổi taxonomy + tool registry, không phải đổi kiến trúc — đúng tinh thần "tenant tự cấu hình" đã đặt ra ở §1.2 của design-criteria.md.

---

## 2. Phạm vi track/tier v0.1 (đã chốt)

| Track | Trong phạm vi | Ghi chú |
|---|---|---|
| **Info** | ✅ | RAG trên KB công khai (bảng giá, docs, policy) |
| **Read** | ✅ | Tra cứu dữ liệu cá nhân end-user qua API — Tier 0 |
| **Action** | ✅ (chỉ Tier 0–1) | Ghi nhẹ, hoàn tác được |
| Action Tier 2–3 | ❌ | Xác nhận, step-up auth, Saga — để v0.2+ |
| Đa-task có phụ thuộc (DAG) | ❌ | Task độc lập song song thì vẫn trong phạm vi; task *phụ thuộc nhau* thì không |

---

## 3. Danh sách use case cụ thể

### 3.1. Track Info (không đụng dữ liệu cá nhân)

| # | Use case | Câu hỏi mẫu | Nguồn | ACL |
|---|---|---|---|---|
| 1 | Hỏi giá gói / so sánh gói | "gói Pro với Team khác gì?" | KB — bảng giá | tenant-level, public |
| 2 | Hướng dẫn dùng tính năng | "làm sao tạo webhook?" | KB — docs sản phẩm | tenant-level, public |
| 3 | Hỏi chính sách chung | "đổi gói giữa kỳ tính phí thế nào?" | KB — policy | tenant-level, public |

### 3.2. Track Read (Tier 0 — đọc dữ liệu cá nhân)

| # | Use case | Câu hỏi mẫu | Tool/API | ACL |
|---|---|---|---|---|
| 4 | Tra hoá đơn / lịch sử thanh toán | "hoá đơn tháng 7 của tôi bao nhiêu?" | `GetInvoices(end_user_id)` | owner-level |
| 5 | Tra gói hiện tại + ngày gia hạn | "tôi đang dùng gói gì, khi nào hết hạn?" | `GetSubscription(end_user_id)` | owner-level |
| 6 | Tra trạng thái tài khoản | "tài khoản tôi có bị khoá không?" | `GetAccountStatus(end_user_id)` | owner-level |

### 3.3. Track Action (Tier 1 — ghi nhẹ, hoàn tác được)

| # | Use case | Câu hỏi mẫu | Tool/API | Vì sao Tier 1 (không phải cao hơn) |
|---|---|---|---|---|
| 7 | Đổi email **nhận thông báo** | "đổi email nhận thông báo sang X" | `UpdateNotificationEmail(end_user_id, email)` | Không ảnh hưởng đăng nhập/bảo mật; đổi lại được ngay |
| 8 | Gửi lại link đặt lại mật khẩu | "quên mật khẩu, gửi lại giúp tôi" | `SendPasswordResetLink(end_user_id)` | Chỉ gửi link qua kênh đã xác thực sẵn (email đăng ký) — **không tự đổi mật khẩu** |

**Điểm cố ý:** #7 tách biệt khỏi "đổi email đăng nhập" — đó là hành động chạm vào định danh bảo mật, xếp Tier 2, nằm ngoài phạm vi v0.1 (xem §4). Ranh giới này phải giữ nguyên khi thiết kế tool registry, không được gộp chung một hàm `UpdateEmail`.

**8 use case, 3 track, đúng như đã chốt.**

---

## 4. Ngoài phạm vi v0.1 (tường minh, không phải bị quên)

| Use case | Vì sao loại | Dự kiến |
|---|---|---|
| Đổi/huỷ gói (subscription) | Tier 2 — tài chính, khó hoàn tác | v0.2 |
| Hoàn tiền theo tỷ lệ (prorate) | Tier 2 | v0.2 |
| Đổi email **đăng nhập** / đổi mật khẩu trực tiếp | Tier 2 — chạm bảo mật | v0.2 |
| Xoá tài khoản / xoá dữ liệu | Tier 3 — bắt buộc handoff | v0.3+ |
| "Huỷ gói và hoàn tiền phần còn lại" (task phụ thuộc) | Cần DAG + Saga | v0.2 |
| Kênh ngoài text chat (voice, v.v.) | Chưa cần cho việc chứng minh pipeline | Chưa xếp lịch |

---

## 5. Giả định đi kèm (không block, nhưng cần biết là giả định)

- **Kênh giao tiếp v0.1:** một kênh text-based duy nhất (web chat), qua Channel Gateway đã có trong kiến trúc. Không thiết kế riêng cho đa kênh ở bước này — trừu tượng hoá kênh đã nằm sẵn trong §3 của design-criteria.md.
- **Ngôn ngữ:** tiếng Việt. Ảnh hưởng trực tiếp tới rủi ro verifier NLI đã nêu ở §6.4/§13 — không đổi.
- **Số tenant thử nghiệm:** 1 tenant mẫu (dữ liệu giả lập theo kịch bản SaaS) để chạy hết pipeline trước khi mở tenant thật, khớp với đường cold-start ở §10.

---

## 5b. Shadow mode — quyết định và hệ quả lên phạm vi

**Quyết định:** v0.1 **có** shadow mode, triển khai đủ cơ chế (`BotVersion.rollout_stage` + `Turn.visibility_mode` + `FeedbackSignal`).

**Nhưng giá trị ở v0.1 khác với kịch bản §10 của design-criteria.md — cần nói rõ để không kỳ vọng sai.** §10 giả định có agent thật xử lý hội thoại thật để bot "bám theo". Với 1 tenant mẫu và dữ liệu giả lập (§5), không có luồng hội thoại hữu cơ nào như vậy.

Giá trị thật ở v0.1: **biến việc test tay thành dữ liệu hiệu chuẩn**. Người phát triển đóng vai end-user gửi tin, xem gợi ý của bot, chấp nhận/sửa/bỏ — mỗi lần là một nhãn. Đây chính là cách gom 300–500 lượt gán nhãn mà §6.7 đòi để hiệu chuẩn ngưỡng, thay vì test xong rồi dữ liệu bay mất.

### Hệ quả lên phạm vi

| Thay đổi | Chi tiết |
|---|---|
| **`FeedbackSignal` không còn hoãn được** | Trước đây xếp vào "vòng ngoài, hoãn sang v0.2". Nhưng toàn bộ mục đích shadow mode là sinh nhãn — không có chỗ chứa nhãn thì shadow vô nghĩa. Đã kéo vào v0.1 ([schema-v0.1.md §8](./schema-v0.1.md)). |
| **Thêm 4 nấc rollout** | `SHADOW → LIMITED → EXPANDED → FULL`, ánh xạ sang §10. Nấc cũng quyết định tier nào được bật — thay cho việc bật/tắt thủ công từng `ToolDefinition.is_active`. |
| **3 quy tắc hành vi riêng** | Không chuyển trạng thái conversation · điều kiện kích hoạt bot đảo ngược (chạy trên `AGENT_HANDLED`) · track ACTION dừng ở đề xuất, không thực thi. Chi tiết ở schema-v0.1.md §4.1.1. |

### Giới hạn đã biết (không phải thiếu sót — cần test bằng cách khác)

- **Không test được task sống xuyên lượt** (§5.5, Case 11): bot đề xuất câu hỏi lại nhưng câu đó không được gửi → không bao giờ có câu trả lời quay lại. Nhánh `NEEDS_INFO → user trả lời → nối lại` không chạy trong shadow.
- **Không test được đường thực thi action** (idempotency, audit, reversal) — chỉ test được router chọn đúng tool và trích đúng tham số.

Hai nhánh này phải kiểm bằng test trực tiếp ở `rollout_stage` cao hơn.

---

## 6. Ánh xạ use case → service (đóng vòng lại với kiến trúc)

Kiểm tra nhanh: 8 use case này có chạm đủ các service cốt lõi trong design-criteria.md §3 không?

| Service | Có bị chạm bởi v0.1 không |
|---|---|
| Channel Gateway | ✅ mọi use case |
| Intent Router (+ coverage check) | ✅ — kể cả taxonomy đóng (read/action) lẫn không cần intent (info) |
| Retrieval/RAG (hybrid, ACL, rerank, citation) | ✅ use case 1–3 |
| Tool/Action Service (tier, authz, idempotency) | ✅ use case 4–8 |
| Verification (tất định + model khác lớp) | ✅ toàn bộ track info; template render cho track read/action |
| Assembler | ✅ khi 2 use case độc lập xuất hiện cùng lượt (vd #4 + #1) |
| Human Handoff | ✅ mọi track khi gate không đạt |
| Saga | ❌ không cần — không có action nhiều bước phụ thuộc ở v0.1 |
| Policy Engine | ⚠️ tối thiểu — chưa có chủ đề cấm rõ ràng ở SaaS mẫu, nhưng khung vẫn nên có sẵn |

**Kết luận:** 8 use case đủ để chạm hầu hết service cốt lõi, trừ Saga (đúng như đã chốt — Tier 2 nằm ngoài phạm vi). Không cần thêm use case để "phủ kiến trúc" — phạm vi này đã cân đối.

---

## 7. Tool Connector — quyết định v0.1

Cơ chế đầy đủ (INTERNAL vs EXTERNAL, tự động hoá auth) đã thiết kế ở [design-criteria.md §7.4](../reference/design-criteria.md#74-tool-connector--hai-loại-đích-một-cơ-chế-auth-tự-động-hoá) — đó là quyết định kiến trúc lâu dài, không riêng v0.1.

**Quyết định cho v0.1:** dùng **mock/stub**. Use case #4–8 (§3.2, §3.3) trả dữ liệu giả lập cứng trong code, không có HTTP client gọi ra ngoài, không mã hoá secret, không OAuth flow. Khớp với giả định "1 tenant mẫu, dữ liệu giả lập" ở §5.

**Điều kiện bắt buộc khi thiết kế schema ở bước 2:** Tool Registry vẫn phải có sẵn field `connector_kind` (`MOCK | INTERNAL | EXTERNAL`), luôn set `MOCK` ở v0.1 — để khi mở sang v0.2 (bật EXTERNAL thật, và cả INTERNAL cho các capability nội bộ như gọi notification-service) chỉ cần đổi giá trị + điền cấu hình, **không phải migrate schema**. Đây là lý do phải bàn cơ chế đầy đủ ngay từ bây giờ dù chưa cài đặt — schema thiết kế sai ở bước 2 sẽ phải sửa lại tốn kém hơn nhiều so với việc thiết kế đúng ngay từ đầu.

---

*Bước tiếp theo (bước 2): thiết kế data contract — schema cho `Task`, `Conversation`, `KBChunk`, `Citation`, `Tool Registry` (kèm `connector_kind` dự phòng), `ActionAudit`, `Trace` — dựa trên đúng 8 use case này, không phải thiết kế trừu tượng.*
