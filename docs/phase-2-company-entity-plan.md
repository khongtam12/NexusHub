# Giai đoạn 2 — Company là entity riêng (F3)

> Kế hoạch chi tiết cho **Giai đoạn 2** trong
> [`contact-service-upgrade-master-plan.md`](./contact-service-upgrade-master-plan.md), nối tiếp
> [`phase-1-attribute-tag-integration-plan.md`](./phase-1-attribute-tag-integration-plan.md) (đã
> triển khai, verify xong: custom attribute value + tag đã hoạt động cho Contact). Mục tiêu: tách
> `Contact.company` (string tự do) thành entity `Company` thật trong `contact-service`, tái dùng
> nguyên vẹn cơ chế attribute value (F2) và tag (F4) đã xây cho Contact. Backend only.

## 0. Đã đọc trước khi lập kế hoạch

- `Contact.java` hiện có `private String company;` — chỉ là text tự do, không có entity, không
  filter/group được thật sự (2 contact "Cty ABC" và "cty abc" là 2 chuỗi khác nhau).
- `taxonomy-service` (F1) đã có `EntityType.COMPANY` sẵn trong enum từ Giai đoạn 0 — **không cần sửa
  gì ở `taxonomy-service`** cho giai đoạn này. Tag và Attribute Definition vốn đã polymorphic theo
  `entityType`, Company chỉ là 1 giá trị enum nữa được dùng tới lần đầu.
- Khác với Tag/Attribute Definition (phải tách sang service riêng vì cần dùng chung cho nhiều
  domain), **Company không tách service riêng** — nó thuộc thẳng về domain CRM/contact, và Segment
  engine (F5, giai đoạn sau) sẽ cần join Company↔Contact liên tục trong cùng 1 transaction/query,
  tách ra sẽ phải cross-service join mỗi lần — đúng ranh giới đã chốt ở mục 2 của master plan.
- `ContactChannel`/`ContactNote` hiện dùng `@ManyToOne(fetch = FetchType.LAZY) @JoinColumn(...)` để
  tham chiếu `Contact` — Company sẽ theo đúng pattern quan hệ JPA này (khác với Tag/Attribute,
  Company **ở chung 1 database** với Contact nên dùng quan hệ JPA thật được, không cần Feign).
- `ContactService.updateContactAttributes` (F2, Giai đoạn 1) hiện có 2 private method
  `matchesDataType`/`isValidIsoDate` + vòng lặp validate — logic này **sẽ dùng lại y hệt cho
  Company**, nên giai đoạn này tách thành 1 component dùng chung (`AttributeValueService`) thay vì
  copy-paste sang `CompanyService`.
- Route gateway hiện chỉ có `/api/v1/contacts/**` — Company là **path gốc mới**
  (`/api/v1/companies/**`), **cần thêm route mới** ở `api-gateway` (khác F2/F4 vốn nằm gọn trong
  wildcard có sẵn).

## 1. Phạm vi

**Trong phạm vi:**
1. Entity `Company` mới trong `contact-service` (cùng DB `contact-service`, không phải service mới).
2. `Contact.company` (String) → thay bằng quan hệ `@ManyToOne` tới `Company` (`companyId`).
3. CRUD Company + attribute value (F2) + tag (F4) cho Company — tái dùng gần như nguyên vẹn hạ tầng
   đã xây cho Contact.
4. Endpoint gán/gỡ company cho 1 contact (`PUT /api/v1/contacts/{id}/company`).
5. Route mới ở `api-gateway` cho `/api/v1/companies/**`.
6. Mở rộng consumer `AttributeDefinitionDeletedEventListener` xử lý thêm `entityType = COMPANY`
   (hiện tại đang bỏ qua, chỉ xử lý `CONTACT`).
7. Tối ưu N+1 khi list/batch-fetch contact kèm company (JOIN FETCH) — vì mọi `ContactResponse` giờ
   sẽ luôn kèm `companyId`/`companyName`.

**Ngoài phạm vi (để giai đoạn sau hoặc không cần thiết):**
- Auto-match contact vào company theo domain email (vd `@acme.com` → công ty Acme) — tính năng tách
  biệt, không phải yêu cầu của việc "có entity Company", để sau nếu thấy cần.
- `contactCount` (số người thuộc company) trong `CompanyResponse` — cần thêm 1 query COUNT, chưa có
  use case cụ thể yêu cầu ngay, để sau.
- Ràng buộc unique tên Company theo tenant — cân nhắc sau khi có dữ liệu thật, ép sớm có thể chặn
  case hợp lệ (2 công ty trùng tên).
- Data migration tự động chuyển `Contact.company` (string cũ) thành `Company` record thật + link —
  dữ liệu hiện tại chỉ là dữ liệu test/dev, không migrate tự động; cột string cũ để mồ côi trong DB
  (Hibernate `ddl-auto=update` không tự xoá cột khi bỏ field khỏi entity — vô hại, có thể `DROP
  COLUMN` thủ công sau nếu muốn dọn, không bắt buộc).
- Company segment/company-level filter — đó là F5.

## 2. Domain model

### 2.1. `Company` (entity mới)

```java
// model/Company.java
@Getter @Setter @Builder @AllArgsConstructor @NoArgsConstructor
@Entity
@Table(name = "companies", indexes = {
        @Index(name = "idx_company_tenant_name", columnList = "tenant_id, name")
})
public class Company {
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private String id;

    @Column(name = "tenant_id", nullable = false)
    private String tenantId;

    @Column(nullable = false)
    private String name;

    private String website;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "custom_attributes", columnDefinition = "jsonb")
    @Builder.Default
    private Map<String, Object> customAttributes = new HashMap<>();

    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;

    @PrePersist
    protected void onCreate() {
        this.createdAt = LocalDateTime.now();
        this.updatedAt = LocalDateTime.now();
    }

    @PreUpdate
    protected void onUpdate() {
        this.updatedAt = LocalDateTime.now();
    }
}
```

Chỉ giữ 2 field cấu trúc thật sự cần thiết (`name` bắt buộc, `website` tuỳ chọn — cùng vai trò với
`email` bên Contact, có thể dùng cho domain-matching sau này). **Plan, Industry, Size, Monthly
spend** (thấy trong ảnh Intercom bạn cung cấp lúc phân tích tính năng) **không** làm cột cứng — đi
qua đúng cơ chế custom attribute (F2) đang có, `entityType = COMPANY`. Muốn có sẵn các field này chỉ
cần tạo `AttributeDefinition` tương ứng qua `taxonomy-service` (thao tác dữ liệu, không phải code).

### 2.2. `Contact` — thay `company` (String) bằng quan hệ tới `Company`

```java
// model/Contact.java — XOÁ field cũ
- private String company;

// THÊM
import org.hibernate.annotations.OnDelete;
import org.hibernate.annotations.OnDeleteAction;

@ManyToOne(fetch = FetchType.LAZY)
@JoinColumn(name = "company_id")
@OnDelete(action = OnDeleteAction.SET_NULL)
private Company company;
```

`@OnDelete(action = OnDeleteAction.SET_NULL)` dịch thành constraint `ON DELETE SET NULL` ngay ở tầng
DB (Postgres tự gỡ liên kết khi Company bị xoá) — **không cần** code ứng dụng tự `UPDATE` các contact
liên quan trước khi xoá Company, và đúng cả khi ai đó xoá bằng SQL thủ công ngoài JPA.

## 3. `AttributeValueService` — tách dùng chung giữa Contact và Company

```java
// service/AttributeValueService.java
@Component
@RequiredArgsConstructor
public class AttributeValueService {
    private final TaxonomyServiceClient taxonomyServiceClient;

    /** Merge incoming vao current (mutate truc tiep), throw 400 neu co loi validate. */
    public void applyUpdates(String tenantId, String entityType,
            Map<String, Object> current, Map<String, Object> incoming) {
        List<AttributeDefinitionResponse> definitions =
                taxonomyServiceClient.listAttributeDefinitions(tenantId, entityType);
        Map<String, AttributeDefinitionResponse> byKey = definitions.stream()
                .collect(Collectors.toMap(AttributeDefinitionResponse::getKey, d -> d));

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
}
```

`ContactService.updateContactAttributes` (viết ở Giai đoạn 1) rút gọn lại, giao việc validate cho
component này:

```java
@Transactional
public ContactResponse updateContactAttributes(String id, String tenantId, Map<String, Object> incoming) {
    Contact contact = contactRepository.findByTenantIdAndId(tenantId, id);
    if (contact == null) return null;
    if (incoming == null || incoming.isEmpty()) return contactMapper.toContactResponse(contact);

    Map<String, Object> current = contact.getCustomAttributes();
    if (current == null) {
        current = new HashMap<>();
        contact.setCustomAttributes(current);
    }
    attributeValueService.applyUpdates(tenantId, "CONTACT", current, incoming);
    return contactMapper.toContactResponse(contactRepository.save(contact));
}
```

Xoá 2 private method `matchesDataType`/`isValidIsoDate` khỏi `ContactService` (đã chuyển sang
`AttributeValueService`).

**Vì sao tách riêng chỉ phần validate, không tách luôn phần gán/gỡ tag**: logic tag
(`findByTenantIdAndId` rồi gọi `taxonomyServiceClient`) chỉ 3-4 dòng và đã gắn chặt với repository
riêng của từng entity (`ContactRepository` vs `CompanyRepository`) — tách thành abstraction chung sẽ
cần generic hoá kiểu entity, phức tạp hơn lợi ích thu được. Giữ lặp lại có chủ đích ở đây, chỉ tách
phần thật sự dài và giống hệt nhau (validate attribute).

## 4. `CompanyService` + `CompanyController` — CRUD, attribute, tag

### 4.1. Repository

```java
// repository/CompanyRepository.java
public interface CompanyRepository extends JpaRepository<Company, String> {
    Company findByTenantIdAndId(String tenantId, String id);

    @Query("SELECT c FROM Company c WHERE c.tenantId = :tenantId "
            + "AND (:q IS NULL OR LOWER(c.name) LIKE LOWER(CONCAT('%', CAST(:q AS string), '%')))")
    Page<Company> search(@Param("tenantId") String tenantId, @Param("q") String q, Pageable pageable);

    @Modifying
    @Query(value = "UPDATE companies SET custom_attributes = custom_attributes - :key "
            + "WHERE tenant_id = :tenantId AND jsonb_exists(custom_attributes, :key)", nativeQuery = true)
    int removeCustomAttributeKey(@Param("tenantId") String tenantId, @Param("key") String key);
}
```

### 4.2. DTO

```java
// dto/request/CreateCompanyRequest.java { String name; String website; }
// dto/request/UpdateCompanyRequest.java { String name; String website; }
// dto/response/CompanyResponse.java
@Data @Builder @NoArgsConstructor @AllArgsConstructor
public class CompanyResponse {
    private String id;
    private String tenantId;
    private String name;
    private String website;
    private Map<String, Object> customAttributes;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}
```

### 4.3. Service

```java
// service/CompanyService.java
@Service
public class CompanyService {
    private final CompanyRepository companyRepository;
    private final CompanyMapper companyMapper;
    private final TaxonomyServiceClient taxonomyServiceClient;
    private final AttributeValueService attributeValueService;

    // constructor tiem 4 dependency tren

    @Transactional
    public CompanyResponse createCompany(String tenantId, CreateCompanyRequest request) {
        Company company = Company.builder()
                .tenantId(tenantId).name(request.getName()).website(request.getWebsite()).build();
        return companyMapper.toCompanyResponse(companyRepository.save(company));
    }

    @Transactional(readOnly = true)
    public Page<CompanyResponse> searchCompanies(String tenantId, String q, Pageable pageable) {
        return companyRepository.search(tenantId, q, pageable).map(companyMapper::toCompanyResponse);
    }

    @Transactional(readOnly = true)
    public CompanyResponse getCompanyById(String tenantId, String id) {
        Company company = companyRepository.findByTenantIdAndId(tenantId, id);
        return company == null ? null : companyMapper.toCompanyResponse(company);
    }

    @Transactional
    public CompanyResponse updateCompany(String tenantId, String id, UpdateCompanyRequest request) {
        Company company = companyRepository.findByTenantIdAndId(tenantId, id);
        if (company == null) return null;
        if (request.getName() != null) company.setName(request.getName());
        if (request.getWebsite() != null) company.setWebsite(request.getWebsite());
        return companyMapper.toCompanyResponse(companyRepository.save(company));
    }

    @Transactional
    public boolean deleteCompany(String tenantId, String id) {
        Company company = companyRepository.findByTenantIdAndId(tenantId, id);
        if (company == null) return false;
        companyRepository.delete(company); // ON DELETE SET NULL tu go lien ket o contacts
        return true;
    }

    @Transactional
    public CompanyResponse updateCompanyAttributes(String tenantId, String id, Map<String, Object> incoming) {
        Company company = companyRepository.findByTenantIdAndId(tenantId, id);
        if (company == null) return null;
        if (incoming == null || incoming.isEmpty()) return companyMapper.toCompanyResponse(company);

        Map<String, Object> current = company.getCustomAttributes();
        if (current == null) {
            current = new HashMap<>();
            company.setCustomAttributes(current);
        }
        attributeValueService.applyUpdates(tenantId, "COMPANY", current, incoming);
        return companyMapper.toCompanyResponse(companyRepository.save(company));
    }

    @Transactional
    public TagResponse assignTag(String companyId, String tenantId, String tagId, String createdBy) {
        Company company = companyRepository.findByTenantIdAndId(tenantId, companyId);
        if (company == null) return null;
        AssignTagRequest request = AssignTagRequest.builder()
                .entityType("COMPANY").entityId(companyId).createdBy(createdBy).build();
        return taxonomyServiceClient.assignTag(tagId, tenantId, request);
    }

    @Transactional
    public boolean unassignTag(String companyId, String tenantId, String tagId) {
        Company company = companyRepository.findByTenantIdAndId(tenantId, companyId);
        if (company == null) return false;
        taxonomyServiceClient.unassignTag(tagId, companyId, tenantId, "COMPANY");
        return true;
    }

    @Transactional(readOnly = true)
    public List<TagResponse> listTags(String companyId, String tenantId) {
        Company company = companyRepository.findByTenantIdAndId(tenantId, companyId);
        if (company == null) return null;
        return taxonomyServiceClient.listTagsForEntity(tenantId, "COMPANY", companyId);
    }
}
```

Toàn bộ phần tag ở đây **không cần thêm method mới nào ở `TaxonomyServiceClient`** — 3 method
`assignTag`/`unassignTag`/`listTagsForEntity` viết ở Giai đoạn 1 vốn đã nhận `entityType` làm tham
số, generic sẵn cho Company mà không cần đổi chữ ký. Đây là bằng chứng cụ thể cho việc thiết kế
polymorphic ở Giai đoạn 0 (F1) đã đúng hướng.

### 4.4. Controller

```java
// controller/CompanyController.java
@RestController
@RequestMapping("/api/v1/companies")
public class CompanyController {
    private final CompanyService companyService;
    // constructor

    @PostMapping
    public ResponseEntity<CompanyResponse> createCompany(@RequestHeader("X-Tenant-Id") String tenantId,
            @RequestBody CreateCompanyRequest request) {
        return ResponseEntity.ok(companyService.createCompany(tenantId, request));
    }

    @GetMapping
    public ResponseEntity<Page<CompanyResponse>> listCompanies(@RequestHeader("X-Tenant-Id") String tenantId,
            @RequestParam(required = false) String q,
            @PageableDefault(size = 20, sort = "createdAt", direction = Sort.Direction.DESC) Pageable pageable) {
        return ResponseEntity.ok(companyService.searchCompanies(tenantId, q, pageable));
    }

    @GetMapping("/{id}")
    public ResponseEntity<CompanyResponse> getCompanyById(@PathVariable String id,
            @RequestHeader("X-Tenant-Id") String tenantId) {
        CompanyResponse company = companyService.getCompanyById(tenantId, id);
        return company == null ? ResponseEntity.notFound().build() : ResponseEntity.ok(company);
    }

    @PatchMapping("/{id}")
    public ResponseEntity<CompanyResponse> updateCompany(@PathVariable String id,
            @RequestHeader("X-Tenant-Id") String tenantId, @RequestBody UpdateCompanyRequest request) {
        CompanyResponse updated = companyService.updateCompany(tenantId, id, request);
        return updated == null ? ResponseEntity.notFound().build() : ResponseEntity.ok(updated);
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> deleteCompany(@PathVariable String id,
            @RequestHeader("X-Tenant-Id") String tenantId) {
        boolean deleted = companyService.deleteCompany(tenantId, id);
        return deleted ? ResponseEntity.noContent().build() : ResponseEntity.notFound().build();
    }

    @PatchMapping("/{id}/attributes")
    public ResponseEntity<CompanyResponse> updateCompanyAttributes(@PathVariable String id,
            @RequestHeader("X-Tenant-Id") String tenantId, @RequestBody Map<String, Object> attributes) {
        CompanyResponse updated = companyService.updateCompanyAttributes(tenantId, id, attributes);
        return updated == null ? ResponseEntity.notFound().build() : ResponseEntity.ok(updated);
    }

    @PostMapping("/{id}/tags/{tagId}")
    public ResponseEntity<TagResponse> assignTag(@PathVariable String id, @PathVariable String tagId,
            @RequestHeader("X-Tenant-Id") String tenantId, @RequestParam(required = false) String createdBy) {
        TagResponse response = companyService.assignTag(id, tenantId, tagId, createdBy);
        return response == null ? ResponseEntity.notFound().build() : ResponseEntity.ok(response);
    }

    @DeleteMapping("/{id}/tags/{tagId}")
    public ResponseEntity<Void> unassignTag(@PathVariable String id, @PathVariable String tagId,
            @RequestHeader("X-Tenant-Id") String tenantId) {
        boolean removed = companyService.unassignTag(id, tenantId, tagId);
        return removed ? ResponseEntity.noContent().build() : ResponseEntity.notFound().build();
    }

    @GetMapping("/{id}/tags")
    public ResponseEntity<List<TagResponse>> listTags(@PathVariable String id,
            @RequestHeader("X-Tenant-Id") String tenantId) {
        List<TagResponse> tags = companyService.listTags(id, tenantId);
        return tags == null ? ResponseEntity.notFound().build() : ResponseEntity.ok(tags);
    }
}
```

`CompanyController` dùng **`@RequestHeader("X-Tenant-Id")` cho mọi endpoint**, kể cả list — không
lặp lại kiểu không nhất quán hiện có ở `ContactController.listContacts` (đang dùng
`@RequestParam String tenantId` khác các endpoint còn lại). Đây là code mới, không có lý do giữ theo
sự không nhất quán cũ.

## 5. Gán/gỡ Company cho 1 Contact

```java
// dto/request/LinkCompanyRequest.java
@Getter @Setter @Builder @NoArgsConstructor @AllArgsConstructor
public class LinkCompanyRequest {
    private String companyId; // null = go lien ket
}
```

```java
// service/ContactService.java — them
@Transactional
public ContactResponse linkCompany(String contactId, String tenantId, String companyId) {
    Contact contact = contactRepository.findByTenantIdAndId(tenantId, contactId);
    if (contact == null) return null;

    if (companyId == null) {
        contact.setCompany(null);
    } else {
        Company company = companyRepository.findByTenantIdAndId(tenantId, companyId);
        if (company == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Company not found or belongs to another tenant: " + companyId);
        }
        contact.setCompany(company);
    }
    return contactMapper.toContactResponse(contactRepository.save(contact));
}
```

`ContactService` cần tiêm thêm `CompanyRepository` (dependency mới, không tạo vòng lặp — `Company`
không phụ thuộc ngược lại `Contact`). Kiểm tra `company` thuộc đúng `tenantId` **bắt buộc** — nếu
không, 1 tenant có thể gán contact của mình vào company thuộc tenant khác chỉ bằng cách đoán UUID.

```java
// controller/ContactController.java — them
@PutMapping("/{id}/company")
public ResponseEntity<ContactResponse> linkCompany(@PathVariable String id,
        @RequestHeader("X-Tenant-Id") String tenantId, @RequestBody LinkCompanyRequest request) {
    ContactResponse updated = contactService.linkCompany(id, tenantId, request.getCompanyId());
    return updated == null ? ResponseEntity.notFound().build() : ResponseEntity.ok(updated);
}
```

`UpdateContactRequest.company` (String, dùng ở `PATCH /api/v1/contacts/{id}` cũ) **bị xoá** — gán
company giờ đi qua endpoint riêng `PUT .../company`, đúng tinh thần đã lập ở Giai đoạn 1 cho tag
(quan hệ dùng endpoint riêng, không nhét vào update chung). `ContactService.updateContact` bỏ dòng
`if (request.getCompany() != null) contact.setCompany(request.getCompany());`.

## 6. `ContactResponse`/`ContactMapper` — phản ánh quan hệ mới

```java
// dto/response/ContactResponse.java — XOA field "company" (String cu), THEM:
private String companyId;
private String companyName;
```

```java
// mapper/ContactMapper.java
@Mapper(componentModel = "spring")
public interface ContactMapper {
    @Mapping(target = "companyId", source = "company.id")
    @Mapping(target = "companyName", source = "company.name")
    ContactResponse toContactResponse(Contact contact);

    ContactChannelResponse toContactChannelResponse(ContactChannel contactChannel);
    ContactNoteResponse toContactNoteResponse(ContactNote contactNote);
}
```

MapStruct tự sinh null-check cho `contact.getCompany()` trước khi đọc `.getId()`/`.getName()` — không
cần code tay xử lý null.

### 6.1. Tránh N+1 khi list/batch contact kèm company

`company` khai LAZY (đúng convention `ContactChannel`/`ContactNote` đã có) — nhưng 2 đường đọc
nhiều-contact-cùng-lúc cần JOIN FETCH để không phát sinh 1 query/contact:

```java
// repository/ContactRepository.java — sua 2 method

// search: them "LEFT JOIN FETCH c.company" ngay sau FROM
@Query("SELECT c FROM Contact c LEFT JOIN FETCH c.company WHERE c.tenantId = :tenantId "
        + "AND (:status IS NULL OR c.status = :status) "
        + "AND (:type IS NULL OR c.type = :type) "
        + "AND (:q IS NULL "
        + "     OR LOWER(c.name) LIKE LOWER(CONCAT('%', CAST(:q AS string), '%')) "
        + "     OR LOWER(c.email) LIKE LOWER(CONCAT('%', CAST(:q AS string), '%')) "
        + "     OR c.phone LIKE CONCAT('%', CAST(:q AS string), '%'))")
Page<Contact> search(...);

// findByIdIn: doi tu derived query sang @Query de them JOIN FETCH
@Query("SELECT c FROM Contact c LEFT JOIN FETCH c.company WHERE c.id IN :ids")
List<Contact> findByIdIn(@Param("ids") List<String> ids);
```

`LEFT JOIN FETCH` trên quan hệ `@ManyToOne` (to-one) **an toàn với `Pageable`** — không có hiện
tượng nhân dòng như `@OneToMany`/`@ManyToMany` fetch join nên Hibernate không rơi vào cảnh phân
trang trong bộ nhớ. `findByTenantIdAndId` (lấy 1 contact) và `findFirstByTenantIdAndEmailAndIdNot`
(dùng nội bộ lúc identify/merge, không cần company) **giữ nguyên**, không cần JOIN FETCH — chỉ tốn
thêm tối đa 1 query/lần gọi, không đáng lo.

## 7. Consumer — mở rộng xử lý `entityType = COMPANY`

```java
// listener/AttributeDefinitionDeletedEventListener.java
@Slf4j
@Component
@RequiredArgsConstructor
public class AttributeDefinitionDeletedEventListener {
    private final ContactRepository contactRepository;
    private final CompanyRepository companyRepository; // moi

    @RabbitListener(queues = "taxonomy.attribute-definition.deleted")
    @Transactional
    public void handleAttributeDefinitionDeleted(AttributeDefinitionDeletedEvent event) {
        int updated = switch (event.getEntityType()) {
            case "CONTACT" -> contactRepository.removeCustomAttributeKey(event.getTenantId(), event.getAttributeKey());
            case "COMPANY" -> companyRepository.removeCustomAttributeKey(event.getTenantId(), event.getAttributeKey());
            default -> 0; // CONVERSATION hoac entityType khac - khong thuoc contact-service
        };
        log.info("Removed orphaned attribute key='{}' from {} {}(s), tenantId={}",
                event.getAttributeKey(), updated, event.getEntityType(), event.getTenantId());
    }
}
```

## 8. `api-gateway` — route mới cho `/api/v1/companies/**`

Company nằm trong `contact-service` nên trỏ **cùng base URL** đã có (`contact.service.base-url`),
chỉ thêm 1 route mới với predicate khác:

```properties
# application.properties — them route[13]
spring.cloud.gateway.routes[13].id=contact-service-companies
spring.cloud.gateway.routes[13].uri=${contact.service.base-url}
spring.cloud.gateway.routes[13].predicates[0]=Path=/api/v1/companies/**
```

```java
// AuthorizationFilter.java — them prefix
private static final java.util.List<String> TENANT_SCOPED_PATH_PREFIXES = java.util.List.of(
        "/api/v1/contacts", "/api/v1/conversations",
        "/api/v1/tags", "/api/v1/attribute-definitions",
        "/api/v1/companies"
);
```

## 9. Kiểm thử Giai đoạn 2

1. `contact-service` build sạch; Hibernate tạo bảng `companies` mới; cột `company_id` (FK, nullable,
   `ON DELETE SET NULL`) xuất hiện trên bảng `contacts`; cột `company` (string) cũ còn mồ côi, không
   gây lỗi.
2. `POST /api/v1/companies` tạo company → `200`; `GET /api/v1/companies?q=...` tìm ra đúng.
3. `PUT /api/v1/contacts/{id}/company` với `companyId` hợp lệ → `GET` lại contact thấy
   `companyId`/`companyName` đúng.
4. `PUT .../company` với `companyId: null` → gỡ liên kết, `companyId`/`companyName` về `null`.
5. `PUT .../company` với `companyId` thuộc tenant khác → `400`.
6. `PATCH /api/v1/companies/{id}/attributes` với `AttributeDefinition` tạo cho `entityType=COMPANY`
   → lưu đúng. Test thêm: tạo 1 `AttributeDefinition` cùng `key` nhưng `entityType=CONTACT` — xác
   nhận **không** dùng được cho Company (chứng minh cách ly theo entityType hoạt động đúng).
7. Xoá 1 `AttributeDefinition` (`entityType=COMPANY`) đã có giá trị trên 1 company → listener dọn
   đúng key khỏi `companies.custom_attributes` (không đụng `contacts`).
8. Gán/gỡ/list tag cho company qua `CompanyController` → hoạt động, không cần sửa
   `TaxonomyServiceClient`.
9. Xoá 1 Company đang có contact liên kết → `GET` lại contact đó, xác nhận `companyId` đã tự về
   `null` (verify `ON DELETE SET NULL` hoạt động ở tầng DB).
10. Qua `api-gateway`: `GET /api/v1/companies` thiếu `X-Tenant-Id` (có JWT hợp lệ) → `403`; đủ cả 2
    → route đúng sang `contact-service`, trả dữ liệu thật.
11. Cross-tenant: `GET /api/v1/companies/{id}` với `X-Tenant-Id` sai → `404`.
12. List contact (`GET /api/v1/contacts?tenantId=...`) với vài contact có company khác nhau — xác
    nhận không có N+1 (kiểm tra qua log SQL hoặc số lượng query, nếu bật `show-sql`).

## 10. Danh sách file sẽ tạo/sửa

**Mới**
- `model/Company.java`
- `repository/CompanyRepository.java`
- `dto/request/CreateCompanyRequest.java`
- `dto/request/UpdateCompanyRequest.java`
- `dto/request/LinkCompanyRequest.java`
- `dto/response/CompanyResponse.java`
- `mapper/CompanyMapper.java`
- `service/CompanyService.java`
- `service/AttributeValueService.java`
- `controller/CompanyController.java`

**Sửa**
- `model/Contact.java` — xoá field `company` (String), thêm quan hệ `@ManyToOne` tới `Company`
- `dto/response/ContactResponse.java` — xoá `company`, thêm `companyId`/`companyName`
- `dto/request/UpdateContactRequest.java` — xoá field `company`
- `mapper/ContactMapper.java` — thêm `@Mapping` cho `companyId`/`companyName`
- `repository/ContactRepository.java` — `search` và `findByIdIn` thêm `LEFT JOIN FETCH c.company`
- `service/ContactService.java` — tiêm `CompanyRepository` + `AttributeValueService`; bỏ 2 private
  method validate (chuyển sang `AttributeValueService`); thêm `linkCompany`; bỏ dòng set `company`
  trong `updateContact`
- `controller/ContactController.java` — thêm `PUT /{id}/company`
- `listener/AttributeDefinitionDeletedEventListener.java` — tiêm thêm `CompanyRepository`, xử lý
  `entityType = COMPANY`

**Hạ tầng (`api-gateway`)**
- `application.properties` — thêm route `[13]` cho `/api/v1/companies/**`
- `config/AuthorizationFilter.java` — thêm `/api/v1/companies` vào `TENANT_SCOPED_PATH_PREFIXES`

**Không đổi**: `taxonomy-service` (mọi thứ cần đã có sẵn từ Giai đoạn 0), Docker/DB init (Company
dùng chung DB `contact-service`, không cần DB mới).

## 11. Việc KHÔNG làm trong Giai đoạn 2

- Không tự động migrate `Contact.company` (string cũ) sang `Company` record thật.
- Không auto-match company theo domain email.
- Không thêm `contactCount` (số người thuộc company) vào `CompanyResponse`.
- Không ép unique tên Company theo tenant.
- Không đụng gì tới `taxonomy-service` — toàn bộ hạ tầng Tag/Attribute Definition polymorphic đã đủ
  dùng cho Company mà không cần sửa.
- Không làm Segment/filter theo Company (F5).
