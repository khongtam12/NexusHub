# Hướng dẫn kiểm thử: Attribute Definitions & Segment (chỉ qua giao diện)

> Toàn bộ test dưới đây làm qua UI dashboard (`http://localhost:3000`), không cần Postman/curl.
> Chỉ 2 chỗ cần mở thêm DevTools (F12) → tab Network của trình duyệt để **xem** response mà chính
> trang web đã tự gọi (không tự soạn request mới) — đánh dấu rõ ở mục 2. Đánh dấu `[x]` khi test
> qua.

## Đã tự test được gì, và ranh giới không tự làm được (đọc trước khi bắt đầu)

Toàn bộ **logic nghiệp vụ backend** trong tài liệu này (đúng mục 1-9) đã được tự kiểm chứng qua API
trực tiếp (gọi thẳng `contact-service`/`taxonomy-service` trong docker network nội bộ, bỏ qua
`api-gateway`) — xem chi tiết kết quả ở cuối file. **4 việc sau đây không tự làm được, bắt buộc bạn
tự tay test qua trình duyệt**, vì lý do cụ thể:

1. **Giao diện thực tế** — không có cách kiểm tra hình ảnh/layout/độ dễ đọc của modal, dropdown,
   toast... chỉ kiểm được đúng cú pháp code (`tsc`/`eslint`), chưa từng thấy nó chạy trên màn hình.
2. **Toàn bộ đường qua `api-gateway` với đăng nhập thật** — mọi test tự làm đều **cố tình bỏ qua
   gateway**, gọi thẳng service nội bộ bằng tenant giả vì không có tài khoản đăng nhập/JWT cookie.
   Chưa xác nhận `AuthorizationFilter`, cache quyền Redis, hay `apiClient` phía frontend có hoạt
   động đúng khi chạy qua đường thật.
3. **Workspace switcher thật** — cross-tenant tự test bằng cách đổi header `X-Tenant-Id` thủ công,
   khác cơ chế thật (chuyển workspace qua UI → `localStorage` → event → đọc lại từ `auth-store`).
4. **Lỗi chỉ lộ ra khi thao tác thật** (bấm nhanh liên tục, đóng modal giữa chừng...) — cần người
   thật click mới phát hiện được.

Do đó, mọi mục 1-9 dưới đây **vẫn cần bạn tự đánh dấu `[x]` qua UI thật** dù logic phía sau đã được
xác nhận đúng — coi các test tự làm ở cuối file là "đã chứng minh backend không sai", không phải
"đã test thay bạn hoàn toàn".

## 0. Service cần start

Tính năng Attribute + Segment nằm trong: `taxonomy-service` (attribute definitions, tags) và
`contact-service` (contacts, companies, segments). Ngoài 2 service đó, dashboard còn cần hạ tầng +
vài service nền tảng để đăng nhập/chọn workspace mới vào được trang.

**Bắt buộc:**

| Loại | Service | Vì sao cần |
|---|---|---|
| Hạ tầng | `postgres`, `redis`, `rabbitmq` | DB cho mọi service; Redis cache quyền ở gateway; RabbitMQ cần có sẵn lúc `taxonomy-service`/`contact-service` khởi động (khai báo queue) |
| Backend | `api-gateway` (8080) | Cổng vào duy nhất frontend gọi tới |
| Backend | `identity-service` (8081) | Đăng nhập |
| Backend | `workspace-service` (8082) | Liệt kê/chọn workspace (tenant) — sidebar gọi lúc vào dashboard |
| Backend | `membership-service` (8083) | Gateway kiểm tra quyền thành viên tenant cho mọi request tenant-scoped |
| Backend | `taxonomy-service` (8091) | Attribute definitions, tags |
| Backend | `contact-service` (8089) | Contacts, companies, segments |
| Frontend | `web` (3000) | Giao diện |

**Không cần** (không liên quan tính năng này, tắt cũng được):
`channel-service`, `conversation-service`, `message-service`, `notification-service`,
`storage-service`, `knowledge-service`, `ai-service`, `qdrant`, `opensearch`. Nếu để tắt, sidebar
có thể hiện lỗi/loading ở phần Inbox/thông báo — không ảnh hưởng test Attribute/Segment.

### Cách start

**Đơn giản nhất — chạy toàn bộ stack bằng Docker Compose** (tốn tài nguyên hơn nhưng khỏi phải
nhớ danh sách ở trên):

```bash
docker compose up -d
```

**Tiết kiệm tài nguyên hơn — chỉ start đúng service cần** (Docker Compose tự kéo theo
`depends_on`, vd start `contact-service` sẽ tự đảm bảo `postgres`/`rabbitmq` cũng chạy):

```bash
docker compose up -d postgres redis rabbitmq api-gateway identity-service workspace-service membership-service taxonomy-service contact-service web
```

**Nếu đang dev local (sửa code rồi test lại ngay, không muốn build lại image Docker mỗi lần):**
chạy hạ tầng bằng Docker, còn từng service Java chạy trực tiếp bằng Maven — mở 1 terminal riêng cho
mỗi service:

```bash
docker compose up -d postgres redis rabbitmq
# Mỗi service 1 terminal riêng:
cd backend/identity-service && ./mvnw spring-boot:run
cd backend/workspace-service && ./mvnw spring-boot:run
cd backend/membership-service && ./mvnw spring-boot:run
cd backend/api-gateway && ./mvnw spring-boot:run
cd backend/taxonomy-service && ./mvnw spring-boot:run
cd backend/contact-service && ./mvnw spring-boot:run
cd frontend/web && npm run dev
```

Kiểm tra đã sẵn sàng: mở `http://localhost:3000`, đăng nhập, vào được Dashboard và chọn được 1
workspace — nếu vào được thì mọi service bắt buộc ở trên đã chạy đúng.

### URL chính dùng trong test

- Attribute settings: `http://localhost:3000/dashboard/settings?tab=attributes`
- Segments: `http://localhost:3000/dashboard/contacts/segments` (đổi tab People/Company)
- Contacts: `http://localhost:3000/dashboard/contacts` — bấm 1 dòng để mở panel chi tiết, tab
  "Attributes"
- Companies: `http://localhost:3000/dashboard/companies` — tương tự

### Dữ liệu cần có sẵn trước khi test
Ít nhất 2-3 contact và 2-3 company thật trong tenant đang test, để segment có kết quả để so sánh.

---

## 1. Attribute Definitions — CRUD cơ bản

- [ ] **1.1** Tạo attribute cho Contact với mỗi kiểu dữ liệu: `STRING` (`utm_source`), `NUMBER`
      (`deal_value`), `BOOLEAN` (`is_vip`), `DATE` (`renewal_date`). Cả 4 phải tạo thành công, hiện
      đúng màu tag theo kiểu dữ liệu trong bảng.
- [ ] **1.2** Thử tạo key trùng đã tồn tại (vd tạo lại `utm_source`) → thất bại, toast báo lỗi
      (message có thể chung chung, chỉ cần xác nhận **không tạo trùng được**).
- [ ] **1.3** Thử key sai định dạng: `UTM Source` (có khoảng trắng/hoa) → form chặn ngay, không
      gọi được nút Tạo (rule `pattern: ^[a-z0-9_]+$`).
- [ ] **1.4** Sửa `label` của 1 attribute → lưu thành công, tên hiển thị đổi ngay trong bảng.
- [ ] **1.5** Xác nhận modal sửa **không có** ô để đổi `key` hoặc `dataType` — chỉ sửa được
      `label`.
- [ ] **1.6** Lặp lại 1.1-1.5 cho tab Companies — xác nhận tạo được `industry` ở cả Contact lẫn
      Company mà không báo trùng (Contact và Company là 2 namespace độc lập).

## 2. Attribute Definitions — Archive (thay cho xoá cứng)

- [ ] **2.1** Mở 1 contact bất kỳ, tab Attributes, nhập giá trị cho `utm_source` (vd `facebook`) và
      lưu.
- [ ] **2.2** Quay lại trang Attributes, bấm nút xoá (icon thùng rác) trên `utm_source` — modal xác
      nhận hiện ra với title **"Ngừng dùng attribute..."** (không phải "Xoá"), nội dung nhắc rõ
      "Giá trị đã lưu... vẫn được giữ nguyên". Xác nhận.
- [ ] **2.3** Sau khi archive: `utm_source` **biến mất khỏi bảng** danh sách attribute.
- [ ] **2.4** Mở lại đúng contact ở bước 2.1, tab Attributes — trường `utm_source` **không còn
      hiện** trong form (definition đã archive nên không còn liệt kê để sửa).
- [ ] **2.4b** *(tuỳ chọn, cần DevTools — chỉ xem, không tự gọi API)*: mở tab Network (F12) trước
      khi mở lại panel chi tiết contact ở bước 2.4, tìm request `GET .../api/v1/contacts/{id}` mà
      chính trang web tự gọi, xem tab Response — xác nhận `customAttributes.utm_source` **vẫn còn
      `"facebook"`** trong dữ liệu thô, dù không còn hiện trên form. Đây là cách duy nhất xác nhận
      trực quan "archive không xoá dữ liệu cũ" vì hiện chưa có màn hình nào trong UI hiển thị dữ
      liệu thô này — có thể bỏ qua bước này nếu chỉ cần tin tưởng vào bước 2.4 (field biến mất khỏi
      form đã đủ chứng minh gián tiếp là definition bị ẩn, chỉ chưa chứng minh trực tiếp dữ liệu
      còn nguyên).
- [ ] **2.5** Thử tạo lại attribute mới với đúng key `utm_source` (đã archive ở bước 2.2) → phải
      **thất bại** (unique constraint không cho tái sử dụng key đã archive, đúng chủ đích).

## 3. Attribute Definitions — Soft limit

- [ ] **3.1** Mở file `backend/taxonomy-service/src/main/resources/application.properties`, tạm
      đổi `taxonomy.attribute-definition.max-per-entity=100` xuống `=2`, lưu file, restart
      `taxonomy-service`. Vào UI, nếu đang có > 2 attribute active cho Contact thì trước tiên
      archive bớt cho còn đúng 2, sau đó thử tạo attribute thứ 3 → phải nhận toast báo lỗi (giới
      hạn số lượng).
- [ ] **3.2** Archive bớt 1 attribute (đưa số active xuống dưới 2) → tạo mới lại được bình thường —
      xác nhận soft limit chỉ đếm attribute **đang active**, không đếm cả những cái đã archive.
- [ ] **3.3** Đổi lại `application.properties` về `=100` (hoặc xoá dòng để dùng mặc định), restart
      lại `taxonomy-service` — đừng quên bước này, không thì giới hạn thật vẫn còn là 2.

## 4. Segment — Default (builtin) segments

- [ ] **4.1** Vào trang Segments (People), xác nhận có sẵn "All users", "All leads", "Active",
      "New" trong danh sách "Visible".
- [ ] **4.2** Bấm "Make hidden" trên 1 segment mặc định (vd "New") → chuyển sang danh sách
      "Hidden". Reload trang → vẫn nằm ở "Hidden".
- [ ] **4.3** Bấm "Make visible" để đưa lại — xác nhận "All users"/"All leads" (People) và "All
      companies" (Company) **không có** nút ẩn.
- [ ] **4.4** Dùng segment "Active" — xác nhận danh sách trả về đúng contact có hoạt động gần đây
      (trong 7 ngày).

## 5. Segment — Custom segment CRUD + rule builder

- [ ] **5.1** Tạo segment mới, tên "Test - Facebook leads", điều kiện: `FIELD status EQUALS
      ACTIVE` **AND** `ATTRIBUTE utm_source EQUALS facebook` (dùng attribute NUMBER/STRING khác
      nếu `utm_source` đã bị archive ở mục 2 — tạo tạm 1 attribute STRING mới cho mục này). Lưu
      thành công.
- [ ] **5.2** Bấm "View results" → chỉ hiện đúng contact khớp cả 2 điều kiện. Cột "Count" trên
      trang Segments khớp với số dòng kết quả.
- [ ] **5.3** Sửa segment, đổi `AND` thành `OR` → "View results" trả về **nhiều hơn hoặc bằng** kết
      quả AND.
- [ ] **5.4** Thêm điều kiện `TAG` (chọn 1 tag có sẵn) vào group — lưu vẫn thành công với 3 điều
      kiện lồng nhau.
- [ ] **5.5** Xoá hết điều kiện trong group rồi bấm Lưu → phải báo lỗi rõ ràng, không được lưu
      segment rỗng.
- [ ] **5.6** Xoá segment "Test - Facebook leads" → biến mất khỏi danh sách.
- [ ] **5.7** Lặp lại 5.1-5.2 cho tab Company segments (field: `name`, `website`, `industry`,
      `size`, `createdAt`).

## 6. Segment ATTRIBUTE — so sánh khoảng GREATER_THAN/LESS_THAN

- [ ] **6.1** Tạo attribute `NUMBER` mới (vd `deal_value`), gán giá trị số cho 2-3 contact khác
      nhau (vd 100, 500, 1000) qua tab Attributes trên từng contact.
- [ ] **6.2** Tạo segment điều kiện `ATTRIBUTE deal_value GREATER_THAN 300` — xác nhận dropdown
      comparator **có hiện** "greater than"/"less than" (chỉ hiện khi chọn đúng attribute kiểu
      NUMBER/DATE).
- [ ] **6.3** "View results" → chỉ contact có `deal_value` 500 và 1000 khớp (không phải 100).
- [ ] **6.4** Chọn 1 attribute `STRING` hoặc `BOOLEAN` (vd `is_vip`) trong rule builder — xác nhận
      dropdown comparator **không hiện** "greater than"/"less than".
- [ ] **6.5** Tạo attribute `DATE` (vd `renewal_date`), gán giá trị cho vài contact, tạo segment
      `ATTRIBUTE renewal_date GREATER_THAN` với 1 ngày cụ thể qua DatePicker → kết quả khớp đúng
      logic ngày (contact có ngày sau mốc đó mới khớp).

## 7. Segment tham chiếu attribute — cảnh báo khi archive

- [ ] **7.1** Tạo attribute mới `test_ref_attr` (STRING), tạo 1 segment dùng điều kiện `ATTRIBUTE
      test_ref_attr EQUALS abc` (đặt tên segment dễ nhận, vd "Ref test segment").
- [ ] **7.2** Quay lại trang Attributes, bấm xoá `test_ref_attr` — modal xác nhận phải hiện thêm
      dòng cảnh báo **"Đang được dùng trong 1 segment: Ref test segment..."** trước khi cho phép
      archive (không chặn, chỉ cảnh báo).
- [ ] **7.3** Tạo thêm 1 segment thứ 2 cũng dùng `test_ref_attr`, lặp lại 7.2 → cảnh báo phải liệt
      kê **cả 2 tên segment**.
- [ ] **7.4** Archive 1 attribute **không** được segment nào dùng → modal xác nhận **không có** dòng
      cảnh báo.

## 8. Tương tác giữa Archive và Range-compare

> Đây là 1 case đã từng phát hiện lỗi (segment dùng GREATER_THAN/LESS_THAN vỡ sau khi attribute bị
> archive) — **đã vá, đã tự kiểm chứng qua API trực tiếp (xem cuối file), không chỉ trên lý
> thuyết**. Test lại qua UI ở đây để chắc chắn hành vi giống nhau ở cả 2 đường.

- [ ] **8.1** Từ mục 7.1, KHÔNG xoá segment "Ref test segment" (đang dùng `EQUALS`, không phải
      range). Archive `test_ref_attr`. Bấm "View results" trên segment đó → vẫn chạy được bình
      thường (dùng để so sánh với 8.2).
- [ ] **8.2** Tạo attribute NUMBER mới `test_range_attr`, tạo segment dùng `ATTRIBUTE
      test_range_attr GREATER_THAN 100`, xác nhận evaluate đúng (như mục 6). Archive
      `test_range_attr`. Bấm "View results" lại **trên chính segment vừa tạo** → phải **vẫn
      evaluate đúng như trước khi archive**, không được báo lỗi.
- [ ] **8.3** Xác nhận `test_range_attr` đã archive **không** hiện lại trong dropdown khi tạo rule
      **mới** trong rule builder (UI chỉ load attribute active). Trước đây backend cũng không chặn
      việc này nếu bỏ qua UI (gọi thẳng API) — **đã vá** (`SegmentService.validateActiveAttributeReferences`),
      đã tự xác nhận lại qua API sau khi vá, xem phần cuối file. Không cần test lại phần backend qua
      UI (không thể trigger qua giao diện thuần vì dropdown đã ẩn sẵn).

## 9. Đa tenant (nếu có từ 2 workspace trở lên)

Nếu tài khoản đang test chỉ có 1 workspace, có thể bỏ qua mục này (không bắt buộc để xác nhận tính
năng chính hoạt động đúng, chỉ để chắc chắn không bị rò dữ liệu chéo tenant — hành vi có từ trước,
không phải điểm mới của đợt sửa này).

- [ ] **9.1** Dùng workspace switcher trên sidebar chuyển sang workspace (tenant) khác, vào trang
      Attributes → **không thấy** bất kỳ attribute nào đã tạo ở các mục 1-8 (thuộc tenant vừa test).
- [ ] **9.2** Vào trang Segments ở tenant thứ 2 → không thấy "Ref test segment" hay các segment đã
      tạo ở tenant đầu.

---

## Bảng tổng hợp theo mục (map test case → code, dùng khi cần debug lỗi)

| Mục test | Code liên quan |
|---|---|
| 1, 3 | `taxonomy-service/service/AttributeDefinitionService.java` |
| 2 | `AttributeDefinitionService.deleteAttributeDefinition`, `AttributeDefinitionRepository` |
| 4, 5, 6 | `contact-service/service/SegmentQueryBuilder.java`, `SegmentService.java` |
| 7 | `SegmentService.findSegmentsReferencingAttribute`, `attribute-definition-settings.tsx` |
| 8 | `AttributeDefinitionController`/`Service.listAttributeDefinitions` (tham số `includeArchived`), `TaxonomyServiceClient`, `AttributeValueService.applyUpdates`, `SegmentService.resolveAttributeDataTypes` |

---

## Đã tự kiểm chứng qua API (không qua UI) — 2026-08-31

Sau khi bạn báo bước 2.5 không thất bại như kỳ vọng, đã điều tra + tự chạy lại toàn bộ mục 5 trở
đi bằng cách gọi thẳng `contact-service`/`taxonomy-service` trong Docker network nội bộ (không qua
`api-gateway`, không cần JWT — 2 service này chỉ tin header `X-Tenant-Id`, không tự xác thực), dùng
1 tenant giả `claude-selftest-tenant` để không đụng dữ liệu thật.

**Nguyên nhân bug bạn báo ở 2.5**: **không phải lỗi trong code archive** — container
`nexushub-taxonomy-service` lúc đó đang chạy **image cũ** (build trước khi có code archive, vẫn là
hành vi xoá cứng). Đã `docker compose build` + restart lại `taxonomy-service` và `contact-service`,
xác nhận cột `archived_at` giờ đã có trong DB. Sau rebuild, thử lại đúng kịch bản 2.5 qua API: xoá
(archive) `utm_source` → tạo lại đúng key → **thất bại `500`** (đúng ý muốn chặn, dù mã lỗi xấu chứ
không phải `400` sạch — hạn chế có từ trước, không phải hành vi mới sai).

**Kết quả tự test mục 5-9 qua API** (đều đúng như kỳ vọng):
- Segment `AND`/`OR`, điều kiện `FIELD`/`ATTRIBUTE`/`TAG` — đúng.
- Range-compare `ATTRIBUTE ... GREATER_THAN` trên NUMBER — lọc đúng (test 100/500/1000, ngưỡng 300
  → đúng 2 kết quả).
- Validate key chống injection (`GREATER_THAN` với key chứa `DROP TABLE`) → `400` sạch, không chạm
  SQL thật (đã xác nhận bảng `contacts` không suy suyển).
- `findSegmentsReferencingAttribute` → đúng, thấy đúng segment đang dùng attribute.
- Rule rỗng → `400`, không lưu được.
- Cross-tenant: list segment / reference-check với tenant khác → rỗng, không rò dữ liệu.
- **Case đã vá (archive + range-compare)**: archive `deal_value` đang dùng trong 1 segment
  `GREATER_THAN` → evaluate lại segment đó **vẫn đúng**, không còn lỗi `400` oan như trước khi vá.
  Xác nhận trực tiếp trên hệ thống thật, không chỉ suy luận từ code.

**Đã bổ sung test còn thiếu cho mục 5-9 (theo yêu cầu kiểm tra lại đầy đủ trước khi vá)**:
- Mục 5.7 (Company entity segment): `FIELD size GREATER_THAN 10` trên company → đúng.
- Mục 6.4 (STRING/BOOLEAN bị từ chối range-compare): `ATTRIBUTE` kiểu STRING + `GREATER_THAN` →
  `400` sạch, đúng thiết kế.
- Mục 6.5 (DATE range-compare): cả literal date (`2026-06-01`) lẫn ngày tương đối (`NOW-1d`) đều
  lọc đúng.
- Mục 7.3 (2 segment cùng tham chiếu 1 attribute): `findSegmentsReferencingAttribute` trả về đúng
  cả 2 tên.
- Mục 8.1 (baseline, segment `IS_SET` sống sót qua archive): đúng, không lỗi.

**Giới hạn đã phát hiện — ĐÃ VÁ**: tạo 1 segment **mới** trỏ tới `key` của 1 attribute **đã
archive** qua API trước đây vẫn thành công (`200`), dù UI không bao giờ cho chọn key đó. Đã vá bằng
cách thêm `SegmentService.validateActiveAttributeReferences` — kiểm tra riêng, gọi **trước**
`evaluateRule` trong `createSegment` và trong `updateSegment` (chỉ khi request có đổi `rule`), dùng
`taxonomyServiceClient.listAttributeDefinitions(..., includeArchived=false)` để lấy đúng danh sách
key đang active, ném `400` nếu rule tham chiếu key không nằm trong danh sách đó. `evaluateRule`
(dùng cho `results`/`count`/`preview`) không đổi gì — vẫn tiếp tục cho phép resolve dataType của
attribute đã archive như cũ, để segment cũ không vỡ.

**Đã tự kiểm chứng lại trên hệ thống thật sau khi vá** (rebuild + restart `contact-service`):
- Tạo segment mới trỏ tới key đã archive → **`400`** với message rõ ràng "đã ngừng dùng
  (archived)..." (trước đây là `200`).
- Segment tạo **trước khi** attribute bị archive → sau khi attribute bị archive, vẫn **evaluate
  đúng** (`200`), không bị ảnh hưởng bởi validate mới (validate chỉ chạy lúc ghi, không chạy lúc
  đọc).
- **Hệ quả phụ cần biết**: đổi `name` của 1 segment cũ (không đụng `rule`) vẫn thành công bình
  thường. Nhưng nếu gửi lại `rule` khi sửa (dù giữ nguyên nội dung, vẫn còn điều kiện trỏ tới key đã
  archive) → giờ cũng bị chặn `400` — vì `updateSegment` chỉ validate khi `request.getRule() !=
  null`. Muốn sửa được `rule` của 1 segment như vậy nữa thì phải bỏ hẳn điều kiện dùng key đã
  archive ra khỏi rule trước. Đây là đánh đổi hợp lý (ưu tiên nhất quán "không được ghi rule mới trỏ
  tới key chết"), không phải lỗi.
