# Giai đoạn 4 — Bulk Action + Import/Create thủ công + Response đầy đủ (F6 + F7 + F8)

> Kế hoạch chi tiết cho **Giai đoạn 4** trong
> [`contact-service-upgrade-master-plan.md`](./contact-service-upgrade-master-plan.md), nối tiếp
> [`phase-3-segment-engine-plan.md`](./phase-3-segment-engine-plan.md). 3 nhánh lá, làm song song
> được. **Trọng tâm được yêu cầu riêng: cơ chế chống tạo trùng contact khi import/tạo thủ công** —
> phần này (F7, mục 2) được thiết kế sâu nhất trong tài liệu này, đúng yêu cầu của bạn. Backend only.

## 0. Đã đọc / ràng buộc từ các giai đoạn trước

- `ContactService.identifyContact` (đã có từ đầu) xử lý trùng email theo hướng **tự động merge** —
  phù hợp cho luồng chat widget (khách vãng lai gõ email trùng người cũ, hệ thống tự nối). Đây là
  hành vi **im lặng, không hỏi ai** — chấp nhận được vì đó là 1 sự kiện đơn lẻ, tự nhiên trong hội
  thoại. **Import/tạo thủ công là chuyện khác**: admin đang chủ động đưa hàng loạt dữ liệu vào, nếu
  cũng im lặng merge/tạo trùng thì admin không có cơ hội biết chuyện gì đã xảy ra với dữ liệu của
  họ. Giai đoạn này **không đụng** vào `identifyContact` (giữ nguyên hành vi cũ) — chỉ xây 1 luồng
  **mới, riêng** cho import/tạo thủ công với nguyên tắc khác hẳn: xem mục 2.1.
- F5 (Segment) đã xong — bulk action dùng lại được `SegmentQueryBuilder` để lấy tập `id` khớp filter,
  đúng dự đoán từ master plan ("Bulk action cần 1 tập hợp contact đã được xác định — tập đó chính là
  kết quả của filter/segment").
- Toàn bộ endpoint mới trong giai đoạn này nằm dưới `/api/v1/contacts/**` — route + tenant-scoped ở
  `api-gateway` **đã có sẵn từ trước**, không cần sửa gateway.
- Chưa có thư viện đọc/ghi CSV trong `contact-service` — thêm `commons-csv` (Apache), tránh tự viết
  parser tay (dễ sai với dấu phẩy/nháy kép trong field).

## 1. Phạm vi

**Trong phạm vi:**
1. **F7 — Import CSV** với cơ chế phát hiện trùng **2 bước: preview → commit**, admin thấy rõ dòng
   nào trùng với contact nào trước khi bấm xác nhận (mục 2).
2. **F7 — Tạo contact thủ công** (`POST /api/v1/contacts`), từ chối rõ ràng (`409`) nếu email đã tồn
   tại, kèm `contactId` đã tồn tại để FE dẫn admin sang xem/sửa thay vì tạo mới (mục 2.6).
3. **F6 — Bulk action**: archive/unarchive, subscribe/unsubscribe email, gán/gỡ tag hàng loạt, export
   CSV — target bằng danh sách ID tường minh **hoặc** 1 segment đã lưu (mục 3).
4. **F8 — `ContactResponse` đầy đủ**: thêm `channels` và `tags` (bên cạnh `customAttributes`,
   `companyId`/`companyName` đã có từ trước), cả 2 đều tránh N+1 (mục 4).

**Ngoài phạm vi:**
- Import cột custom attribute/tag tuỳ ý từ CSV (cần UI ánh xạ cột — việc của FE, không phải giai
  đoạn backend này). CSV import bản này chỉ nhận 4 cột chuẩn: `name,email,phone,company`.
- Bulk action chạy nền dạng job/queue có thể poll tiến độ — chạy đồng bộ trong request, đủ dùng ở
  quy mô dữ liệu hiện tại.
- Export dạng streaming/cursor cho tenant hàng trăm nghìn contact — tải hết vào bộ nhớ trước khi ghi
  CSV, chấp nhận được ở quy mô hiện tại.
- Sửa hành vi `identifyContact` hiện có (giữ nguyên, như đã nêu ở mục 0).

## 2. F7 — Import & tạo thủ công: cơ chế chống tạo trùng

### 2.1. Nguyên tắc cốt lõi

> **Không bao giờ tự động tạo 1 contact mới nếu email/phone đã tồn tại trong tenant — bắt buộc lộ
> ra cho người dùng quyết định.**

Cụ thể hoá thành 2 quy tắc kỹ thuật:
1. **Preview không ghi DB** — mọi thao tác kiểm tra trùng chỉ để hiển thị, tách hoàn toàn khỏi bước
   ghi dữ liệu thật (commit).
2. **Ở bước commit, KHÔNG có lựa chọn "vẫn tạo mới" cho dòng đã phát hiện trùng.** Chỉ có 2 lựa
   chọn cho dòng trùng: **`SKIP`** (bỏ qua, không đụng gì) hoặc **`UPDATE`** (cập nhật vào đúng
   contact đã tồn tại). Đây là khác biệt quan trọng nhất so với cách làm thông thường (nhiều hệ
   thống cho phép "force create" — cố tình không làm vậy ở đây, vì đó chính xác là nguồn gốc vấn đề
   bạn nêu ra). Muốn tạo 1 contact thật sự khác dùng chung email (hiếm, vd hộp thư chung) — admin
   phải tự đổi email trên dòng CSV trước khi import lại, không có đường tắt qua API.
3. **Re-check tại thời điểm commit** (không tin tuyệt đối kết quả preview) — giữa lúc preview và
   lúc bấm xác nhận, dữ liệu có thể đã đổi (người khác vừa tạo contact trùng, hoặc import 2 lần liên
   tiếp). Dòng nào lẽ ra là `NEW` mà lúc commit phát hiện đã có người trùng → **từ chối dòng đó**
   (đánh dấu lỗi, yêu cầu preview lại), tuyệt đối không âm thầm tạo trùng.

### 2.2. Luồng 2 bước

```
POST /api/v1/contacts/import/preview  (multipart CSV)
        │
        │  Khong ghi DB. Voi moi dong: kiem tra email/phone da ton tai chua.
        ▼
  { rows: [ {rowIndex, name, email, phone, companyName, status: NEW|DUPLICATE|INVALID,
             matchedContactId?, matchedContactName?, errors?} ... ],
    newCount, duplicateCount, invalidCount }
        │
        │  FE hien thi bang review, admin chon quyet dinh tung dong trung
        │  (hoac ap dung hang loat "Skip tat ca trung" / "Update tat ca trung").
        ▼
POST /api/v1/contacts/import/commit  (JSON: rows kem "decision" tung dong)
        │
        │  Re-check moi dong truoc khi ghi. CREATE bi tu choi neu phat hien
        │  trung o thoi diem nay (du preview truoc do la NEW).
        ▼
  { created, updated, skipped, failed, errors: [{rowIndex, message}] }
```

Không cần entity/bảng mới để giữ trạng thái "phiên import" — bước `commit` nhận lại **chính JSON**
mà `preview` đã trả (FE giữ ở client, gửi lại kèm `decision`). Đơn giản hơn hẳn so với việc lưu
`ImportBatch`/`ImportRow` trong DB (phải tự dọn dẹp batch bỏ dở, thêm state machine) — đánh đổi là
CSV lớn sẽ đi qua mạng 2 lần (upload + gửi lại JSON lúc commit), chấp nhận được ở quy mô hiện tại.

### 2.3. DTO

```java
// dto/response/ImportRowResult.java
public class ImportRowResult {
    private int rowIndex;
    private String name;
    private String email;
    private String phone;
    private String companyName;
    private String status;              // "NEW" | "DUPLICATE" | "INVALID"
    private String matchedContactId;     // != null khi DUPLICATE
    private String matchedContactName;
    private List<String> errors;         // != null/rong khi INVALID
}

// dto/response/ImportPreviewResponse.java
public class ImportPreviewResponse {
    private List<ImportRowResult> rows;
    private int newCount;
    private int duplicateCount;
    private int invalidCount;
}

// dto/request/ImportCommitRow.java
public class ImportCommitRow {
    private int rowIndex;
    private String name;
    private String email;
    private String phone;
    private String companyName;
    private String decision;          // "CREATE" | "UPDATE" | "SKIP"
    private String matchedContactId;  // bat buoc neu decision = UPDATE
}

// dto/request/ImportCommitRequest.java
public class ImportCommitRequest {
    private List<ImportCommitRow> rows;
}

// dto/response/ImportCommitResult.java
public class ImportCommitResult {
    private int created;
    private int updated;
    private int skipped;
    private int failed;
    private List<ImportRowError> errors;  // {rowIndex, message}
}
```

### 2.4. Repository — thêm 2 method tìm theo email/phone (không loại trừ chính nó, khác bản dùng cho merge)

```java
// repository/ContactRepository.java — them
Optional<Contact> findFirstByTenantIdAndEmail(String tenantId, String email);
Optional<Contact> findFirstByTenantIdAndPhone(String tenantId, String phone);
```

### 2.5. `ContactImportService` — preview

```java
@Service
@RequiredArgsConstructor
public class ContactImportService {
    private final ContactRepository contactRepository;
    private final CompanyRepository companyRepository;
    private final ContactMapper contactMapper;

    public ImportPreviewResponse preview(String tenantId, MultipartFile file) {
        List<ImportRowResult> rows = new ArrayList<>();
        int rowIndex = 0;
        try (CSVParser parser = CSVFormat.DEFAULT.builder()
                .setHeader().setSkipHeaderRecord(true).setIgnoreHeaderCase(true).setTrim(true)
                .build().parse(new InputStreamReader(file.getInputStream(), StandardCharsets.UTF_8))) {
            for (CSVRecord record : parser) {
                rows.add(evaluateRow(tenantId, rowIndex++, record));
            }
        } catch (IOException e) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Cannot read CSV: " + e.getMessage());
        }

        int newCount = (int) rows.stream().filter(r -> "NEW".equals(r.getStatus())).count();
        int dupCount = (int) rows.stream().filter(r -> "DUPLICATE".equals(r.getStatus())).count();
        int invalidCount = (int) rows.stream().filter(r -> "INVALID".equals(r.getStatus())).count();
        return ImportPreviewResponse.builder().rows(rows)
                .newCount(newCount).duplicateCount(dupCount).invalidCount(invalidCount).build();
    }

    private ImportRowResult evaluateRow(String tenantId, int rowIndex, CSVRecord record) {
        String name = get(record, "name");
        String email = get(record, "email");
        String phone = get(record, "phone");
        String companyName = get(record, "company");

        if ((email == null || email.isBlank()) && (phone == null || phone.isBlank())) {
            return ImportRowResult.builder().rowIndex(rowIndex).name(name).email(email).phone(phone)
                    .companyName(companyName).status("INVALID")
                    .errors(List.of("Row must have email or phone")).build();
        }

        Contact matched = null;
        if (email != null && !email.isBlank()) {
            matched = contactRepository.findFirstByTenantIdAndEmail(tenantId, email).orElse(null);
        }
        if (matched == null && phone != null && !phone.isBlank()) {
            matched = contactRepository.findFirstByTenantIdAndPhone(tenantId, phone).orElse(null);
        }

        ImportRowResult.ImportRowResultBuilder builder = ImportRowResult.builder()
                .rowIndex(rowIndex).name(name).email(email).phone(phone).companyName(companyName);
        if (matched != null) {
            return builder.status("DUPLICATE")
                    .matchedContactId(matched.getId()).matchedContactName(matched.getName()).build();
        }
        return builder.status("NEW").build();
    }

    private String get(CSVRecord record, String column) {
        if (!record.isMapped(column)) return null;
        String v = record.get(column);
        return (v == null || v.isBlank()) ? null : v.trim();
    }
    // commit() o muc 2.6
}
```

`CSVFormat...setIgnoreHeaderCase(true)` — chấp nhận header `Name`/`NAME`/`name` đều được, giảm ma sát
cho file CSV người dùng tự chuẩn bị. Cột thiếu (`record.isMapped(column) == false`) không phải lỗi —
đơn giản coi là rỗng, vì không phải file nào cũng có đủ 4 cột.

### 2.6. `ContactImportService` — commit (điểm mấu chốt chống trùng)

```java
@Transactional
public ImportCommitResult commit(String tenantId, ImportCommitRequest request) {
    int created = 0, updated = 0, skipped = 0, failed = 0;
    List<ImportRowError> errors = new ArrayList<>();

    for (ImportCommitRow row : request.getRows()) {
        try {
            switch (row.getDecision()) {
                case "SKIP" -> skipped++;
                case "CREATE" -> {
                    assertNoConflict(tenantId, row);   // re-check - tu choi neu da co trung
                    Contact contact = Contact.builder()
                            .tenantId(tenantId).name(row.getName()).email(row.getEmail())
                            .phone(row.getPhone()).type(ContactType.IDENTIFIED)
                            .status(ContactStatus.ACTIVE)
                            .company(resolveOrCreateCompany(tenantId, row.getCompanyName()))
                            .build();
                    contactRepository.save(contact);
                    created++;
                }
                case "UPDATE" -> {
                    if (row.getMatchedContactId() == null) {
                        throw new IllegalArgumentException("UPDATE requires matchedContactId");
                    }
                    Contact existing = contactRepository.findByTenantIdAndId(tenantId, row.getMatchedContactId());
                    if (existing == null) {
                        throw new IllegalArgumentException("Matched contact no longer exists: " + row.getMatchedContactId());
                    }
                    if (row.getName() != null && !row.getName().isBlank()) existing.setName(row.getName());
                    if (row.getPhone() != null && !row.getPhone().isBlank()) existing.setPhone(row.getPhone());
                    if (row.getCompanyName() != null && !row.getCompanyName().isBlank()) {
                        existing.setCompany(resolveOrCreateCompany(tenantId, row.getCompanyName()));
                    }
                    contactRepository.save(existing);
                    updated++;
                }
                default -> throw new IllegalArgumentException("Invalid decision: " + row.getDecision());
            }
        } catch (Exception e) {
            failed++;
            errors.add(ImportRowError.builder().rowIndex(row.getRowIndex()).message(e.getMessage()).build());
        }
    }
    return ImportCommitResult.builder().created(created).updated(updated)
            .skipped(skipped).failed(failed).errors(errors).build();
}

/** Tu choi CREATE neu email/phone da ton tai o thoi diem commit - khong tin tuyet doi ket qua preview. */
private void assertNoConflict(String tenantId, ImportCommitRow row) {
    if (row.getEmail() != null && !row.getEmail().isBlank()
            && contactRepository.findFirstByTenantIdAndEmail(tenantId, row.getEmail()).isPresent()) {
        throw new IllegalStateException("Email already exists, choose SKIP or UPDATE instead: " + row.getEmail());
    }
    if (row.getPhone() != null && !row.getPhone().isBlank()
            && contactRepository.findFirstByTenantIdAndPhone(tenantId, row.getPhone()).isPresent()) {
        throw new IllegalStateException("Phone already exists, choose SKIP or UPDATE instead: " + row.getPhone());
    }
}

private Company resolveOrCreateCompany(String tenantId, String companyName) {
    if (companyName == null || companyName.isBlank()) return null;
    return companyRepository.findByTenantIdAndName(tenantId, companyName)
            .orElseGet(() -> companyRepository.save(
                    Company.builder().tenantId(tenantId).name(companyName).build()));
}
```

Vì sao dùng `try/catch` quanh **từng dòng** thay vì để cả `@Transactional` rollback toàn bộ khi 1
dòng lỗi: import 500 dòng mà 1 dòng lỗi làm hỏng cả 499 dòng còn lại là trải nghiệm tệ — mỗi dòng
độc lập, lỗi dòng nào báo rõ dòng đó, dòng khác vẫn commit bình thường. `@Transactional` ở đây chỉ
đảm bảo toàn bộ *phần thành công* được ghi nhất quán trong 1 transaction, không phải "tất cả hoặc
không gì cả".

`CompanyRepository` cần thêm method mới:
```java
Optional<Company> findByTenantIdAndName(String tenantId, String name);
```

### 2.7. Tạo contact thủ công (phần còn lại của F7) — từ chối rõ ràng, không tự merge

```java
// dto/request/CreateContactRequest.java
public class CreateContactRequest {
    private String name;
    private String email;
    private String phone;
    private String companyId;   // id that, khac CSV dung ten - form tao thu cong co the co company picker
}
```

```java
// service/ContactService.java — them
@Transactional
public ContactResponse createContact(String tenantId, CreateContactRequest request) {
    boolean hasIdentifyingTrait = (request.getEmail() != null && !request.getEmail().isBlank())
            || (request.getPhone() != null && !request.getPhone().isBlank());
    if (!hasIdentifyingTrait) {
        throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Contact requires email or phone");
    }
    if (request.getEmail() != null && !request.getEmail().isBlank()) {
        Contact existing = contactRepository.findFirstByTenantIdAndEmail(tenantId, request.getEmail()).orElse(null);
        if (existing != null) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "A contact with this email already exists: " + existing.getId());
        }
    }
    Company company = null;
    if (request.getCompanyId() != null) {
        company = companyRepository.findByTenantIdAndId(tenantId, request.getCompanyId());
        if (company == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Company not found: " + request.getCompanyId());
        }
    }
    Contact contact = Contact.builder()
            .tenantId(tenantId).name(request.getName()).email(request.getEmail()).phone(request.getPhone())
            .company(company).type(ContactType.IDENTIFIED).status(ContactStatus.ACTIVE).build();
    return contactMapper.toContactResponse(contactRepository.save(contact));
}
```

`409 Conflict` (không phải `400`) — đúng ngữ nghĩa HTTP cho "request hợp lệ nhưng xung đột với trạng
thái hiện tại của server", và **kèm `contactId` đã tồn tại trong message** để FE dẫn thẳng admin sang
xem/sửa contact đó thay vì chỉ báo lỗi chung chung.

### 2.8. API

| Method | Path | Mô tả |
|---|---|---|
| `POST` | `/api/v1/contacts/import/preview` | Multipart CSV → xem trước, không ghi DB |
| `POST` | `/api/v1/contacts/import/commit` | Ghi thật theo `decision` từng dòng |
| `POST` | `/api/v1/contacts` | Tạo 1 contact thủ công, `409` nếu trùng email |

## 3. F6 — Bulk action

### 3.1. `ContactStatus` — thêm `ARCHIVED`

```java
public enum ContactStatus {
    ACTIVE,
    ARCHIVED,   // moi
    MERGED,
    BLOCKED
}
```

### 3.2. `Contact` — thêm cột `emailSubscribed` (structural field, không phải custom attribute)

```java
@Column(name = "email_subscribed")
@Builder.Default
private boolean emailSubscribed = true;
```

Cân nhắc đã quyết: **không** làm subscribe/unsubscribe qua `customAttributes` (dù về mặt kỹ thuật
làm được) — vì đây là field chuẩn mọi tenant đều cần bất kể có cấu hình custom attribute hay chưa
(giống `status`/`type`), và nếu đi qua `customAttributes` sẽ phải né qua cơ chế validate theo
`AttributeDefinition` (F2) hoặc phá vỡ nó — không nhất quán. Thêm luôn field này vào
`SegmentFieldRegistry.CONTACT_FIELDS` (`"emailSubscribed"` → `email_subscribed`, `Boolean.class`) để
Segment (F5) filter được ngay mà không cần sửa gì thêm ở đó.

### 3.3. Target chung cho mọi bulk action — tái dùng Segment (F5)

```java
// dto/request/BulkTargetRequest.java
public class BulkTargetRequest {
    private List<String> contactIds;  // dung 1 trong 2
    private String segmentId;
}
```

```java
// service/ContactService.java
private List<String> resolveBulkTargetIds(String tenantId, BulkTargetRequest request) {
    if (request.getContactIds() != null && !request.getContactIds().isEmpty()) {
        return request.getContactIds();
    }
    if (request.getSegmentId() != null) {
        return segmentService.resolveContactIds(tenantId, request.getSegmentId());
    }
    throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Either contactIds or segmentId must be provided");
}
```

```java
// service/SegmentService.java — them, tai dung SegmentQueryBuilder nhung chi SELECT id (re hon SELECT *)
@Transactional(readOnly = true)
public List<String> resolveContactIds(String tenantId, String segmentId) {
    Segment segment = segmentRepository.findByTenantIdAndId(tenantId, segmentId);
    if (segment == null) return List.of();
    Map<String, List<String>> tagMatchedIds = resolveTagConditions(tenantId, segment.getEntityType(), segment.getRule());
    SqlFragment where = SegmentQueryBuilder.build(segment.getRule(), fieldsFor(segment.getEntityType()), tagMatchedIds, objectMapper);
    String sql = "SELECT id FROM " + tableFor(segment.getEntityType()) + " WHERE tenant_id = ? AND (" + where.sql() + ")";
    Query query = entityManager.createNativeQuery(sql);
    query.setParameter(1, tenantId);
    for (int i = 0; i < where.params().size(); i++) query.setParameter(i + 2, where.params().get(i));
    return query.getResultList();
}
```

### 3.4. Repository — bulk update JPQL (không cần native, chỉ đổi cột thường)

```java
// repository/ContactRepository.java
@Modifying
@Query("UPDATE Contact c SET c.status = :status WHERE c.tenantId = :tenantId AND c.id IN :ids")
int bulkUpdateStatus(@Param("tenantId") String tenantId, @Param("ids") List<String> ids, @Param("status") ContactStatus status);

@Modifying
@Query("UPDATE Contact c SET c.emailSubscribed = :subscribed WHERE c.tenantId = :tenantId AND c.id IN :ids")
int bulkUpdateSubscription(@Param("tenantId") String tenantId, @Param("ids") List<String> ids, @Param("subscribed") boolean subscribed);
```

### 3.5. Service + Controller

```java
// service/ContactService.java
@Transactional
public int bulkArchive(String tenantId, BulkTargetRequest request) {
    return contactRepository.bulkUpdateStatus(tenantId, resolveBulkTargetIds(tenantId, request), ContactStatus.ARCHIVED);
}
@Transactional
public int bulkUnarchive(String tenantId, BulkTargetRequest request) {
    return contactRepository.bulkUpdateStatus(tenantId, resolveBulkTargetIds(tenantId, request), ContactStatus.ACTIVE);
}
@Transactional
public int bulkSubscribe(String tenantId, BulkTargetRequest request) {
    return contactRepository.bulkUpdateSubscription(tenantId, resolveBulkTargetIds(tenantId, request), true);
}
@Transactional
public int bulkUnsubscribe(String tenantId, BulkTargetRequest request) {
    return contactRepository.bulkUpdateSubscription(tenantId, resolveBulkTargetIds(tenantId, request), false);
}
@Transactional
public int bulkAssignTag(String tenantId, String tagId, BulkTargetRequest request, String createdBy) {
    List<String> ids = resolveBulkTargetIds(tenantId, request);
    for (String id : ids) {
        assignTagToContact(id, tenantId, tagId, createdBy); // tai dung method da co tu F4
    }
    return ids.size();
}
// bulkUnassignTag tuong tu, goi lai unassignTagFromContact() da co
```

| Method | Path | Mô tả |
|---|---|---|
| `POST` | `/api/v1/contacts/bulk/archive` | `BulkTargetRequest` → archive hàng loạt |
| `POST` | `/api/v1/contacts/bulk/unarchive` | Khôi phục về `ACTIVE` |
| `POST` | `/api/v1/contacts/bulk/subscribe` | Bật `emailSubscribed` hàng loạt |
| `POST` | `/api/v1/contacts/bulk/unsubscribe` | Tắt `emailSubscribed` hàng loạt |
| `POST` | `/api/v1/contacts/bulk/tags/{tagId}` | Gán tag hàng loạt |
| `DELETE` | `/api/v1/contacts/bulk/tags/{tagId}` | Gỡ tag hàng loạt (nhận body qua `@RequestBody` dù là DELETE — Spring hỗ trợ) |
| `GET` | `/api/v1/contacts/export?status=&type=&q=&segmentId=` | Xuất CSV — dùng filter kiểu cũ (`search`) **hoặc** `segmentId`, không dùng đồng thời |

Endpoint bulk action trả `{ "affected": N }` đơn giản (số bản ghi bị ảnh hưởng), không cần DTO riêng
cho từng loại.

## 4. F8 — `ContactResponse` đầy đủ: `channels` + `tags`

### 4.1. `channels` — batch fetch local, tránh N+1 (khác hẳn cách xử lý `tags`, vì channel nằm cùng DB)

```java
// repository/ChannelRepository.java — them
List<ContactChannel> findByContactIdIn(List<String> contactIds);
```

```java
// service/ContactService.java — helper dung chung cho moi endpoint tra ve list/single contact
private Map<String, List<ContactChannelResponse>> loadChannelsFor(List<String> contactIds) {
    if (contactIds.isEmpty()) return Map.of();
    return channelRepository.findByContactIdIn(contactIds).stream()
            .collect(Collectors.groupingBy(
                    ch -> ch.getContact().getId(),
                    Collectors.mapping(contactMapper::toContactChannelResponse, Collectors.toList())));
}
```

### 4.2. `tags` — batch Feign, tái dùng nguyên vẹn hạ tầng đã có từ Giai đoạn 0/1

```java
private Map<String, List<TagResponse>> loadTagsFor(String tenantId, List<String> contactIds) {
    if (contactIds.isEmpty()) return Map.of();
    BatchTagAssignmentRequest request = BatchTagAssignmentRequest.builder()
            .tenantId(tenantId).entityType("CONTACT").entityIds(contactIds).build();
    return taxonomyServiceClient.getTagsForEntities(request);
}
```

### 4.3. Gắn vào `ContactResponse` + 3 endpoint đọc chính

```java
// dto/response/ContactResponse.java — them
private List<ContactChannelResponse> channels;
private List<TagResponse> tags;
```

```java
// service/ContactService.java — sua getContactById, searchContacts, getContactsByIds
// (vi du getContactById)
@Transactional(readOnly = true)
public ContactResponse getContactById(String id, String tenantId) {
    Contact contact = contactRepository.findByTenantIdAndId(tenantId, id);
    if (contact == null) return null;
    ContactResponse response = contactMapper.toContactResponse(contact);
    response.setChannels(loadChannelsFor(List.of(id)).getOrDefault(id, List.of()));
    response.setTags(loadTagsFor(tenantId, List.of(id)).getOrDefault(id, List.of()));
    return response;
}
```

`searchContacts`/`getContactsByIds` áp dụng cùng pattern: map toàn bộ `Contact → ContactResponse`
trước (1 vòng), rồi **1 lần duy nhất** gọi `loadChannelsFor`/`loadTagsFor` với **toàn bộ danh sách
id trong trang** (không phải per-contact), sau đó gắn vào từng response theo id. Tổng chi phí thêm
cho 1 trang 20 contact: **1 query local (channels) + 1 Feign call (tags)** — không phải 40 query/call
riêng lẻ.

## 5. Kiểm thử

1. `commons-csv` thêm vào `pom.xml`, build sạch; `ARCHIVED` enum value, cột `email_subscribed` được
   tạo qua `ddl-auto=update`.
2. **Import — trùng email**: preview CSV có 1 dòng email trùng contact đã tồn tại → `status:
   DUPLICATE`, đúng `matchedContactId`. Commit với `decision: SKIP` → contact cũ không đổi, không có
   contact mới. Commit lại với `decision: UPDATE` → contact cũ được cập nhật tên/phone/company, vẫn
   chỉ 1 record duy nhất cho email đó.
3. **Import — dòng mới thật**: preview `status: NEW`, commit `decision: CREATE` → tạo đúng 1 contact.
4. **Import — race condition**: preview xong (dòng NEW), trước khi commit tạo thủ công 1 contact
   khác cùng email qua `POST /api/v1/contacts` → commit dòng đó với `decision: CREATE` → **`failed`
   tăng, có lỗi rõ ràng "Email already exists..."**, **không** tạo thêm bản ghi trùng thứ 2. Đây là
   test quan trọng nhất, xác nhận đúng yêu cầu gốc của bạn.
5. **Import — dòng lỗi không chặn dòng khác**: CSV 3 dòng, 1 dòng thiếu cả email/phone → dòng đó
   `INVALID` ở preview; ở commit, 2 dòng còn lại vẫn xử lý bình thường dù dòng lỗi có mặt trong batch.
6. **Tạo thủ công trùng**: `POST /api/v1/contacts` với email đã tồn tại → `409`, message chứa đúng
   `contactId` cũ.
7. **Bulk archive theo `contactIds`** và **theo `segmentId`** (dùng lại 1 segment đã tạo ở Giai đoạn
   3) → cả 2 cách đều archive đúng tập contact, verify qua `GET .../{id}` thấy `status: ARCHIVED`.
8. **Bulk unsubscribe** → `emailSubscribed: false`; tạo 1 Segment `FIELD emailSubscribed EQUALS
   false` (F5) → verify đúng contact vừa unsubscribe khớp segment (chứng minh field mới tích hợp
   đúng vào rule engine).
9. **Bulk tag** → gán tag cho nhiều contact 1 lần, verify qua `GET /{id}/tags` từng contact.
10. **Export CSV** theo filter thường và theo `segmentId` → file tải về đúng số dòng, đúng cột.
11. **`ContactResponse` đầy đủ**: `GET /api/v1/contacts/{id}` trả đúng `channels`/`tags`; `GET
    /api/v1/contacts` (list nhiều contact có channel/tag khác nhau) → verify bằng log/đếm query
    không có N+1 (1 query channel + 1 Feign call cho cả trang, không phải theo từng contact).
12. Cross-tenant cho mọi endpoint mới (import/create/bulk) với `X-Tenant-Id` sai → không rò rỉ dữ
    liệu tenant khác (áp dụng đúng pattern `findByTenantIdAndId` đã dùng xuyên suốt).

## 6. Danh sách file

**Mới**
- `dto/request/CreateContactRequest.java`, `BulkTargetRequest.java`, `ImportCommitRow.java`,
  `ImportCommitRequest.java`
- `dto/response/ImportRowResult.java`, `ImportPreviewResponse.java`, `ImportCommitResult.java`,
  `ImportRowError.java`
- `service/ContactImportService.java`
- `controller/ContactImportController.java` (hoặc gộp vào `ContactController` — tách riêng vì import
  đủ lớn để có controller của chính nó)

**Sửa**
- `pom.xml` — thêm `commons-csv`
- `model/ContactStatus.java` — thêm `ARCHIVED`
- `model/Contact.java` — thêm `emailSubscribed`
- `dto/response/ContactResponse.java` — thêm `channels`, `tags`, `emailSubscribed`
- `dto/request/UpdateContactRequest.java` — thêm `emailSubscribed` (tuỳ chọn)
- `repository/ContactRepository.java` — `findFirstByTenantIdAndEmail`, `findFirstByTenantIdAndPhone`,
  `bulkUpdateStatus`, `bulkUpdateSubscription`
- `repository/ChannelRepository.java` — `findByContactIdIn`
- `repository/CompanyRepository.java` — `findByTenantIdAndName`
- `service/ContactService.java` — `createContact`, bulk action methods, `loadChannelsFor`,
  `loadTagsFor`, cập nhật `getContactById`/`searchContacts`/`getContactsByIds`
- `service/SegmentService.java` — `resolveContactIds` (public, dùng cho bulk)
- `service/SegmentFieldRegistry.java` — thêm `emailSubscribed` vào `CONTACT_FIELDS`
- `controller/ContactController.java` — thêm `POST /`, các endpoint `bulk/*`, `GET /export`

**Không đổi**: `taxonomy-service`, `api-gateway` (không route/endpoint mới ngoài
`/api/v1/contacts/**` sẵn có).

## 7. Việc KHÔNG làm

- Không cho phép "force create" khi đã phát hiện trùng ở bước commit — cố tình không có lựa chọn
  này, đúng nguyên tắc mục 2.1.
- Không import custom attribute/tag từ CSV.
- Không chạy import/export dạng job nền có thể poll tiến độ.
- Không streaming export cho tập dữ liệu rất lớn.
- Không đổi hành vi `identifyContact` hiện có.
