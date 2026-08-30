# Giai đoạn 3 — Segment Engine (F5)

> Kế hoạch chi tiết cho **Giai đoạn 3** trong
> [`contact-service-upgrade-master-plan.md`](./contact-service-upgrade-master-plan.md), nối tiếp
> [`phase-2-company-entity-plan.md`](./phase-2-company-entity-plan.md) (Company entity đã xong).
> Đây là khối được ghi nhận từ Giai đoạn 0 là **"điểm hội tụ nặng nhất"** — cần cả attribute value
> (F2), company (F3), và tag (F4) đã sẵn sàng mới làm đúng được. Backend only.

## 0. Đã đọc trước khi lập kế hoạch / ràng buộc đã biết từ các giai đoạn trước

- **Custom attribute lưu JSONB** (`contacts.custom_attributes`, `companies.custom_attributes`) —
  quyết định từ Giai đoạn 1, mục 2 có ghi rõ: *"filter phức tạp theo nhiều attribute cùng lúc
  (Segment engine, F5) sẽ cần JSONB operator/GIN index... quyết định khi làm Segment (F5)"*. Giờ là
  lúc quyết: dùng toán tử containment `@>` (index-friendly với GIN) cho `EQUALS`/`NOT_EQUALS`, và
  `jsonb_exists()` (đã dùng từ Giai đoạn 1) cho `IS_SET`/`IS_NOT_SET`.
- **Giới hạn phạm vi đã chốt từ master plan (mục 6.3)**: People segment **chưa** filter chéo sang
  thuộc tính Company (join) — chỉ filter trên field/attribute/tag của chính entity đó.
- **Tag nằm ở `taxonomy-service`, khác database** — đây là ràng buộc kỹ thuật quan trọng nhất của
  giai đoạn này: Segment engine chạy native SQL trên DB `contact-service`, **không thể JOIN** sang
  bảng `tag_assignments` của `taxonomy-service`. Điều kiện theo tag phải được **resolve trước** (gọi
  Feign lấy danh sách `entityId` khớp tag), rồi đưa vào SQL dưới dạng `id IN (...)`.
- **`taxonomy-service` hiện chưa có endpoint theo chiều "tag → danh sách entityId"** — `GET
  /api/v1/tags/assignments/batch` (Giai đoạn 0) đi chiều ngược (entityId → tags). Cần thêm 1
  endpoint mới ở `taxonomy-service` cho giai đoạn này (chi tiết mục 2).
- Repo **không có Flyway/Liquibase**, chỉ `spring.jpa.hibernate.ddl-auto=update` — index kiểu GIN
  không tự tạo được qua annotation JPA thông thường, phải chạy 1 câu SQL thủ công (mục 6).

## 1. Phạm vi

**Trong phạm vi:**
1. `taxonomy-service`: thêm endpoint `GET /api/v1/tags/{id}/entities?entityType=` (tag → danh sách
   entityId khớp).
2. `contact-service`: entity `Segment` (rule lưu JSONB), CRUD segment.
3. **Rule engine**: cấu trúc rule dạng cây AND/OR đệ quy, biên dịch sang native SQL an toàn (whitelist
   field/comparator, tham số hoá toàn bộ giá trị người dùng nhập).
4. Evaluate segment → trả về danh sách Contact/Company thật (phân trang) + đếm số lượng.
5. Hỗ trợ giá trị ngày tương đối (`NOW`, `NOW-30d`) cho điều kiện theo field ngày — điều kiện bắt
   buộc để dựng lại được đúng khái niệm "Active"/"New" đã thấy trong ảnh Intercom lúc phân tích tính
   năng ban đầu.
6. Endpoint preview (đánh giá rule mà chưa lưu thành segment) — phục vụ UI xây rule tương tác.
7. Route mới ở `api-gateway` cho `/api/v1/segments/**`.

**Ngoài phạm vi (ghi rõ để tránh hiểu nhầm là thiếu sót):**
- Filter chéo People segment sang thuộc tính Company (đã chốt từ master plan).
- So sánh khoảng giá trị (`GREATER_THAN`/`LESS_THAN`) cho **custom attribute** (JSONB) — chỉ hỗ trợ
  cho **field chuẩn** (vốn có kiểu dữ liệu cố định, không cần ép kiểu động). So sánh khoảng cho
  attribute cần biết `dataType` từ `AttributeDefinition` để CAST đúng — để lại làm sau khi có nhu
  cầu thật, tránh logic ép kiểu động phức tạp ngay từ bản đầu.
- Sort tuỳ ý theo field bất kỳ trong kết quả segment — cố định `ORDER BY created_at DESC` để không
  phải whitelist thêm 1 trục tấn công (ORDER BY injection) nữa; mở rộng sau nếu cần.
- Cache/materialize kết quả segment — evaluate động mỗi lần gọi (đúng hành vi Intercom thật, và quy
  mô dữ liệu hiện tại chưa cần cache).
- Tự động seed sẵn segment "Active"/"New" cho mỗi tenant — đó là quyết định sản phẩm/onboarding,
  không phải việc của rule engine. Giai đoạn này chỉ **chứng minh** dựng được 2 rule đó (mục 7,
  bước 10-11), không cấy cứng vào DB.

## 2. `taxonomy-service` — endpoint mới: tag → entityId

```java
// repository/TagAssignmentRepository.java — them
List<TagAssignment> findByTagIdAndEntityType(String tagId, EntityType entityType);
```

```java
// service/TagService.java — them
public List<String> listEntityIdsForTag(String tenantId, String tagId, EntityType entityType) {
    TagDefinition tag = tagDefinitionRepository.findByIdAndTenantId(tagId, tenantId).orElse(null);
    if (tag == null) {
        return List.of();
    }
    return tagAssignmentRepository.findByTagIdAndEntityType(tagId, entityType).stream()
            .map(TagAssignment::getEntityId)
            .toList();
}
```

```java
// controller/TagController.java — them
@GetMapping("/{id}/entities")
public ResponseEntity<List<String>> listEntityIdsForTag(@RequestHeader("X-Tenant-Id") String tenantId,
        @PathVariable String id, @RequestParam EntityType entityType) {
    return ResponseEntity.ok(tagService.listEntityIdsForTag(tenantId, id, entityType));
}
```

Kiểm tra `tag` thuộc đúng `tenantId` **trước** khi list assignment — cùng lý do bảo mật đã áp dụng
xuyên suốt từ Giai đoạn 1 (không cho phép đoán ID để đọc dữ liệu tenant khác).

## 3. `contact-service` — model

### 3.1. `SegmentEntityType` (enum riêng, không dùng chung với `EntityType` bên `taxonomy-service`)

```java
// model/SegmentEntityType.java
public enum SegmentEntityType {
    CONTACT,
    COMPANY
}
```

Tách riêng vì `taxonomy-service.EntityType` còn có `CONVERSATION` — không liên quan tới Segment của
`contact-service`. Dùng chung sẽ tạo phụ thuộc ngữ nghĩa sai (Segment không bao giờ áp dụng cho
Conversation).

### 3.2. `SegmentRule` — cây điều kiện đệ quy (không phải entity, chỉ POJO lưu JSONB)

```java
// model/SegmentRule.java
@Getter @Setter @Builder @NoArgsConstructor @AllArgsConstructor
public class SegmentRule {
    // Node nhom (khi operator + conditions co gia tri)
    private String operator;                // "AND" | "OR"
    private List<SegmentRule> conditions;

    // Node la (khi type co gia tri)
    private String type;                    // "FIELD" | "ATTRIBUTE" | "TAG"
    private String field;                   // dung cho FIELD
    private String key;                     // dung cho ATTRIBUTE
    private String tagId;                   // dung cho TAG
    private String comparator;              // EQUALS | NOT_EQUALS | CONTAINS | IS_SET | IS_NOT_SET
                                             // | GREATER_THAN | LESS_THAN (chi FIELD)
    private Object value;
}
```

1 class duy nhất đóng cả vai trò node-nhóm lẫn node-lá (giống nhiều rule engine nhỏ gọn) — tránh
phải định nghĩa nhiều class con + polymorphic deserialization phức tạp cho 1 cấu trúc chỉ có 3 loại
lá.

### 3.3. `Segment` (entity)

```java
// model/Segment.java
@Entity
@Table(name = "segments", indexes = {
        @Index(name = "idx_segment_tenant_entity", columnList = "tenant_id, entity_type")
})
public class Segment {
    @Id @GeneratedValue(strategy = GenerationType.UUID)
    private String id;

    @Column(name = "tenant_id", nullable = false)
    private String tenantId;

    @Column(nullable = false)
    private String name;

    @Enumerated(EnumType.STRING)
    @Column(name = "entity_type", nullable = false)
    private SegmentEntityType entityType;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(columnDefinition = "jsonb", nullable = false)
    private SegmentRule rule;

    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
    // @PrePersist/@PreUpdate giong cac entity khac
}
```

Hibernate JSON mapping (`@JdbcTypeCode(SqlTypes.JSON)`) hoạt động với **bất kỳ type nào Jackson
serialize được**, không riêng `Map` — dùng thẳng cho POJO `SegmentRule` mà không cần thư viện thêm,
đúng cách đã dùng cho `customAttributes` ở Giai đoạn 1/2.

## 4. Rule engine — `SegmentQueryBuilder`

Đây là phần lõi, đóng vai trò **vừa validate vừa biên dịch** rule thành SQL trong 1 lượt duyệt cây
(không tách 1 class validator riêng — tránh duyệt cây 2 lần cho cùng 1 việc).

### 4.1. Whitelist field (chống SQL injection qua tên cột)

```java
// service/SegmentFieldRegistry.java
public record FieldMeta(String column, Class<?> javaType) {}

public final class SegmentFieldRegistry {
    public static final Map<String, FieldMeta> CONTACT_FIELDS = Map.of(
            "status", new FieldMeta("status", String.class),
            "type", new FieldMeta("type", String.class),
            "name", new FieldMeta("name", String.class),
            "email", new FieldMeta("email", String.class),
            "phone", new FieldMeta("phone", String.class),
            "createdAt", new FieldMeta("created_at", LocalDateTime.class),
            "lastActivityAt", new FieldMeta("last_activity_at", LocalDateTime.class)
    );

    public static final Map<String, FieldMeta> COMPANY_FIELDS = Map.of(
            "name", new FieldMeta("name", String.class),
            "website", new FieldMeta("website", String.class),
            "createdAt", new FieldMeta("created_at", LocalDateTime.class)
    );
}
```

Mọi `field` trong rule **bắt buộc** phải khớp key trong 2 map này — không bao giờ nội suy trực tiếp
chuỗi `field` từ request vào câu SQL.

### 4.2. Biên dịch cây rule → SQL + tham số

```java
// service/SegmentQueryBuilder.java
public class SegmentQueryBuilder {

    public record SqlFragment(String sql, List<Object> params) {}

    private static final Set<String> FIELD_COMPARATORS = Set.of(
            "EQUALS", "NOT_EQUALS", "CONTAINS", "GREATER_THAN", "LESS_THAN");
    private static final Set<String> ATTRIBUTE_COMPARATORS = Set.of(
            "EQUALS", "NOT_EQUALS", "IS_SET", "IS_NOT_SET", "CONTAINS");

    public static SqlFragment build(SegmentRule rule, Map<String, FieldMeta> fieldRegistry,
            Map<String, List<String>> tagMatchedIds, ObjectMapper objectMapper) {
        if (rule.getConditions() != null) {
            return buildGroup(rule, fieldRegistry, tagMatchedIds, objectMapper);
        }
        return buildLeaf(rule, fieldRegistry, tagMatchedIds, objectMapper);
    }

    private static SqlFragment buildGroup(SegmentRule rule, Map<String, FieldMeta> fieldRegistry,
            Map<String, List<String>> tagMatchedIds, ObjectMapper om) {
        if (!"AND".equals(rule.getOperator()) && !"OR".equals(rule.getOperator())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid group operator: " + rule.getOperator());
        }
        if (rule.getConditions().isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Group node must have at least 1 condition");
        }
        List<Object> params = new ArrayList<>();
        String joiner = " " + rule.getOperator() + " ";
        String sql = rule.getConditions().stream()
                .map(child -> {
                    SqlFragment f = build(child, fieldRegistry, tagMatchedIds, om);
                    params.addAll(f.params());
                    return "(" + f.sql() + ")";
                })
                .collect(Collectors.joining(joiner));
        return new SqlFragment(sql, params);
    }

    private static SqlFragment buildLeaf(SegmentRule rule, Map<String, FieldMeta> fieldRegistry,
            Map<String, List<String>> tagMatchedIds, ObjectMapper om) {
        return switch (rule.getType() == null ? "" : rule.getType()) {
            case "FIELD" -> buildFieldLeaf(rule, fieldRegistry);
            case "ATTRIBUTE" -> buildAttributeLeaf(rule, om);
            case "TAG" -> buildTagLeaf(rule, tagMatchedIds);
            default -> throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid node: missing operator/type");
        };
    }

    private static SqlFragment buildFieldLeaf(SegmentRule rule, Map<String, FieldMeta> fieldRegistry) {
        FieldMeta meta = fieldRegistry.get(rule.getField());
        if (meta == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Unknown field: " + rule.getField());
        }
        if (!FIELD_COMPARATORS.contains(rule.getComparator())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid comparator for FIELD: " + rule.getComparator());
        }
        Object boundValue = coerceFieldValue(meta, rule.getValue());
        String op = switch (rule.getComparator()) {
            case "EQUALS" -> "=";
            case "NOT_EQUALS" -> "<>";
            case "GREATER_THAN" -> ">";
            case "LESS_THAN" -> "<";
            case "CONTAINS" -> "LIKE";
            default -> throw new IllegalStateException(); // da check FIELD_COMPARATORS o tren
        };
        if ("CONTAINS".equals(rule.getComparator())) {
            boundValue = "%" + boundValue + "%";
        }
        return new SqlFragment(meta.column() + " " + op + " ?", List.of(boundValue));
    }

    /** Ho tro gia tri ngay tuong doi: "NOW" hoac "NOW-30d"/"NOW-2h" (resolve luc evaluate, khong luc luu). */
    private static Object coerceFieldValue(FieldMeta meta, Object rawValue) {
        if (meta.javaType() == LocalDateTime.class && rawValue instanceof String s) {
            return resolveRelativeOrLiteralDate(s);
        }
        return rawValue;
    }

    private static LocalDateTime resolveRelativeOrLiteralDate(String s) {
        if ("NOW".equals(s)) {
            return LocalDateTime.now();
        }
        if (s.startsWith("NOW-")) {
            String rest = s.substring(4);
            char unit = rest.charAt(rest.length() - 1);
            long amount = Long.parseLong(rest.substring(0, rest.length() - 1));
            return switch (unit) {
                case 'd' -> LocalDateTime.now().minusDays(amount);
                case 'h' -> LocalDateTime.now().minusHours(amount);
                default -> throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid relative date unit: " + unit);
            };
        }
        return LocalDateTime.parse(s); // ISO literal, vd "2026-01-01T00:00:00"
    }

    private static SqlFragment buildAttributeLeaf(SegmentRule rule, ObjectMapper om) {
        if (rule.getKey() == null || rule.getKey().isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "ATTRIBUTE node requires 'key'");
        }
        if (!ATTRIBUTE_COMPARATORS.contains(rule.getComparator())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid comparator for ATTRIBUTE: " + rule.getComparator());
        }
        try {
            return switch (rule.getComparator()) {
                case "IS_SET" -> new SqlFragment("jsonb_exists(custom_attributes, ?)", List.of(rule.getKey()));
                case "IS_NOT_SET" -> new SqlFragment("NOT jsonb_exists(custom_attributes, ?)", List.of(rule.getKey()));
                case "EQUALS" -> new SqlFragment("custom_attributes @> ?::jsonb",
                        List.of(om.writeValueAsString(Map.of(rule.getKey(), rule.getValue()))));
                case "NOT_EQUALS" -> new SqlFragment("NOT (custom_attributes @> ?::jsonb)",
                        List.of(om.writeValueAsString(Map.of(rule.getKey(), rule.getValue()))));
                case "CONTAINS" -> new SqlFragment("jsonb_extract_path_text(custom_attributes, ?) LIKE ?",
                        List.of(rule.getKey(), "%" + rule.getValue() + "%"));
                default -> throw new IllegalStateException();
            };
        } catch (JsonProcessingException e) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid attribute value: " + e.getMessage());
        }
    }

    private static SqlFragment buildTagLeaf(SegmentRule rule, Map<String, List<String>> tagMatchedIds) {
        if (rule.getTagId() == null || rule.getTagId().isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "TAG node requires 'tagId'");
        }
        List<String> ids = tagMatchedIds.getOrDefault(rule.getTagId(), List.of());
        if (ids.isEmpty()) {
            return new SqlFragment("1 = 0", List.of()); // khong contact/company nao co tag nay
        }
        String placeholders = ids.stream().map(id -> "?").collect(Collectors.joining(", "));
        return new SqlFragment("id IN (" + placeholders + ")", new ArrayList<>(ids));
    }
}
```

**Điểm an toàn quan trọng** (nêu rõ vì đây là SQL native, khác hẳn phần còn lại của codebase dùng
Spring Data/JPQL):
- `field` luôn tra qua whitelist `FieldMeta` — không interpolate trực tiếp.
- `comparator` luôn kiểm tra `Set` cho phép trước khi map sang toán tử SQL.
- `key` (attribute) và mọi `value` **luôn đi qua tham số hoá `?`**, kể cả khi key nằm trong JSON
  literal — literal đó được `ObjectMapper.writeValueAsString` build ra (escape đúng chuẩn JSON), bản
  thân chuỗi JSON đó vẫn chỉ là **1 tham số** `?`, không phải chuỗi SQL ghép tay.
- `tagId` chỉ dùng để tra `tagMatchedIds` (đã resolve sẵn), **không** đưa vào SQL — chỉ các
  `entityId` đã resolve (do `contact-service` tự sinh UUID, không phải input người dùng gõ tự do)
  mới được bind làm tham số `IN (...)`.
- Tag không khớp contact/company nào → `1 = 0` thay vì sinh `IN ()` rỗng (SQL không hợp lệ).

## 5. `SegmentService` — CRUD + evaluate

```java
// service/SegmentService.java (rut gon, chi phan quan trong)
@Service
@RequiredArgsConstructor
public class SegmentService {
    private final SegmentRepository segmentRepository;
    private final TaxonomyServiceClient taxonomyServiceClient;
    private final ObjectMapper objectMapper;
    @PersistenceContext private final EntityManager entityManager;

    @Transactional
    public SegmentResponse createSegment(String tenantId, CreateSegmentRequest request) {
        Segment segment = Segment.builder()
                .tenantId(tenantId).name(request.getName())
                .entityType(request.getEntityType()).rule(request.getRule()).build();
        // Chay thu 1 trang ket qua (size=1) de "fail fast" ngay luc luu neu rule sai cau truc,
        // thay vi de nguoi dung phat hien khi bam xem segment lan dau.
        evaluateRule(tenantId, segment.getEntityType(), segment.getRule(), PageRequest.of(0, 1));
        return toResponse(segmentRepository.save(segment));
    }

    @Transactional(readOnly = true)
    public Page<Object> evaluateSegment(String tenantId, String id, Pageable pageable) {
        Segment segment = segmentRepository.findByTenantIdAndId(tenantId, id);
        if (segment == null) return null;
        return evaluateRule(tenantId, segment.getEntityType(), segment.getRule(), pageable);
    }

    @Transactional(readOnly = true)
    public long countSegment(String tenantId, String id) {
        Segment segment = segmentRepository.findByTenantIdAndId(tenantId, id);
        if (segment == null) return -1;
        return countRule(tenantId, segment.getEntityType(), segment.getRule());
    }

    @Transactional(readOnly = true)
    public Page<Object> previewRule(String tenantId, SegmentEntityType entityType, SegmentRule rule, Pageable pageable) {
        return evaluateRule(tenantId, entityType, rule, pageable);
    }

    private Page<Object> evaluateRule(String tenantId, SegmentEntityType entityType, SegmentRule rule, Pageable pageable) {
        Map<String, FieldMeta> fields = entityType == SegmentEntityType.CONTACT
                ? SegmentFieldRegistry.CONTACT_FIELDS : SegmentFieldRegistry.COMPANY_FIELDS;
        String table = entityType == SegmentEntityType.CONTACT ? "contacts" : "companies";
        Class<?> entityClass = entityType == SegmentEntityType.CONTACT ? Contact.class : Company.class;

        Map<String, List<String>> tagMatchedIds = resolveTagConditions(tenantId, entityType, rule);
        SqlFragment where = SegmentQueryBuilder.build(rule, fields, tagMatchedIds, objectMapper);

        String dataSql = "SELECT * FROM " + table + " WHERE tenant_id = ? AND (" + where.sql() + ") "
                + "ORDER BY created_at DESC LIMIT ? OFFSET ?";
        Query dataQuery = entityManager.createNativeQuery(dataSql, entityClass);
        bindParams(dataQuery, tenantId, where.params(), pageable.getPageSize(), pageable.getOffset());
        @SuppressWarnings("unchecked")
        List<Object> results = dataQuery.getResultList();

        String countSql = "SELECT COUNT(*) FROM " + table + " WHERE tenant_id = ? AND (" + where.sql() + ")";
        Query countQuery = entityManager.createNativeQuery(countSql);
        bindParams(countQuery, tenantId, where.params(), null, null);
        long total = ((Number) countQuery.getSingleResult()).longValue();

        return new PageImpl<>(results, pageable, total);
    }

    /** Duyet cay tim toan bo la TAG, goi taxonomy-service resolve 1 lan/tagId (khong lap lai). */
    private Map<String, List<String>> resolveTagConditions(String tenantId, SegmentEntityType entityType, SegmentRule rule) {
        Set<String> tagIds = new HashSet<>();
        collectTagIds(rule, tagIds);
        Map<String, List<String>> result = new HashMap<>();
        for (String tagId : tagIds) {
            result.put(tagId, taxonomyServiceClient.listEntityIdsForTag(tagId, tenantId, entityType.name()));
        }
        return result;
    }

    private void collectTagIds(SegmentRule rule, Set<String> out) {
        if (rule.getConditions() != null) {
            rule.getConditions().forEach(c -> collectTagIds(c, out));
        } else if ("TAG".equals(rule.getType())) {
            out.add(rule.getTagId());
        }
    }
    // countRule(...) tuong tu evaluateRule nhung chi chay countSql - luoc bo o day cho gon
}
```

`SegmentEntityType` quyết định **bảng** (`contacts`/`companies`), **whitelist field**, và
**entityClass** để `createNativeQuery` map kết quả về đúng entity — dùng chung 1 hàm `evaluateRule`
cho cả 2 loại, không viết 2 bản riêng.

## 6. Chỉ số GIN — thao tác thủ công (không có migration tool)

```sql
-- Chay 1 lan, thu cong (docker exec vao postgres hoac psql), khong tu dong qua ddl-auto=update
CREATE INDEX IF NOT EXISTS idx_contacts_custom_attributes_gin ON contacts USING GIN (custom_attributes);
CREATE INDEX IF NOT EXISTS idx_companies_custom_attributes_gin ON companies USING GIN (custom_attributes);
```

GIN mặc định (không cần `jsonb_path_ops`) vì cần hỗ trợ cả `@>` (containment, dùng cho
`EQUALS`/`NOT_EQUALS`) lẫn `?`/`jsonb_exists` (dùng cho `IS_SET`/`IS_NOT_SET`) — `jsonb_path_ops` chỉ
tối ưu cho `@>`, sẽ không tăng tốc được `jsonb_exists`.

## 7. API

| Method | Path | Mô tả |
|---|---|---|
| `POST` | `/api/v1/segments` | Tạo segment `{name, entityType, rule}` — chạy thử (fail fast) trước khi lưu |
| `GET` | `/api/v1/segments?entityType=` | List định nghĩa segment (không evaluate) |
| `GET` | `/api/v1/segments/{id}` | Lấy 1 định nghĩa segment |
| `PATCH` | `/api/v1/segments/{id}` | Sửa `name`/`rule` (sửa rule cũng chạy thử lại) |
| `DELETE` | `/api/v1/segments/{id}` | Xoá định nghĩa segment |
| `GET` | `/api/v1/segments/{id}/results` | Evaluate, trả `Page<ContactResponse\|CompanyResponse>` tuỳ `entityType` |
| `GET` | `/api/v1/segments/{id}/count` | Chỉ đếm số lượng khớp (không lấy data) — phục vụ hiển thị số cạnh tên segment như ảnh Intercom |
| `POST` | `/api/v1/segments/preview` | `{entityType, rule}` — evaluate tạm, chưa lưu |

Controller ánh xạ `Page<Object>` (chứa `Contact`/`Company` entity thô từ native query) sang
`ContactResponse`/`CompanyResponse` bằng đúng `ContactMapper`/`CompanyMapper` đã có, dựa theo
`segment.getEntityType()` — không cần thêm mapper mới.

## 8. `api-gateway`

```properties
spring.cloud.gateway.routes[14].id=contact-service-segments
spring.cloud.gateway.routes[14].uri=${contact.service.base-url}
spring.cloud.gateway.routes[14].predicates[0]=Path=/api/v1/segments/**
```

```java
TENANT_SCOPED_PATH_PREFIXES = List.of(
    "/api/v1/contacts", "/api/v1/conversations",
    "/api/v1/tags", "/api/v1/attribute-definitions",
    "/api/v1/companies", "/api/v1/segments"
);
```

## 9. Kiểm thử

1. `taxonomy-service`, `contact-service`, `api-gateway` build sạch; bảng `segments` được tạo.
2. Chạy 2 câu `CREATE INDEX ... GIN` thủ công, verify qua `\d contacts`/`\d companies`.
3. `GET /api/v1/tags/{id}/entities?entityType=CONTACT` (mới, `taxonomy-service`) trả đúng danh sách
   `entityId` đã gán tag, rỗng nếu tag không tồn tại hoặc sai tenant.
4. Segment `FIELD` đơn (`status EQUALS ACTIVE`) → `/results` trả đúng tập contact.
5. Segment `ATTRIBUTE EQUALS` (vd `utm_source = facebook`) → khớp đúng, contact có giá trị khác
   không lọt vào.
6. Segment `TAG` (`hasTag = <tagId>`) → chỉ contact có tag đó khớp; test thêm case tag chưa gán ai
   → `/results` trả rỗng, không lỗi `IN ()`.
7. Segment `AND` kết hợp FIELD + ATTRIBUTE + TAG → đúng giao (intersection).
8. Segment `OR` kết hợp 2 điều kiện → đúng hợp (union).
9. Dựng thử **"Active"**: `FIELD lastActivityAt GREATER_THAN "NOW-30d"` → verify contact có
   `lastActivityAt` gần đây khớp, contact cũ hơn 30 ngày (hoặc `null`) không khớp.
10. Dựng thử **"New"**: `FIELD createdAt GREATER_THAN "NOW-1d"` → tương tự — 2 test này xác nhận
    khép lại đúng ý tưởng ban đầu từ lúc phân tích tính năng Intercom.
11. Rule sai (field không có trong whitelist) → `400` ngay lúc `POST /api/v1/segments` (fail-fast),
    **không** lưu segment lỗi vào DB.
12. Comparator không hợp lệ cho loại node (vd `GREATER_THAN` cho `ATTRIBUTE`) → `400`.
13. Cross-tenant: `GET /api/v1/segments/{id}` với `X-Tenant-Id` sai → `404`.
14. `GET .../count` khớp đúng `totalElements` của `GET .../results`.
15. `POST /api/v1/segments/preview` cho kết quả giống hệt segment đã lưu với cùng rule (không lưu
    gì mới).
16. Lặp lại bước 4-8 cho `entityType = COMPANY` (đổi field theo `COMPANY_FIELDS`) — xác nhận
    `evaluateRule` dùng chung đúng cho cả 2 loại entity.
17. Qua `api-gateway`: `401` thiếu JWT, `403` có JWT nhưng thiếu `X-Tenant-Id`, `200` khi đủ.

## 10. Danh sách file

**`taxonomy-service`**
- `repository/TagAssignmentRepository.java` — thêm `findByTagIdAndEntityType`
- `service/TagService.java` — thêm `listEntityIdsForTag`
- `controller/TagController.java` — thêm `GET /{id}/entities`

**`contact-service` (mới)**
- `model/SegmentEntityType.java`
- `model/SegmentRule.java`
- `model/Segment.java`
- `repository/SegmentRepository.java`
- `dto/request/CreateSegmentRequest.java`, `UpdateSegmentRequest.java`, `PreviewSegmentRequest.java`
- `dto/response/SegmentResponse.java`, `SegmentCountResponse.java`
- `service/SegmentFieldRegistry.java`
- `service/SegmentQueryBuilder.java`
- `service/SegmentService.java`
- `controller/SegmentController.java`

**`contact-service` (sửa)**
- `client/TaxonomyServiceClient.java` — thêm `listEntityIdsForTag`

**`api-gateway`**
- `application.properties` — route `[14]`
- `config/AuthorizationFilter.java` — thêm `/api/v1/segments`

**Hạ tầng**
- 2 câu `CREATE INDEX ... GIN` chạy thủ công (mục 6) — không có file migration tự động.

## 11. Việc KHÔNG làm trong Giai đoạn 3

- Không filter People segment theo thuộc tính Company.
- Không so sánh khoảng (`GREATER_THAN`/`LESS_THAN`) cho custom attribute JSONB.
- Không cho sort tuỳ ý theo field từ request.
- Không cache/materialize kết quả segment.
- Không tự seed segment "Active"/"New" mặc định cho tenant mới.
- Không xử lý trường hợp 1 tag có hàng chục nghìn assignment (danh sách `IN (...)` dài) — chấp nhận
  ở quy mô hiện tại, ghi nhận là giới hạn đã biết trước.
