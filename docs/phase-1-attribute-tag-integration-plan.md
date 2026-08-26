# Giai đoạn 1 — Attribute Value + Tag Integration vào `contact-service` (F2 + F4)

> Kế hoạch chi tiết cho **Giai đoạn 1** trong
> [`contact-service-upgrade-master-plan.md`](./contact-service-upgrade-master-plan.md), nối tiếp
> [`phase-0-taxonomy-service-plan.md`](./phase-0-taxonomy-service-plan.md) (đã triển khai và verify
> xong). Mục tiêu: `contact-service` thực sự lưu **giá trị** custom attribute cho từng Contact
> (F2) và tích hợp **Tag** (F4) — cả hai chỉ phụ thuộc F1, làm song song được, không phụ thuộc lẫn
> nhau. Backend only.

## 0. Đã đọc trước khi lập kế hoạch

- `taxonomy-service` (F1) đã chạy, đã verify: 3 bảng, API Tag + Attribute Definition, queue
  `taxonomy.attribute-definition.deleted` (+ DLX/DLQ) publish `AFTER_COMMIT` khi xoá 1
  `AttributeDefinition`, payload `{tenantId, entityType, attributeId, attributeKey}`.
- `contact-service` đã có `TaxonomyServiceClient` (Feign, `client/TaxonomyServiceClient.java`) —
  hiện có `listAttributeDefinitions` và `getTagsForEntities` (batch), **chưa gọi ở đâu**. Giai đoạn
  này sẽ dùng thật + bổ sung thêm method.
- **Phát hiện quan trọng khi đọc lại `conversation-service`** (consumer của `contact.merged`):
  `conversation-service/.../config/RabbitMQConfig.java` phải khai báo tường minh
  `DefaultJacksonJavaTypeMapper.setIdClassMapping(...)` ánh xạ FQCN của event bên producer
  (`iuh.fit.contactservice.event.ContactMergedEvent`) sang class nội bộ của nó — vì mỗi service có
  DTO event riêng, không dùng chung jar, nên `JacksonJsonMessageConverter` mặc định không tự resolve
  được `__TypeId__` header và sẽ ném `MessageConversionException`. `contact-service` hiện tại
  (`config/RabbitMQConfig.java`) chỉ có `jsonMessageConverter()` trần, dùng để **publish**
  `ContactMergedEvent` — bean này cần sửa để **vừa publish vừa consume**, thêm ánh xạ
  `iuh.fit.taxonomyservice.event.AttributeDefinitionDeletedEvent` → DTO nội bộ mới của
  `contact-service`. Việc thêm `idClassMapping` không ảnh hưởng hành vi publish hiện có (mapping chỉ
  tác động chiều nhận, chiều gửi Jackson vẫn tự ghi FQCN thật của object đang gửi).
- Route gateway `/api/v1/contacts/**` (đã có từ trước) là wildcard — mọi endpoint mới thêm dưới
  `/api/v1/contacts/{id}/...` **tự động** được route + tenant-scoped đúng, **không cần sửa gì ở
  `api-gateway`** trong giai đoạn này.
- `Contact.java` hiện có `@PrePersist`/`@PreUpdate` tự set `updatedAt`. Native bulk `UPDATE` (dùng
  cho việc dọn key mồ côi) **bỏ qua** lifecycle callback này — đây là điều **muốn có**: contact
  không thực sự bị người dùng sửa, chỉ là 1 attribute definition ở nơi khác bị xoá, không nên đổi
  `updatedAt` của hàng nghìn contact chỉ vì việc đó.

## 1. Phạm vi

**Trong phạm vi:**
1. `Contact` có cột JSONB `custom_attributes` lưu giá trị attribute (chỉ entityType `CONTACT` —
   `COMPANY` chưa tồn tại, để F3 xử lý sau).
2. Endpoint `PATCH /api/v1/contacts/{id}/attributes` — set/xoá giá trị, validate theo
   `AttributeDefinition` lấy trực tiếp từ `taxonomy-service` (không cache — xem lý do mục 3.3).
3. `ContactResponse` trả thêm `customAttributes` (tự động có ở mọi endpoint dùng `ContactMapper`,
   kể cả list/search — vì dữ liệu nằm ngay trên `Contact`, không cần gọi thêm service nào).
4. Consumer `@RabbitListener` cho `taxonomy.attribute-definition.deleted`: xoá key mồ côi khỏi
   `custom_attributes` của mọi Contact thuộc đúng tenant khi definition bị xoá ở `taxonomy-service`.
5. 3 endpoint quản lý tag theo từng contact: gán, gỡ, list — gọi qua `TaxonomyServiceClient`
   (bổ sung method mới), có kiểm tra contact thuộc đúng tenant trước khi forward sang
   `taxonomy-service` (tránh 1 tenant thao tác tag lên contact của tenant khác).

**Ngoài phạm vi (để giai đoạn sau):**
- `Company` chưa tồn tại → mọi thứ ở đây chỉ áp dụng cho `entityType = CONTACT`.
- Nhúng danh sách tag vào `ContactResponse`/list contacts (đó là F8 — cần gọi batch sang
  `taxonomy-service`, khác bản chất với attribute value vốn đã nằm sẵn trên `Contact`).
- Dọn `TagAssignment` mồ côi khi 1 Contact bị xoá cứng (`DELETE /{id}`) — vẫn là nợ kỹ thuật đã ghi
  nhận từ Giai đoạn 0, **không** giải quyết ở đây để tránh mở rộng phạm vi thêm 1 endpoint mới bên
  `taxonomy-service` (xoá-theo-entity) chỉ vì tiện tay.
- Cache attribute definition ở phía `contact-service` — xem lý do không làm ở mục 3.3.
- GIN index trên `custom_attributes` — quyết định khi làm Segment engine (F5), lúc đó mới biết rõ
  pattern filter thật để đánh index đúng chỗ, tránh index thừa/sai bây giờ.

## 2. `Contact` — thêm cột JSONB

```java
// model/Contact.java — thêm field
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;
import java.util.HashMap;
import java.util.Map;

@JdbcTypeCode(SqlTypes.JSON)
@Column(name = "custom_attributes", columnDefinition = "jsonb")
@Builder.Default
private Map<String, Object> customAttributes = new HashMap<>();
```

Dùng JSON mapping built-in của Hibernate 7 (`@JdbcTypeCode(SqlTypes.JSON)`) — **không** cần thêm
dependency (kiểu `hypersistence-utils`), phiên bản Spring Boot 4.1.0 / Hibernate 7.4 đang dùng đã hỗ
trợ sẵn.

**Lưu ý bắt buộc khi code**: `@Builder.Default` chỉ áp dụng khi tạo entity mới qua builder — Contact
load từ DB (contact cũ, cột vừa thêm chưa có giá trị → `NULL`) sẽ có `getCustomAttributes() == null`.
Mọi chỗ ghi vào map này phải null-check trước, không được giả định luôn khởi tạo sẵn.

**Vì sao JSONB thay vì bảng EAV riêng** (quyết định treo lại từ Giai đoạn 0, chốt ở đây): đọc 1
contact kèm toàn bộ attribute value là 1 lần đọc cột, không cần join — đúng với cách
`ContactResponse` hiện đang phẳng. EAV sẽ cần N dòng/N cột kiểu dữ liệu khác nhau (value_string,
value_number...) và join thêm mỗi lần list contact. Chi phí đánh đổi là filter phức tạp theo nhiều
attribute cùng lúc (Segment engine, F5) sẽ cần JSONB operator/GIN index thay vì `WHERE` thường —
chấp nhận được vì F5 vẫn phải viết native query dù chọn cách nào.

## 3. Endpoint `PATCH /api/v1/contacts/{id}/attributes`

### 3.1. Request/response

- Request body: `Map<String, Object>` phẳng, ví dụ `{"utm_source": "facebook", "budget": 5000}`.
  Không cần DTO wrapper riêng — 1 field duy nhất, giữ tối giản.
- Value `null` cho 1 key = **xoá key đó** khỏi `custom_attributes` (không phải lỗi).
- Response: `ContactResponse` đầy đủ (đã có `customAttributes` sau khi merge).
- Đây là **merge** (partial update), giống hệt tinh thần `updateContact` hiện tại (chỉ set field
  nếu request có gửi) — không phải replace toàn bộ map.

### 3.2. Validate theo `AttributeDefinition`

```java
// service/ContactService.java — method mới
@Transactional
public ContactResponse updateContactAttributes(String id, String tenantId, Map<String, Object> incoming) {
    Contact contact = contactRepository.findByTenantIdAndId(tenantId, id);
    if (contact == null) {
        return null;
    }
    if (incoming == null || incoming.isEmpty()) {
        return contactMapper.toContactResponse(contact);
    }

    List<AttributeDefinitionResponse> definitions =
            taxonomyServiceClient.listAttributeDefinitions(tenantId, "CONTACT");
    Map<String, AttributeDefinitionResponse> byKey = definitions.stream()
            .collect(Collectors.toMap(AttributeDefinitionResponse::getKey, d -> d));

    Map<String, Object> current = contact.getCustomAttributes();
    if (current == null) {
        current = new HashMap<>();
        contact.setCustomAttributes(current);
    }

    List<String> errors = new ArrayList<>();
    for (Map.Entry<String, Object> entry : incoming.entrySet()) {
        String key = entry.getKey();
        Object value = entry.getValue();
        if (value == null) {
            current.remove(key);
            continue;
        }
        AttributeDefinitionResponse def = byKey.get(key);
        if (def == null) {
            errors.add("Unknown attribute key: " + key);
            continue;
        }
        if (!matchesDataType(value, def.getDataType())) {
            errors.add("Attribute '" + key + "' expects " + def.getDataType() + " but got: " + value);
            continue;
        }
        current.put(key, value);
    }
    if (!errors.isEmpty()) {
        throw new ResponseStatusException(HttpStatus.BAD_REQUEST, String.join("; ", errors));
    }

    return contactMapper.toContactResponse(contactRepository.save(contact));
}

private boolean matchesDataType(Object value, String dataType) {
    return switch (dataType) {
        case "STRING" -> value instanceof String;
        case "NUMBER" -> value instanceof Number;
        case "BOOLEAN" -> value instanceof Boolean;
        case "DATE" -> value instanceof String s && isValidIsoDate(s);
        default -> false;
    };
}

private boolean isValidIsoDate(String s) {
    try {
        java.time.LocalDate.parse(s);
        return true;
    } catch (java.time.format.DateTimeParseException e) {
        return false;
    }
}
```

`ResponseStatusException` (built-in Spring, không cần tự định nghĩa `AppException`/`ErrorCode` mới)
— khớp mức độ tối giản hiện có của `contact-service` (chưa có exception framework riêng).

### 3.3. Quyết định: KHÔNG cache attribute definition trong giai đoạn này

Kế hoạch Giai đoạn 0 để ngỏ việc cache. Chốt ở đây: **không cache** cho đường ghi (validate khi
`PATCH .../attributes`) — gọi `taxonomyServiceClient.listAttributeDefinitions` trực tiếp mỗi lần.
Lý do: ghi attribute không phải hot path (tần suất thấp hơn nhiều so với đọc danh sách contact), gọi
Feign nội bộ cùng mạng Docker chỉ vài ms, và cache không có TTL kèm theo rủi ro **stale sau khi ai
đó tạo attribute definition mới** (Giai đoạn 0 chỉ phát event khi **xoá**, không phát khi **tạo** —
xem `phase-0-taxonomy-service-plan.md` mục 4) — nếu cache mà không có cách invalidate khi tạo mới,
attribute vừa tạo sẽ bị từ chối "Unknown attribute key" cho tới khi cache tự hết hạn hoặc service
restart. Việc cache (nếu cần) chỉ nên làm cho đường **đọc** hàng loạt (list contact hiển thị cột) ở
F8, lúc đó mới rõ có thực sự là hot path hay không.

### 3.4. Controller

```java
// controller/ContactController.java — thêm
@PatchMapping("/{id}/attributes")
public ResponseEntity<ContactResponse> updateContactAttributes(@PathVariable String id,
        @RequestHeader("X-Tenant-Id") String tenantId, @RequestBody Map<String, Object> attributes) {
    ContactResponse updated = contactService.updateContactAttributes(id, tenantId, attributes);
    return updated == null ? ResponseEntity.notFound().build() : ResponseEntity.ok(updated);
}
```

### 3.5. `ContactResponse` — thêm field

```java
// dto/response/ContactResponse.java — thêm
private Map<String, Object> customAttributes;
```

`ContactMapper` (MapStruct) tự map theo tên field trùng khớp, không cần cấu hình thêm.

## 4. Consumer: dọn key mồ côi khi `AttributeDefinition` bị xoá

### 4.1. DTO event (bản sao nội bộ của `contact-service`, đúng nguyên tắc mỗi service tự có DTO
event riêng — xem cách `conversation-service` làm với `ContactMergedEvent`)

```java
// dto/event/AttributeDefinitionDeletedEvent.java
@Data @Builder @NoArgsConstructor @AllArgsConstructor
public class AttributeDefinitionDeletedEvent {
    private String tenantId;
    private String entityType;
    private String attributeId;
    private String attributeKey;
}
```

### 4.2. Sửa `RabbitMQConfig` hiện có — thêm type mapping cho chiều nhận

```java
// config/RabbitMQConfig.java — sửa bean jsonMessageConverter()
@Bean
public MessageConverter jsonMessageConverter() {
    DefaultJacksonJavaTypeMapper typeMapper = new DefaultJacksonJavaTypeMapper();
    typeMapper.setIdClassMapping(Map.of(
            "iuh.fit.taxonomyservice.event.AttributeDefinitionDeletedEvent",
            AttributeDefinitionDeletedEvent.class));

    JacksonJsonMessageConverter converter = new JacksonJsonMessageConverter();
    converter.setJavaTypeMapper(typeMapper);
    return converter;
}
```

Phần khai báo `Queue`/`DLX`/`DLQ` cho `contact.merged` trong file này **giữ nguyên không đổi** —
`contact-service` không tự khai báo lại queue `taxonomy.attribute-definition.deleted` (đúng nguyên
tắc: `taxonomy-service` là owner, đã khai báo topology ở Giai đoạn 0).

### 4.3. Repository — bulk update native query

```java
// repository/ContactRepository.java — thêm
@Modifying
@Query(value = "UPDATE contacts SET custom_attributes = custom_attributes - :key "
        + "WHERE tenant_id = :tenantId AND jsonb_exists(custom_attributes, :key)", nativeQuery = true)
int removeCustomAttributeKey(@Param("tenantId") String tenantId, @Param("key") String key);
```

**Lưu ý kỹ thuật dễ mắc lỗi**: toán tử jsonb "key tồn tại" trong Postgres là `?`, nhưng ký tự `?`
trùng với placeholder tham số JDBC — dùng thẳng `custom_attributes ? :key` trong native query sẽ bị
JDBC driver hiểu nhầm thành tham số thứ N và lỗi lúc chạy. Dùng hàm `jsonb_exists(...)` (tương đương
`?` về ngữ nghĩa) để né hoàn toàn xung đột ký tự này.

### 4.4. Listener

```java
// listener/AttributeDefinitionDeletedEventListener.java
@Slf4j
@Component
@RequiredArgsConstructor
public class AttributeDefinitionDeletedEventListener {
    private final ContactRepository contactRepository;

    @RabbitListener(queues = "taxonomy.attribute-definition.deleted")
    @Transactional
    public void handleAttributeDefinitionDeleted(AttributeDefinitionDeletedEvent event) {
        if (!"CONTACT".equals(event.getEntityType())) {
            return; // Giai doan 1 chi quan ly Contact; COMPANY xu ly khi F3 xong
        }
        int updated = contactRepository.removeCustomAttributeKey(event.getTenantId(), event.getAttributeKey());
        log.info("Removed orphaned attribute key='{}' from {} contact(s), tenantId={}",
                event.getAttributeKey(), updated, event.getTenantId());
    }
}
```

`@Transactional` bắt buộc trên method có gọi `@Modifying` query. Bulk native `UPDATE` này **bỏ qua**
`@PreUpdate` của entity `Contact` (không đi qua vòng đời JPA) — đúng như nêu ở mục 0, không đổi
`updatedAt` của các contact bị ảnh hưởng.

## 5. Tag integration (F4)

### 5.1. Bổ sung method cho `TaxonomyServiceClient`

```java
// client/TaxonomyServiceClient.java — thêm 3 method
@PostMapping("/api/v1/tags/{tagId}/assignments")
TagResponse assignTag(@PathVariable("tagId") String tagId,
        @RequestHeader("X-Tenant-Id") String tenantId, @RequestBody AssignTagRequest request);

@DeleteMapping("/api/v1/tags/{tagId}/assignments/{entityId}")
void unassignTag(@PathVariable("tagId") String tagId, @PathVariable("entityId") String entityId,
        @RequestHeader("X-Tenant-Id") String tenantId, @RequestParam("entityType") String entityType);

@GetMapping("/api/v1/tags/assignments")
List<TagResponse> listTagsForEntity(@RequestHeader("X-Tenant-Id") String tenantId,
        @RequestParam("entityType") String entityType, @RequestParam("entityId") String entityId);
```

DTO mới phía `contact-service` (bản sao nhẹ, đúng nguyên tắc mỗi service tự có DTO riêng):

```java
// dto/request/AssignTagRequest.java
@Getter @Setter @Builder @NoArgsConstructor @AllArgsConstructor
public class AssignTagRequest {
    private String entityType;
    private String entityId;
    private String createdBy;
}
```

### 5.2. Service — luôn xác nhận contact thuộc đúng tenant trước khi forward

```java
// service/ContactService.java — thêm
@Transactional
public TagResponse assignTagToContact(String contactId, String tenantId, String tagId, String createdBy) {
    Contact contact = contactRepository.findByTenantIdAndId(tenantId, contactId);
    if (contact == null) {
        return null;
    }
    AssignTagRequest request = AssignTagRequest.builder()
            .entityType("CONTACT")
            .entityId(contactId)
            .createdBy(createdBy)
            .build();
    return taxonomyServiceClient.assignTag(tagId, tenantId, request);
}

@Transactional
public boolean unassignTagFromContact(String contactId, String tenantId, String tagId) {
    Contact contact = contactRepository.findByTenantIdAndId(tenantId, contactId);
    if (contact == null) {
        return false;
    }
    taxonomyServiceClient.unassignTag(tagId, contactId, tenantId, "CONTACT");
    return true;
}

@Transactional(readOnly = true)
public List<TagResponse> listContactTags(String contactId, String tenantId) {
    Contact contact = contactRepository.findByTenantIdAndId(tenantId, contactId);
    if (contact == null) {
        return null;
    }
    return taxonomyServiceClient.listTagsForEntity(tenantId, "CONTACT", contactId);
}
```

Bước `findByTenantIdAndId` trước khi gọi `taxonomyServiceClient` **là điểm mấu chốt bảo mật**:
`taxonomy-service` tự nó tin tưởng tuyệt đối `X-Tenant-Id` do caller gửi (đúng thiết kế Giai đoạn 0
— nó là internal service, không tự xác thực tenant membership). Nếu `contact-service` forward thẳng
`contactId` từ path mà không kiểm tra chủ sở hữu trước, 1 tenant có thể gắn/gỡ/xem tag của contact
thuộc tenant khác miễn đoán đúng UUID — điều mà API `contacts` khác (`getContactById`,
`addContactNote`...) đã kiểm tra sẵn (dù `addContactNote` hiện tại thực ra **chưa** kiểm tra tenant —
gap có sẵn từ trước, không thuộc phạm vi sửa ở đây, nhưng endpoint mới lần này **phải** làm đúng
ngay từ đầu).

### 5.3. Controller

```java
// controller/ContactController.java — thêm
@PostMapping("/{id}/tags/{tagId}")
public ResponseEntity<TagResponse> assignTag(@PathVariable String id, @PathVariable String tagId,
        @RequestHeader("X-Tenant-Id") String tenantId,
        @RequestParam(required = false) String createdBy) {
    TagResponse response = contactService.assignTagToContact(id, tenantId, tagId, createdBy);
    return response == null ? ResponseEntity.notFound().build() : ResponseEntity.ok(response);
}

@DeleteMapping("/{id}/tags/{tagId}")
public ResponseEntity<Void> unassignTag(@PathVariable String id, @PathVariable String tagId,
        @RequestHeader("X-Tenant-Id") String tenantId) {
    boolean removed = contactService.unassignTagFromContact(id, tenantId, tagId);
    return removed ? ResponseEntity.noContent().build() : ResponseEntity.notFound().build();
}

@GetMapping("/{id}/tags")
public ResponseEntity<List<TagResponse>> listTags(@PathVariable String id,
        @RequestHeader("X-Tenant-Id") String tenantId) {
    List<TagResponse> tags = contactService.listContactTags(id, tenantId);
    return tags == null ? ResponseEntity.notFound().build() : ResponseEntity.ok(tags);
}
```

Không route mới ở `api-gateway` — cả 3 path đều rơi vào wildcard `/api/v1/contacts/**` đã có sẵn từ
trước, đã tenant-scoped.

## 6. Kiểm thử Giai đoạn 1

1. `contact-service` build sạch (`mvn compile`), Hibernate `ddl-auto=update` tự thêm cột
   `custom_attributes jsonb` vào bảng `contacts` hiện có (không phá dữ liệu cũ — cột mới `NULL`).
2. Tạo 1 `AttributeDefinition` (`utm_source`, STRING) qua `taxonomy-service` cho 1 tenant test.
3. `PATCH /api/v1/contacts/{id}/attributes` với `{"utm_source":"facebook"}` → `200`, `GET` lại
   contact thấy `customAttributes.utm_source == "facebook"`.
4. `PATCH` với key không tồn tại (`{"khong_ton_tai":"x"}`) → `400`, message rõ ràng, **không** lưu gì.
5. `PATCH` với sai kiểu (tạo definition `budget` NUMBER, gửi `{"budget":"abc"}`) → `400`.
6. `PATCH` với `{"utm_source": null}` → key bị xoá khỏi `customAttributes`.
7. Xoá `AttributeDefinition` `utm_source` ở `taxonomy-service` (contact ở bước 3 vẫn còn giá trị đó)
   → chờ vài giây → `GET` lại contact, xác nhận `utm_source` đã biến mất khỏi `customAttributes` (do
   listener xử lý event, verify qua log "Removed orphaned attribute key...").
8. Tạo 1 Tag ở `taxonomy-service`, gọi `POST /api/v1/contacts/{id}/tags/{tagId}` → `200`;
   `GET /api/v1/contacts/{id}/tags` → thấy tag; `DELETE .../tags/{tagId}` → `204`; `GET` lại → rỗng.
9. Test cross-tenant: gọi `PATCH .../attributes` hoặc `POST .../tags/{tagId}` với `contactId` thuộc
   tenant A nhưng header `X-Tenant-Id` là tenant B → `404` (không phải lỗi từ `taxonomy-service`, mà
   bị chặn ngay ở bước `findByTenantIdAndId` trong `contact-service`).
10. Qua `api-gateway`: xác nhận 3 endpoint mới vẫn đi qua route `/api/v1/contacts/**` sẵn có, vẫn bị
    chặn nếu thiếu `X-Tenant-Id` (kế thừa hành vi đã verify ở Giai đoạn 0, không cần cấu hình thêm).

## 7. Danh sách file sẽ tạo/sửa (chỉ `contact-service`, không đụng `taxonomy-service`/`api-gateway`)

- `model/Contact.java` — thêm field `customAttributes` (JSONB)
- `dto/response/ContactResponse.java` — thêm field `customAttributes`
- `dto/event/AttributeDefinitionDeletedEvent.java` — mới
- `dto/request/AssignTagRequest.java` — mới
- `listener/AttributeDefinitionDeletedEventListener.java` — mới
- `repository/ContactRepository.java` — thêm `removeCustomAttributeKey`
- `client/TaxonomyServiceClient.java` — thêm `assignTag`, `unassignTag`, `listTagsForEntity`
- `service/ContactService.java` — thêm `updateContactAttributes`, `assignTagToContact`,
  `unassignTagFromContact`, `listContactTags` + helper `matchesDataType`/`isValidIsoDate`
- `controller/ContactController.java` — thêm 4 endpoint
- `config/RabbitMQConfig.java` — sửa `jsonMessageConverter()` thêm type mapping chiều nhận

## 8. Việc KHÔNG làm trong Giai đoạn 1

- Không đụng `Company`/entityType `COMPANY` — chưa tồn tại, để F3.
- Không nhúng tag vào `ContactResponse` mặc định hay vào response của list/search — đó là F8.
- Không cache attribute definition (lý do mục 3.3).
- Không thêm GIN index cho `custom_attributes` — để F5 quyết định theo pattern filter thật.
- Không dọn `TagAssignment` mồ côi khi Contact bị xoá cứng — vẫn là nợ kỹ thuật đã ghi nhận, chưa
  đủ lý do để mở thêm 1 endpoint xoá-theo-entity bên `taxonomy-service` chỉ để giải quyết việc này.
- Không sửa gì ở `api-gateway` — toàn bộ endpoint mới nằm gọn trong route wildcard đã có.
