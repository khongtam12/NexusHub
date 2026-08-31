# Giai đoạn 5 — Attribute lifecycle (archive) + Segment range-compare cho attribute

> Kế hoạch chi tiết nối tiếp [`review-attribute-segment-vs-intercom.md`](./review-attribute-segment-vs-intercom.md)
> (mục 3, ưu tiên P0 + P1). Đọc trước 2 file đó để có đủ ngữ cảnh — tài liệu này chỉ tập trung vào
> **thiết kế cụ thể + danh sách file** để lập trình, không lặp lại phần đối chiếu Intercom.

## 0. Xác nhận trạng thái code hiện tại (đọc trước khi lập kế hoạch)

- `AttributeDefinitionService.deleteAttributeDefinition` (`taxonomy-service`) đang **xoá cứng**
  row + publish `AttributeDefinitionDeletedEvent` → `contact-service`
  (`AttributeDefinitionDeletedEventListener`) xoá vĩnh viễn key khỏi
  `contacts.custom_attributes` / `companies.custom_attributes` qua
  `ContactRepository/CompanyRepository.removeCustomAttributeKey`.
- `SegmentRepository` (`contact-service`) hiện chỉ có `findByTenantIdAndEntityType`,
  `findByTenantIdAndId` (kế thừa `JpaRepository`, không có query tuỳ biến nào khác).
- `SegmentQueryBuilder.buildAttributeLeaf` chỉ nhận `SegmentRule` + `ObjectMapper`, **không biết
  `dataType`** của attribute — đây là lý do chưa làm được `GREATER_THAN`/`LESS_THAN` cho
  `ATTRIBUTE` (đã ghi rõ trong `phase-3-segment-engine-plan.md`).
- `AttributeDefinitionResponse`/`SegmentResponse` (cả 2 phía) đều là `@Data @Builder` đơn giản,
  không có field nào khác ngoài những gì đã liệt kê — thêm field mới không phá vỡ gì.
- Route gateway `/api/v1/segments/**` và `/api/v1/attribute-definitions/**` đã tenant-scoped sẵn
  (`AuthorizationFilter`) — endpoint mới trong 2 prefix này **không cần sửa gateway**.

## 1. Phạm vi

**Trong phạm vi đợt này:**
1. **Phần A** — Đổi `DELETE /attribute-definitions/{id}` từ hard-delete sang **archive** (soft
   delete), giữ nguyên giá trị lịch sử trên contact/company.
2. **Phần B** — Endpoint cảnh báo: liệt kê Segment đang tham chiếu 1 attribute `key`, gọi trước khi
   archive để cảnh báo người dùng (không chặn cứng).
3. **Phần C** — Hỗ trợ `GREATER_THAN`/`LESS_THAN` cho node `ATTRIBUTE` khi `dataType` là `NUMBER`
   hoặc `DATE`.
4. **Phần D** — Soft limit số lượng attribute *đang active* / tenant / entityType.

**Ngoài phạm vi (để tránh hiểu nhầm là thiếu sót):**
- **Hard purge thật sự** (xoá vĩnh viễn 1 attribute đã archive + dọn `custom_attributes`) — pipeline
  event đã có sẵn (`AttributeDefinitionDeletedEvent` + listener), đợt này chỉ **ngừng gọi** nó từ
  action archive; việc thêm 1 action "Purge vĩnh viễn" riêng (dùng lại đúng pipeline này) để dành
  cho nhu cầu thật sau này (vd tuân thủ xoá dữ liệu theo yêu cầu khách hàng).
- **Restore attribute đã archive** — không có nút "khôi phục" trong đợt này; muốn dùng lại đúng
  `key` cũ là không thể (xem mục 2.1, giữ đúng hành vi Intercom: key đã archive không tái sử dụng
  được).
- **Cảnh báo độ phức tạp query / giới hạn kết quả lớn** (mục 3.5 của review doc).
- **Company `lastActivityAt` thật** (mục 3.6 của review doc) — cần quyết định sản phẩm riêng.
- **CSV import map attribute** (mục 3.7 của review doc) — việc của FE import flow, không liên quan
  lifecycle attribute.
- **So sánh khoảng cho `ATTRIBUTE` khi `dataType = STRING/BOOLEAN`** — không có ý nghĩa toán học,
  giữ nguyên chỉ EQUALS/NOT_EQUALS/IS_SET/IS_NOT_SET/CONTAINS cho 2 kiểu này.

## 2. Phần A — Archive thay vì hard-delete

### 2.1. Model — `taxonomy-service`

```java
// model/AttributeDefinition.java — thêm 1 field
private LocalDateTime archivedAt; // null = đang active
```

Giữ nguyên `uniqueConstraint (tenant_id, entity_type, attr_key)` — **không** nới lỏng để cho tạo
lại cùng key sau khi archive. Lý do (đúng tinh thần Intercom, đã phân tích ở review doc): nếu cho
tái sử dụng key, 1 key có thể trỏ tới 2 attribute khác thời điểm với `dataType`/lịch sử khác nhau →
dữ liệu cũ trong `custom_attributes` sẽ bị hiểu sai kiểu. Không cần migration tool — cột mới
nullable, tự thêm qua `ddl-auto=update` giống các cột khác trong repo.

### 2.2. Service — `taxonomy-service`

```java
// service/AttributeDefinitionService.java
@Transactional
public boolean deleteAttributeDefinition(String tenantId, String id) {
    AttributeDefinition definition = attributeDefinitionRepository.findByIdAndTenantId(id, tenantId).orElse(null);
    if (definition == null || definition.getArchivedAt() != null) {
        return false; // đã archive rồi thì coi như không tìm thấy (idempotent, tránh archive 2 lần)
    }
    definition.setArchivedAt(LocalDateTime.now());
    attributeDefinitionRepository.save(definition);
    // KHÔNG publish AttributeDefinitionDeletedEvent nữa — giá trị cũ trên contact/company
    // được giữ nguyên, chỉ ẩn khỏi danh sách active (đúng hành vi archive của Intercom).
    return true;
}
```

`listAttributeDefinitions` mặc định lọc `archivedAt IS NULL`:

```java
// repository/AttributeDefinitionRepository.java
List<AttributeDefinition> findByTenantIdAndEntityTypeAndArchivedAtIsNull(String tenantId, EntityType entityType);
```

`AttributeDefinitionService.listAttributeDefinitions` đổi sang gọi query trên. Không thêm tham số
`includeArchived` ở đợt này (không có màn hình "xem archived" — nằm ngoài phạm vi).

### 2.3. DTO/Controller — `taxonomy-service`

- `AttributeDefinitionResponse` thêm `LocalDateTime archivedAt` (luôn `null` vì list chỉ trả active,
  nhưng để sẵn field cho tương lai — **không** phải suy đoán field thừa, mà vì `TaxonomyMapper` map
  thẳng từ entity, thêm field ở response là tự nhiên khi entity có field mới).
- `AttributeDefinitionController` — không đổi route/method, giữ nguyên `DELETE /{id}` (ý nghĩa vẫn
  là "gỡ attribute khỏi danh sách dùng", chỉ đổi hành vi ngầm bên dưới — **frontend không cần đổi
  URL gọi**, chỉ đổi text hiển thị).

### 2.4. Frontend — `attribute-definition-settings.tsx`

Đổi nội dung `Popconfirm` (dòng 157-165 hiện tại) từ cảnh báo xoá dữ liệu sang đúng ngữ nghĩa
archive:

```tsx
<Popconfirm
  title="Ngừng dùng attribute này?"
  description="Attribute sẽ không còn hiển thị để chỉnh sửa hoặc tạo mới trong Segment. Giá trị đã lưu trên contact/company vẫn được giữ nguyên."
  onConfirm={() => handleDelete(record.id)}
  okText="Ngừng dùng"
  cancelText="Huỷ"
>
```

`AttributeDefinitionResponse` (frontend type) thêm `archivedAt?: string | null` cho khớp backend
(không dùng ngay, nhưng giữ type đồng bộ 2 phía là quy ước đã áp dụng xuyên suốt repo).

## 3. Phần B — Cảnh báo Segment đang tham chiếu attribute

Quyết định kiến trúc: **không** cho `taxonomy-service` gọi ngược sang `contact-service` (tránh phụ
thuộc vòng — hiện tại chiều gọi luôn là `contact-service → taxonomy-service`, chưa từng đảo
chiều). Thay vào đó, **frontend gọi thẳng `contact-service`** trước khi archive — đúng pattern đã
có sẵn ở `SegmentRuleBuilder` (frontend tự phối hợp 2 service độc lập, không cần backend proxy).

### 3.1. `contact-service` — endpoint mới

```java
// repository/SegmentRepository.java — thêm
List<Segment> findByTenantIdAndEntityType(String tenantId, SegmentEntityType entityType); // đã có sẵn, dùng lại
```

```java
// service/SegmentService.java — thêm method
@Transactional(readOnly = true)
public List<SegmentResponse> findSegmentsReferencingAttribute(String tenantId, SegmentEntityType entityType, String attributeKey) {
    return segmentRepository.findByTenantIdAndEntityType(tenantId, entityType).stream()
            .filter(segment -> referencesAttributeKey(segment.getRule(), attributeKey))
            .map(this::toResponse)
            .toList();
}

private boolean referencesAttributeKey(SegmentRule rule, String attributeKey) {
    if (rule == null) return false;
    if (rule.getConditions() != null) {
        return rule.getConditions().stream().anyMatch(child -> referencesAttributeKey(child, attributeKey));
    }
    return "ATTRIBUTE".equals(rule.getType()) && attributeKey.equals(rule.getKey());
}
```

Dùng lại đúng kiểu duyệt cây đệ quy như `collectTagIds` đã có — không cần query JSONB native mới,
vì số lượng segment/tenant nhỏ (không phải bài toán cần tối ưu SQL).

```java
// controller/SegmentController.java — thêm
@GetMapping("/attribute-references")
public ResponseEntity<List<SegmentResponse>> findSegmentsReferencingAttribute(
        @RequestHeader("X-Tenant-Id") String tenantId,
        @RequestParam SegmentEntityType entityType, @RequestParam String attributeKey) {
    return ResponseEntity.ok(segmentService.findSegmentsReferencingAttribute(tenantId, entityType, attributeKey));
}
```

Đặt route **trước** `@GetMapping("/{id}")` về mặt khai báo không quan trọng với Spring (match theo
path cụ thể hơn `/attribute-references` không trùng pattern `/{id}` vì có thêm segment path) —
nhưng cần đặt là `GET /api/v1/segments/attribute-references` (không lồng dưới `/{id}`) để không bị
Spring hiểu `attribute-references` là 1 `{id}` khi gọi `GET /segments/{id}`. Đã đúng vì đây là
sibling route, không phải sub-path của `/{id}`.

### 3.2. Frontend

```ts
// services/segment.service.ts — thêm
async findReferencingAttribute(entityType: SegmentEntityType, attributeKey: string): Promise<SegmentResponse[]> {
  const response = await apiClient.get<SegmentResponse[]>(
    `/segments/attribute-references?entityType=${entityType}&attributeKey=${encodeURIComponent(attributeKey)}`
  );
  return response.data || [];
}
```

`attribute-definition-settings.tsx` — trước khi mở `Popconfirm`, gọi
`segmentService.findReferencingAttribute(entityType, record.key)`; nếu kết quả không rỗng, hiển thị
thêm trong `description` của `Popconfirm`: *"Đang được dùng trong N segment: X, Y — các segment đó
sẽ không còn khớp đúng ý ban đầu sau khi ngừng dùng."* Không chặn hành động, chỉ hiển thị thông tin
(giữ đơn giản, đúng khuyến nghị ở review doc mục 3.2).

## 4. Phần C — So sánh khoảng cho `ATTRIBUTE`

### 4.1. Truyền `dataType` vào `SegmentQueryBuilder`

`SegmentService` đã có sẵn `TaxonomyServiceClient` — thêm 1 bước resolve giống `resolveTagConditions`:

```java
// service/SegmentService.java
private Map<String, String> resolveAttributeDataTypes(String tenantId, SegmentEntityType entityType, SegmentRule rule) {
    Set<String> keys = new HashSet<>();
    collectAttributeKeys(rule, keys);
    if (keys.isEmpty()) return Map.of();
    return taxonomyServiceClient.listAttributeDefinitions(tenantId, entityType.name()).stream()
            .filter(def -> keys.contains(def.getKey()))
            .collect(Collectors.toMap(AttributeDefinitionResponse::getKey, AttributeDefinitionResponse::getDataType));
}

private void collectAttributeKeys(SegmentRule rule, Set<String> out) {
    if (rule == null) return;
    if (rule.getConditions() != null) {
        rule.getConditions().forEach(c -> collectAttributeKeys(c, out));
    } else if ("ATTRIBUTE".equals(rule.getType())) {
        out.add(rule.getKey());
    }
}
```

Gọi `resolveAttributeDataTypes` song song với `resolveTagConditions` trong `evaluateRule`/`countRule`,
truyền map này thêm vào `SegmentQueryBuilder.build(...)`.

*Lưu ý*: `contact-service.TaxonomyServiceClient` hiện có `listAttributeDefinitions(tenantId, entityType)`
trả `List<AttributeDefinitionResponse>` (dto nội bộ contact-service, xem
`contact-service/dto/response/AttributeDefinitionResponse.java`) — dùng lại nguyên, không cần thêm
endpoint mới ở `taxonomy-service`.

### 4.2. `SegmentQueryBuilder.buildAttributeLeaf` — thêm nhánh `GREATER_THAN`/`LESS_THAN`

```java
private static final Set<String> ATTRIBUTE_COMPARATORS = Set.of(
        "EQUALS", "NOT_EQUALS", "IS_SET", "IS_NOT_SET", "CONTAINS", "GREATER_THAN", "LESS_THAN");

private static SqlFragment buildAttributeLeaf(SegmentRule rule, ObjectMapper om, Map<String, String> dataTypes) {
    ...
    if (rule.getComparator().equals("GREATER_THAN") || rule.getComparator().equals("LESS_THAN")) {
        String dataType = dataTypes.get(rule.getKey());
        String op = rule.getComparator().equals("GREATER_THAN") ? ">" : "<";
        return switch (dataType == null ? "" : dataType) {
            case "NUMBER" -> new SqlFragment(
                    "(custom_attributes->>'" + rule.getKey() + "')::numeric " + op + " ?",
                    List.of(rule.getValue()));
            case "DATE" -> new SqlFragment(
                    "(custom_attributes->>'" + rule.getKey() + "')::date " + op + " ?",
                    List.of(resolveRelativeOrLiteralDateAsDate(String.valueOf(rule.getValue()))));
            default -> throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "GREATER_THAN/LESS_THAN chỉ áp dụng cho attribute kiểu NUMBER hoặc DATE, key='" + rule.getKey() + "'");
        };
    }
    ...
}
```

Điểm cần cẩn thận (an toàn SQL injection): `rule.getKey()` ở đây **không tham số hoá** trực tiếp
qua `?` như các nhánh khác — vì nó nằm trong biểu thức `->>'...'`, không phải literal JSON qua
`ObjectMapper` như nhánh `EQUALS`. Bắt buộc phải validate `key` chỉ chứa ký tự an toàn trước khi
nội suy vào SQL. May mắn là `key` đã bị chặn từ lúc tạo bởi regex `^[a-z0-9_]+$` (frontend) — nhưng
**không được tin tưởng validate phía FE**, phải validate lại ở đây (whitelist ký tự) trước khi nội
suy `key` vào chuỗi SQL, ném `400` nếu key chứa ký tự lạ. Đây là điểm bảo mật quan trọng nhất của
Phần C, cần review kỹ khi code, không được bỏ qua.

Hàm `resolveRelativeOrLiteralDate` hiện trả `LocalDateTime` và là `private` — cần thêm 1 biến thể
trả `LocalDate` (cột SQL cast `::date`) hoặc đổi cách cast sang `::timestamp` cho đồng nhất, tái sử
dụng luôn hàm ngày tương đối đã có (`NOW-30d`) để attribute kiểu DATE cũng hỗ trợ được giá trị ngày
tương đối giống FIELD — nhất quán trải nghiệm.

### 4.3. Frontend

`segment-field-registry.ts` (`ATTRIBUTE_COMPARATORS`) hiện là danh sách cố định dùng chung cho mọi
attribute. Cần đổi `rule-condition-editor.tsx` để **danh sách comparator phụ thuộc `attributeDef.dataType`**:

```tsx
const comparatorOptions = attributeDef.dataType === "NUMBER" || attributeDef.dataType === "DATE"
  ? [...ATTRIBUTE_COMPARATORS, { value: "GREATER_THAN", label: "..." }, { value: "LESS_THAN", label: "..." }]
  : ATTRIBUTE_COMPARATORS;
```

(vị trí chính xác: dòng ~93-98 của `rule-condition-editor.tsx`, `options={ATTRIBUTE_COMPARATORS}` →
đổi thành `options={comparatorOptions}`).

## 5. Phần D — Soft limit số lượng attribute/tenant

```properties
# taxonomy-service/application.properties
taxonomy.attribute-definition.max-per-entity=100
```

```java
// service/AttributeDefinitionService.java
@Value("${taxonomy.attribute-definition.max-per-entity:100}")
private int maxAttributesPerEntity;

@Transactional
public AttributeDefinitionResponse createAttributeDefinition(String tenantId, CreateAttributeDefinitionRequest request) {
    long activeCount = attributeDefinitionRepository
            .countByTenantIdAndEntityTypeAndArchivedAtIsNull(tenantId, request.getEntityType());
    if (activeCount >= maxAttributesPerEntity) {
        throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                "Đã đạt giới hạn " + maxAttributesPerEntity + " attribute cho " + request.getEntityType());
    }
    ...
}
```

Thêm `countByTenantIdAndEntityTypeAndArchivedAtIsNull` vào `AttributeDefinitionRepository`. Không
cần đổi frontend ngoài việc hiển thị đúng message lỗi trả về (toast đã có sẵn cơ chế bắt lỗi
chung).

## 6. Danh sách file

**`taxonomy-service`**
- `model/AttributeDefinition.java` — thêm `archivedAt`
- `repository/AttributeDefinitionRepository.java` — thêm `findByTenantIdAndEntityTypeAndArchivedAtIsNull`,
  `countByTenantIdAndEntityTypeAndArchivedAtIsNull`
- `service/AttributeDefinitionService.java` — sửa `deleteAttributeDefinition` (archive), sửa
  `listAttributeDefinitions` (lọc active), thêm check soft limit trong `createAttributeDefinition`
- `dto/response/AttributeDefinitionResponse.java` — thêm `archivedAt`
- `mapper/TaxonomyMapper.java` — không đổi (MapStruct tự map field cùng tên)
- `application.properties` — thêm `taxonomy.attribute-definition.max-per-entity`

**`contact-service`**
- `service/SegmentService.java` — thêm `findSegmentsReferencingAttribute`,
  `resolveAttributeDataTypes` + gọi trong `evaluateRule`/`countRule`
- `controller/SegmentController.java` — thêm `GET /attribute-references`
- `service/SegmentQueryBuilder.java` — sửa `buildAttributeLeaf` (nhận thêm `Map<String,String> dataTypes`,
  thêm nhánh GREATER_THAN/LESS_THAN + validate key an toàn), thêm `GREATER_THAN`/`LESS_THAN` vào
  `ATTRIBUTE_COMPARATORS`

**`frontend/web`**
- `services/attribute-definition.service.ts` — thêm `archivedAt?: string | null`
- `services/segment.service.ts` — thêm `findReferencingAttribute`
- `features/dashboard/settings/components/data/attribute-definition-settings.tsx` — đổi text
  Popconfirm + gọi `findReferencingAttribute` trước khi xoá
- `features/dashboard/contacts/segment-field-registry.ts` — không đổi cấu trúc, chỉ dùng lại
  `ATTRIBUTE_COMPARATORS` đã mở rộng
- `features/dashboard/contacts/components/segment-rule-builder/rule-condition-editor.tsx` — đổi
  danh sách comparator theo `dataType`

## 7. Kiểm thử

1. Archive 1 attribute → `GET /attribute-definitions` không còn trả về nó, nhưng
   `GET /api/v1/contacts/{id}` vẫn trả nguyên giá trị cũ trong `customAttributes`.
2. Archive xong, tạo lại attribute cùng `key` → `400` (unique constraint vẫn chặn, đúng chủ đích).
3. Archive 1 attribute đang được 2 segment dùng → gọi `findSegmentsReferencingAttribute` trả đúng 2
   segment; archive 1 attribute không ai dùng → trả rỗng.
4. Segment `ATTRIBUTE GREATER_THAN` trên key kiểu NUMBER → lọc đúng; trên key kiểu STRING → `400`.
5. Segment `ATTRIBUTE GREATER_THAN` trên key kiểu DATE với giá trị `NOW-30d` → lọc đúng như FIELD.
6. Thử key có ký tự lạ lọt qua (giả lập bỏ qua validate FE, gọi thẳng API) với `GREATER_THAN` →
   backend phải trả `400`, không được nội suy thẳng vào SQL (test bảo mật quan trọng nhất của đợt
   này).
7. Tạo attribute thứ 101 (vượt soft limit mặc định) → `400` đúng message.
8. Cross-tenant: `GET /segments/attribute-references` với `X-Tenant-Id` khác → không trả segment
   của tenant khác.

## 8. Thứ tự thực hiện đề xuất

1. **Phần A** trước (archive) — vì đây là thay đổi hành vi API có rủi ro dữ liệu cao nhất, và Phần
   B phụ thuộc vào việc đổi text/flow xoá đã có ở Phần A.
2. **Phần D** (soft limit) — độc lập, nhỏ, làm xen kẽ lúc nào cũng được, không phụ thuộc phần khác.
3. **Phần B** (cảnh báo segment tham chiếu) — sau Phần A vì cùng chạm vào flow xoá ở
   `attribute-definition-settings.tsx`.
4. **Phần C** (so sánh khoảng) cuối cùng — phức tạp nhất (đụng cả `SegmentQueryBuilder`, cả FE rule
   editor, cả vấn đề bảo mật nội suy key), nên làm khi 3 phần trên đã ổn định.
