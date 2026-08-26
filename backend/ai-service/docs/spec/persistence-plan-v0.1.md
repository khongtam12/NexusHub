# Persistence — chốt quyết định 4.0 đã hoãn

> **Loại tài liệu:** kế hoạch có quyết định cần chốt. Theo quy ước ở [`../README.md`](../README.md), khi thi công xong file này **không xoá** — ghi `✅ Chốt (ngày)` ngay dưới từng đề xuất, kèm chỗ nào làm khác kế hoạch và vì sao, đúng khuôn [`../reference/phase4-orchestrator-plan-v0.1.md`](../reference/phase4-orchestrator-plan-v0.1.md) đã làm.
>
> **Nguồn hình dạng entity:** [`schema-v0.1.md`](./schema-v0.1.md). File này **không** định nghĩa lại field nào — chỉ quyết định *lưu ở đâu, bằng gì, theo thứ tự nào*. Nếu thấy hai file lệch nhau, `schema-v0.1.md` là nguồn đúng.
>
> **Trạng thái:** viết 2026-08-26. Chưa chốt gì, chưa code gì.

---

## 0. Vì sao là bây giờ, không phải lúc khác

Quyết định này đã được hoãn **có chủ đích** một lần, và lần đó là đúng: `phase4-orchestrator-plan-v0.1.md §1` chọn hướng (b) — giữ `Turn`/`Task` trong bộ nhớ suốt một lượt, không ghi DB — vì phạm vi M3.1 (một use case INFO, một lượt, không có task sống xuyên lượt) thật sự không cần. Cùng lúc đó đã dựng sẵn `app/bot_version.py` làm ranh giới để lúc có DB thì chỉ sửa bên trong một hàm.

Điều kiện gỡ hoãn đã ghi rõ ngay lúc hoãn: *"persistence thật là việc bắt buộc phải làm trước khi bắt đầu M3.2, không phải để đó"*. M3.1 đã đóng từ 2026-08-18. Nhánh Knowledge Hub (M3½) chạy xen vào 20–26/08 và **cố ý không mở lại** quyết định này — `Milestone.md` 3.5e chỉ thêm 2 collection Mongo append-only cho Epic 3/4, không phải giải pháp thay thế.

Nên bây giờ nó là thứ chặn nhiều nhất: **M3.2** (Read tier 0 cần `Task` tồn tại thật để tra cứu tiếp), **multi-turn** (`NEEDS_INFO` xuyên lượt), **M4** (hiệu chuẩn cần `FeedbackSignal` gắn với `Turn`), **eval harness** (cần `BotVersion` là hàng dữ liệu chứ không phải hằng số). Bốn thứ, một nút.

---

## 1. Vấn đề chính xác là gì — không phải "chưa có DB"

"Chưa có DB" là mô tả sai, dễ dẫn tới giải pháp sai (chọn đại một DB rồi đổ hết vào). Vấn đề thật là **ba hệ quả cụ thể đang nhìn thấy được trong code hôm nay**:

| # | Hệ quả | Nhìn thấy ở đâu | Nó làm hỏng cái gì |
|---|---|---|---|
| 1 | `open_tasks` truyền vào Router **luôn là `[]`** | `orchestrator.py` | Nhánh task sống xuyên lượt (`schema §5.5`, `§4.2 Task.last_touched_turn_id`) chưa bao giờ chạy một lần nào. Không phải "chưa test" — là **chưa tồn tại**. `CLARIFY` trong thang leo (`design-criteria §8.1`) vì thế cũng không bao giờ có nghĩa: hỏi lại khách rồi không có chỗ nhớ đã hỏi gì |
| 2 | `handoffs`/`citations` trên Mongo đang giữ `turn_id`/`task_id` **trỏ vào hư không** | `clients/analytics_store.py` — `HandoffRecord.turn_id`, `CitationRecord.turn_id`/`task_id` | UUID sinh trong bộ nhớ, không có hàng `Turn` nào tương ứng ở bất kỳ đâu. Dữ liệu Epic 3/4 **đã và đang tích luỹ thật** với khoá ngoại mồ côi. Càng để lâu càng nhiều bản ghi không join lại được — xem §8 |
| 3 | `BotVersion` là hằng số Python | `app/bot_version.py` → `seed_data/demo_bot_version.py` | `design-criteria §0.5` ("bot là dữ liệu có version") hiện **chưa có nghĩa thật**: không có version nào để so, để canary, để rollback. Toàn bộ mắt xích 5–7 của flywheel `§9.1` đứng sau đúng chỗ này |

Ba cái này không cùng độ khẩn. (1) chặn tính năng kế tiếp. (2) đang **âm thầm hỏng dần** theo thời gian và là thứ duy nhất mà việc trì hoãn khiến giá phải trả tăng lên. (3) chặn xa hơn nhưng là lý do tồn tại của cả hệ thống.

---

## 2. Quyết định 1 — DB engine & topology

**Engine: PostgreSQL.** Không mở lại lựa chọn — nền tảng đã có sẵn `postgres:18.4-alpine` chạy trong `docker-compose.yml`, 8 service Java đang dùng, không có lý do kỹ thuật nào để ai-service dùng engine khác. Thêm một engine quan hệ thứ hai chỉ để phục vụ một service là chi phí vận hành thuần tuý.

**Topology: database riêng `ai-service` trên cùng instance**, tạo qua `docker/postgres/init/01-create-databases.sql` — **đúng convention đang có của nền tảng**, không phải sáng tạo mới:

```sql
CREATE DATABASE "ai-service";
```

| Hướng | Đánh đổi |
|---|---|
| **(a) Database riêng `ai-service`** ✅ **Đề xuất** | Đồng nhất với 8 service còn lại (`identity-service`, `knowledge-service`, …). Ranh giới sở hữu dữ liệu rõ ràng — không service nào join chéo được vào bảng của ai-service, và đó là điều **mong muốn** (`schema §2`: mọi thứ thuộc service khác chỉ lưu ID tham chiếu). Migration độc lập, backup/restore độc lập |
| (b) Schema riêng trong database dùng chung | Rẻ hơn một chút lúc dựng, nhưng phá ranh giới: ai đó sẽ join `turns` với bảng `conversations` của conversation-service và nó sẽ **chạy được** — rồi khoá chặt hai service vào nhau. Trái `design-criteria` về ranh giới service |
| (c) Instance Postgres riêng cho ai-service | Không có lợi ích nào ở quy mô hiện tại, thêm một container + một bộ credential phải quản |

**Lưu ý bắt buộc khi thi công (a):** `01-create-databases.sql` chỉ chạy khi volume `postgres_data_v18` **rỗng** (cơ chế `docker-entrypoint-initdb.d`). Với volume đang có dữ liệu, thêm dòng vào file đó **không có tác dụng gì** và sẽ im lặng không báo lỗi. Phải tạo tay một lần trên instance đang chạy (`CREATE DATABASE "ai-service";`) *và* thêm vào file init để máy dựng mới sau này vẫn đúng. Bỏ sót vế thứ hai là kiểu lỗi chỉ lộ ra ở máy người khác.

---

## 3. Quyết định 2 — driver & tầng truy cập

Codebase là async từ đầu tới cuối (FastAPI + `httpx.AsyncClient` + `AsyncQdrantClient` + `AsyncOpenSearch` + `AsyncMongoClient`). Không có chỗ cho driver đồng bộ.

| Hướng | Đánh đổi |
|---|---|
| **(a) `asyncpg` thuần + SQL viết tay** | Ít lớp trừu tượng nhất, dễ đọc plan query, không có ORM giấu N+1. Nhưng: tự viết mapping row ↔ Pydantic, tự quản connection pool, và **mỗi lần `schema-v0.1.md` đổi field là sửa tay nhiều chỗ** |
| **(b) `SQLAlchemy 2.0` async (`asyncpg` làm driver) + `Alembic`** ✅ **Đề xuất** | Một nguồn khai báo bảng, `Alembic` sinh migration từ chính khai báo đó — đây mới là lý do chọn, không phải "vì ORM tiện". Bảng của ai-service (`Turn`/`Task`) là loại **sẽ đổi hình dạng nhiều lần** khi flywheel tiến; không có công cụ migration thì mỗi lần đổi là một lần sửa tay trên dữ liệu thật |
| (c) `SQLModel` | Gộp Pydantic + SQLAlchemy thành một khai báo, nghe hợp vì `entities.py` đã là Pydantic. Nhưng nó **gộp luôn hai thứ nên tách**: hình dạng API/nội bộ và hình dạng bảng. `Turn` có `uncovered_spans: JSON`, `Task` có `confidence_raw: JSON` — những chỗ mà hai hình dạng đó vốn khác nhau |

**Không dùng `ddl-auto=update`.** Các service Java trong repo đang đặt `spring.jpa.hibernate.ddl-auto=update` (xác nhận: `backend/knowledge-service/src/main/resources/application.properties`), tức nền tảng hiện **không có kỷ luật migration nào**. Đây là chỗ ai-service nên khác, không phải chỗ để đồng nhất: `ddl-auto=update` không bao giờ xoá/đổi kiểu cột, nên nó âm thầm để lại cột chết và không diễn tả được bất kỳ thay đổi dữ liệu nào (backfill, đổi enum). Với bảng chỉ chứa cấu hình thì chịu được; với `Turn`/`Task`/`FeedbackSignal` — nơi **dữ liệu chính là sản phẩm** — thì không.

**Giữ nguyên `app/schemas/entities.py` là Pydantic.** Model SQLAlchemy đặt riêng ở `app/db/models.py`, dịch qua lại ở tầng repository. Lý do: `entities.py` đang được dùng khắp pipeline như kiểu dữ liệu thuần (không có DB nào ở giữa) và mọi module pipeline đều **pure** — kéo ORM vào đó là kéo I/O vào chỗ đang cố ý không có I/O.

---

## 4. Quyết định 3 — ranh giới Mongo ↔ Postgres

Đây là quyết định dễ để trôi nhất, và để trôi thì hai kho dữ liệu sẽ dần chứa cùng một thứ theo hai hình dạng khác nhau. Quy tắc phân chia, phát biểu một lần:

> **Postgres giữ thứ có quan hệ và cần đọc lại theo khoá. Mongo giữ thứ append-only, ghi một lần, đọc theo lô.**

| Dữ liệu | Kho | Vì sao |
|---|---|---|
| `Turn`, `Task`, `Citation`, `FeedbackSignal` | **Postgres** | Có quan hệ thật (`Task.origin_turn_id`, `FeedbackSignal.turn_id`), cần truy vấn theo khoá giữa lượt (`open_tasks` cho conversation này), cần ràng buộc toàn vẹn |
| `BotVersion`, `ToolDefinition`, `RouterExample`, `ConfidenceThreshold` | **Postgres** | Config plane. Ít hàng, đọc nhiều, và **phải version được** — đó là toàn bộ điểm của `§0.5` |
| `ActionAudit` | **Postgres** | Bằng chứng nghiệp vụ, phải đọc lại chính xác theo `task_id`. (Chưa sinh hàng nào tới M3.3) |
| `TraceSpan` (`traces`) | **Mongo** (giữ nguyên) | Dữ liệu quan sát, khối lượng lớn, hình dạng lỏng, **có retention**. Đã chạy thật từ Phase 4.3 |
| `HandoffRecord`, `CitationRecord` | **Mongo** (giữ nguyên, có điều kiện) | Append-only, đọc theo lô, đã chạy thật từ Epic 3/4. Xem §8 — chúng cần được *nối lại* với `Turn`, không cần chuyển kho |

**Cái phải chấp nhận, nói thẳng:** Postgres chạy container cục bộ còn Mongo là Atlas trên cloud. Ghi `Turn` (Postgres) và ghi `HandoffRecord` (Mongo) trong cùng một lượt là **hai lần ghi không có transaction chung**. Không giải quyết bằng distributed transaction (quá đắt cho vấn đề này). Giải pháp đúng ở quy mô này: ghi Postgres **trước**, Mongo **sau**; nếu bước Mongo hỏng thì mất một bản ghi analytics chứ không mất lượt xử lý — đúng thứ tự ưu tiên. Ghi rõ trong code, không để người sau đoán.

---

## 5. Bảng nào làm ngay, bảng nào hoãn

`schema-v0.1.md` định nghĩa 13 entity. Làm hết một lượt là sai — phần lớn chưa có ai ghi vào. Chia ba đợt theo **cái gì đang bị chặn**, không theo thứ tự trong tài liệu:

### Đợt 1 — gỡ nút chặn đang có (làm cùng lúc, không tách được)

| Bảng | Vì sao thuộc đợt 1 |
|---|---|
| `bot_versions` | Gỡ hệ quả (3) ở §1. Một hàng duy nhất cho tenant demo, nội dung copy y nguyên từ `seed_data/demo_bot_version.py`. Không có nó thì `turns.bot_version_id` không trỏ vào đâu được |
| `turns` | Gỡ hệ quả (2). Là thứ mọi bảng khác trỏ tới |
| `tasks` | Gỡ hệ quả (1). `open_tasks` đọc thật từ đây |
| `citations` | Đang có `Citation` trong `entities.py` và đang được sinh thật mỗi lượt, chỉ là không ghi đi đâu (`schema §5.3` đã ghi chú điều này) |

### Đợt 2 — mở khoá M4 (ngay sau đợt 1, không để lâu)

| Bảng | Vì sao |
|---|---|
| `feedback_signals` | Blocker lâu đời nhất còn mở (`roadmap-status` #21). Chi tiết cách thu nhãn **không thuộc file này** — xem `feedback-calibration-plan-v0.1.md` |
| `confidence_thresholds` | Hiện là hằng số trong `seed_data/confidence_thresholds.py`. Chỉ có nghĩa khi có nhãn để hiệu chuẩn — nên đi cùng `feedback_signals`, không sớm hơn |

### Đợt 3 — khi tới việc, đừng dựng trước

| Bảng | Khi nào |
|---|---|
| `tool_definitions`, `router_examples` | M3.2 (Read tier 0). Trước đó `track=INFO` không cần hàng nào (`schema §5.2`) |
| `action_audits` | M3.3 (Action tier 1) |
| `tool_connectors` | v0.2. `schema §3.3` đã ghi "reserved, 0 hàng ở v0.1" — dựng bảng rỗng lúc này chỉ tạo cảm giác sai rằng nó đã sẵn sàng |
| `kb_documents` | **Không dựng.** `schema §5.1` đã cập nhật 2026-08-26: bảng này không còn là bảng của ai-service, knowledge-service sở hữu nó |

---

## 6. Đường di trú từ `seed_data/` sang hàng dữ liệu

Chỗ này đã được chuẩn bị sẵn từ 18/08 và giờ chỉ việc dùng — đúng lý do `app/bot_version.py` tồn tại.

**Hôm nay:** `orchestrator.py` → `get_active_bot_version(tenant_id)` → đọc hằng số từ `seed_data/demo_bot_version.py` → trả `BotVersionConfig`.

**Sau khi thi công:** `orchestrator.py` → `get_active_bot_version(tenant_id)` → **truy vấn `bot_versions`** → trả `BotVersionConfig` **cùng hình dạng**. `orchestrator.py` không đổi một dòng nào.

Ba việc kèm theo, dễ quên:

1. **`seed_data/demo_bot_version.py` trở thành seed script, không phải nguồn runtime.** Giữ file lại (nó là nội dung đã cân nhắc kỹ), nhưng đổi vai: từ "cái được import lúc chạy" thành "cái được nạp vào DB một lần". Xoá hẳn sẽ mất nội dung; để nguyên cả hai đường đọc sẽ có ngày hai nguồn lệch nhau — đó mới là rủi ro thật.
2. **`visibility_mode_for()` không đổi.** Nó dịch `rollout_stage` → `visibility_mode` theo bảng của `schema §3.1.1`; đó là logic, không phải dữ liệu, và phải ở lại trong code.
3. **Cache.** `get_active_bot_version()` hiện được gọi mỗi lượt và hiện là truy cập bộ nhớ. Sau khi đổi, nó thành một truy vấn DB mỗi lượt cho dữ liệu gần như không bao giờ đổi. Cache trong tiến trình + invalidate khi publish version mới. **Không** cache lúc chưa có cơ chế invalidate — cache không invalidate được đúng là cách để canary/rollback (`§9.1` mắt xích 7) thất bại theo kiểu khó chẩn đoán nhất.

---

## 7. Dữ liệu Epic 3/4 đã tích luỹ — `turn_id` mồ côi

Đây là phần **không thể lùi lại được** và là lý do §1 xếp hệ quả (2) là thứ duy nhất đắt thêm theo thời gian.

Mọi `HandoffRecord`/`CitationRecord` đã ghi từ 20/08 tới nay đều mang `turn_id` (và `CitationRecord` mang thêm `task_id`) là UUID sinh trong bộ nhớ của một lượt xử lý **không được lưu ở đâu cả**. Sau khi có bảng `turns`, những bản ghi cũ đó vẫn không join được — thông tin để dựng lại hàng `Turn` tương ứng (bot_version, visibility_mode, coverage_status, thời điểm bắt đầu/kết thúc) chưa từng được ghi xuống đĩa.

**Không cố khôi phục.** Ba lựa chọn, và lựa chọn đúng là chấp nhận:

| Hướng | Nhận xét |
|---|---|
| Dựng lại `Turn` từ trace Mongo | `traces` có `turn_id` và span, nhưng không đủ field của `Turn`, và có retention (`§7.2`) nên tập dữ liệu không đầy đủ theo cách không kiểm chứng được. Dựng lại từ nguồn thiếu = tạo dữ liệu **trông như thật mà sai** — tệ hơn là không có |
| Xoá dữ liệu cũ | Mất luôn đầu vào flywheel đã thu được (`Milestone.md` 3.5e nói rõ vì sao tách khỏi `traces`: để retention không âm thầm xoá chúng). Tự tay xoá thì còn tệ hơn |
| **Đánh dấu và bỏ qua** ✅ **Đề xuất** | Ghi một mốc thời gian phân giới (ngày `turns` bắt đầu có dữ liệu thật). Bản ghi trước mốc: dùng được cho gap detection (chỉ cần `query` + `reason`, không cần join) nhưng **không** dùng cho bất kỳ thống kê nào cần `Turn`. Ghi mốc đó vào `schema §7.3` ngay lúc thi công |

**Hệ quả trực tiếp lên thứ tự công việc:** mỗi ngày trì hoãn là thêm một ngày bản ghi rơi vào vùng "trước mốc". Đây là lập luận mạnh nhất cho việc làm đợt 1 sớm, mạnh hơn cả việc M3.2 đang chờ.

---

## 8. Thứ tự thi công & tiêu chí xong

| # | Việc | Xong khi |
|---|---|---|
| P.1 | `CREATE DATABASE "ai-service"` (tay trên instance đang chạy **và** thêm vào `01-create-databases.sql`), thêm `POSTGRES_URI_AI_SERVICE` vào `.env`/`.env.example`/`docker-compose.yml`, thêm `depends_on: postgres` | `ai-service` khởi động được và log kết nối DB thành công; máy dựng mới từ volume rỗng cũng có database này |
| P.2 | `app/db/` — engine + session + `models.py` (đợt 1: 4 bảng), Alembic init + migration đầu tiên | `alembic upgrade head` chạy sạch trên database rỗng; `alembic downgrade` quay lại được |
| P.3 | Seed `bot_versions` từ `seed_data/demo_bot_version.py`, đổi ruột `get_active_bot_version()` sang truy vấn + cache | `orchestrator.py` **không đổi dòng nào**; test hiện có vẫn pass; đổi `rollout_stage` trong DB thì hành vi lượt đổi theo |
| P.4 | Ghi `Turn`/`Task`/`Citation` thật sau mỗi lượt | Chạy thật một lượt INFO → có đúng 1 hàng `turns`, ≥1 hàng `tasks`, n hàng `citations` khớp với trace của cùng lượt đó |
| P.5 | Đọc `open_tasks` thật vào `RouterInput` | Dựng được một ca `NEEDS_INFO` xuyên 2 lượt: lượt 1 hỏi lại, lượt 2 khách trả lời, task cũ được tìm thấy và tiếp tục — **lần đầu tiên nhánh này chạy** |
| P.6 | Ghi mốc phân giới ở §7 vào `schema-v0.1.md §7.3` | Ai đọc thống kê citations sau này biết dữ liệu nào join được, dữ liệu nào không |

P.5 là tiêu chí thật của cả kế hoạch. P.1–P.4 chỉ là hạ tầng; nếu dừng ở P.4 thì đã tốn công dựng DB mà vẫn chưa gỡ được hệ quả (1) ở §1.

---

## 9. Cái cố ý KHÔNG làm trong đợt này

Ghi ra để lần sau không ai tưởng là bỏ sót:

- **Không** dựng 9 bảng còn lại của `schema-v0.1.md`. Lý do ở §5.
- **Không** chuyển `traces`/`handoffs`/`citations` từ Mongo sang Postgres. Chúng đang chạy đúng, chuyển kho là công việc không gỡ nút chặn nào.
- **Không** làm multi-tenant thật. `DEMO_TENANT_ID` vẫn là hằng số ở track khách hàng (`scope-v0.2.md §5`); bảng có cột `tenant_id` đầy đủ từ đầu — đủ để sau này mở mà không phải migrate — nhưng đường xác thực service-to-service là việc của nền tảng (`roadmap-status` blocker #8), không phải của kế hoạch này.
- **Không** dựng connection pool cho tải cao, không tuning index ngoài khoá chính + khoá ngoại + `(conversation_id, status)` cho truy vấn `open_tasks`. Chưa có tải thật để biết index nào cần.

---

## 10. Việc cần bạn xác nhận trước khi code

Ba câu, trả lời xong là code được ngay:

1. **§2 — database riêng `ai-service` trên instance Postgres dùng chung?** (Đề xuất: có. Đây là convention đang có của nền tảng.)
2. **§3 — SQLAlchemy 2.0 async + Alembic, hay `asyncpg` thuần?** (Đề xuất: SQLAlchemy + Alembic, và lý do là **Alembic** chứ không phải ORM.)
3. **§7 — chấp nhận bỏ qua các bản ghi Epic 3/4 trước mốc, không cố dựng lại `Turn` cho chúng?** (Đề xuất: chấp nhận. Dựng lại từ nguồn thiếu tạo ra dữ liệu trông như thật mà sai.)
