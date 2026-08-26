# Giai đoạn 0 — Nền tảng dùng chung: `taxonomy-service` (F1)

> Kế hoạch chi tiết cho **Giai đoạn 0** trong
> [`contact-service-upgrade-master-plan.md`](./contact-service-upgrade-master-plan.md).
> Mục tiêu: dựng xong 1 service mới `taxonomy-service` sở hữu **Tag** và **Attribute Definition**
> (2 khái niệm generic, polymorphic theo `entityType`), đấu nối vào `api-gateway`, và chuẩn bị sẵn
> Feign client để `contact-service` gọi vào — nhưng **chưa** dùng client đó trong logic nghiệp vụ
> thật (đó là việc của Giai đoạn 1 — F2/F4). Backend only.

## 0. Đã đọc trước khi lập kế hoạch

- Mọi service trong `backend/` độc lập hoàn toàn: `pom.xml` riêng (`spring-boot-starter-parent`
  riêng, không có module cha), DB Postgres riêng (`docker/postgres/init/01-create-databases.sql`),
  port riêng trong `application.properties`. Port đã dùng: gateway 8080, identity 8081, workspace
  8082, membership 8083, channel 8084, notification 8085, conversation 8086, message-service (Go)
  8087, storage 8088, contact-service 8089. `ai-service` (Python/FastAPI, thấy `.venv` + `requirements.txt`)
  dùng cổng container `8090` trong `docker-compose.yml` — để tránh đụng độ khi chạy local không qua
  Docker, `taxonomy-service` lấy cổng **8091**.
- Gọi liên service dùng OpenFeign, ví dụ `conversation-service` gọi `contact-service` qua
  `ContactServiceClient` (`@FeignClient(name = "spring", url = "${contact.service.base-url}")`,
  `backend/conversation-service/.../client/ContactServiceClient.java`). Dependency:
  `spring-cloud-starter-openfeign` version `5.0.2` khai báo trực tiếp (không cần BOM), và
  `@EnableFeignClients` trên class `@SpringBootApplication`.
- Sự kiện async dùng RabbitMQ theo pattern đã có ở `contact-service`
  (`RabbitMQConfig` + `ContactMergedEventPublisher`): producer tự khai báo topology (queue + DLX +
  DLQ), publish qua `@TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)` để không
  bao giờ phát event cho 1 transaction đã rollback, và ép `AmqpAdmin.initialize()` lúc
  `ApplicationReadyEvent` vì Spring AMQP 4.x không tự declare topology khi service chỉ là producer
  thuần (không có `@RabbitListener`).
- `api-gateway` (`AuthorizationFilter.java`) đã có khái niệm **tenant-scoped path** — path trong
  `TENANT_SCOPED_PATH_PREFIXES` (hiện có `/api/v1/contacts`, `/api/v1/conversations`) bắt buộc phải
  có header `X-Tenant-Id`, và caller phải là thành viên thật của tenant đó (verify qua
  `membership-service`), nếu không sẽ bị chặn `403` ngay tại gateway trước khi tới service.
  Module-permission key được tự suy ra từ segment thứ 4 của path (`path.split("/")[3]`) nếu không
  có mapping tường minh trong `PATH_MODULE_MAP`.

## 1. Phạm vi

**Trong phạm vi:**
1. Service mới `taxonomy-service`: entity `TagDefinition`, `TagAssignment`, `AttributeDefinition`.
2. REST API cho 2 domain trên (CRUD tag + gán/gỡ tag; CRUD attribute definition).
3. Event `AttributeDefinitionDeletedEvent` qua RabbitMQ (hợp đồng để Giai đoạn 1 dùng khi xử lý
   attribute value mồ côi — bản thân việc xử lý mồ côi thuộc F2, không nằm ở đây).
4. Đấu route ở `api-gateway` + thêm vào `TENANT_SCOPED_PATH_PREFIXES`.
5. `contact-service`: thêm dependency Feign + 1 client gọi sang `taxonomy-service` (chỉ định nghĩa
   method, **chưa gọi ở đâu cả** — sẽ dùng thật ở F2/F4).
6. Đăng ký DB mới, service mới trong `docker-compose.yml` / `docker-compose.dev.yml`.

**Ngoài phạm vi (để Giai đoạn 1 trở đi):**
- Lưu attribute *value* thật cho từng Contact/Company (F2).
- Gọi `TaxonomyServiceClient` trong logic nghiệp vụ `ContactService` (F2/F4).
- Cache attribute definition ở phía `contact-service` (chỉ cần khi F2 thực sự đọc definition liên
  tục — nêu ở đây như 1 lưu ý thiết kế, làm khi tới F2).
- UI, phân quyền chi tiết theo role cho module `tags`/`attribute-definitions` trong
  `membership-service` (cần thêm entry cho 2 module key mới nếu muốn kiểm soát quyền UI — ghi chú
  ở mục 8, không triển khai trong giai đoạn này).

## 2. Domain model

### 2.1. Enum dùng chung

```java
// model/EntityType.java
public enum EntityType {
    CONTACT,
    COMPANY,
    CONVERSATION // dự phòng cho tương lai, chưa dùng ở giai đoạn nào hiện tại
}
```

```java
// model/AttributeDataType.java
public enum AttributeDataType {
    STRING,
    NUMBER,
    BOOLEAN,
    DATE
}
```

### 2.2. `TagDefinition`

```java
@Entity
@Table(name = "tag_definitions", indexes = {
        @Index(name = "idx_tagdef_tenant_entity", columnList = "tenant_id, entity_type")
}, uniqueConstraints = {
        @UniqueConstraint(name = "uk_tagdef_tenant_entity_name", columnNames = {"tenant_id", "entity_type", "name"})
})
public class TagDefinition {
    @Id @GeneratedValue(strategy = GenerationType.UUID)
    private String id;

    @Column(name = "tenant_id", nullable = false)
    private String tenantId;

    @Enumerated(EnumType.STRING)
    @Column(name = "entity_type", nullable = false)
    private EntityType entityType;

    @Column(nullable = false)
    private String name;

    private String color; // hex, tuỳ chọn cho UI, có thể null

    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}
```

### 2.3. `TagAssignment`

```java
@Entity
@Table(name = "tag_assignments", indexes = {
        @Index(name = "idx_tagassign_lookup", columnList = "tenant_id, entity_type, entity_id")
}, uniqueConstraints = {
        @UniqueConstraint(name = "uk_tagassign_unique", columnNames = {"tag_id", "entity_type", "entity_id"})
})
public class TagAssignment {
    @Id @GeneratedValue(strategy = GenerationType.UUID)
    private String id;

    @Column(name = "tenant_id", nullable = false)
    private String tenantId;

    @Column(name = "tag_id", nullable = false)
    private String tagId; // không dùng @ManyToOne — tránh load cả TagDefinition khi chỉ cần list assignment

    @Enumerated(EnumType.STRING)
    @Column(name = "entity_type", nullable = false)
    private EntityType entityType;

    @Column(name = "entity_id", nullable = false)
    private String entityId; // contactId, companyId... — service khác tự biết ID của mình

    private String createdBy; // userId, cho biết ai gán
    private LocalDateTime createdAt;
}
```

Ghi chú thiết kế: `TagAssignment` **không FK cứng sang bảng `contacts`** (khác DB, khác service) —
đây chính là điểm khác Tag so với thiết kế thông thường trong 1 service duy nhất. Toàn vẹn dữ liệu
(entity bị xoá bên `contact-service` nhưng còn tag assignment mồ côi ở `taxonomy-service`) được
chấp nhận như 1 đánh đổi đã biết trước — dọn dẹp định kỳ hoặc dọn khi đọc (nêu ở mục 8), **không**
giải quyết trong giai đoạn này vì `contact-service` chưa merge phần xoá cứng contact với sự kiện
thông báo ra ngoài.

### 2.4. `AttributeDefinition`

```java
@Entity
@Table(name = "attribute_definitions", indexes = {
        @Index(name = "idx_attrdef_tenant_entity", columnList = "tenant_id, entity_type")
}, uniqueConstraints = {
        @UniqueConstraint(name = "uk_attrdef_tenant_entity_key", columnNames = {"tenant_id", "entity_type", "attr_key"})
})
public class AttributeDefinition {
    @Id @GeneratedValue(strategy = GenerationType.UUID)
    private String id;

    @Column(name = "tenant_id", nullable = false)
    private String tenantId;

    @Enumerated(EnumType.STRING)
    @Column(name = "entity_type", nullable = false)
    private EntityType entityType;

    @Column(name = "attr_key", nullable = false)
    private String key; // machine name, vd "utm_source" — BẤT BIẾN sau khi tạo

    @Column(nullable = false)
    private String label; // tên hiển thị, được phép đổi

    @Enumerated(EnumType.STRING)
    @Column(name = "data_type", nullable = false)
    private AttributeDataType dataType; // BẤT BIẾN sau khi tạo — xem lý do ở mục 2.5

    @Column(columnDefinition = "TEXT")
    private String optionsJson; // chỉ dùng nếu sau này thêm ENUM type — để trống ở giai đoạn này

    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}
```

### 2.5. Quyết định: `key` và `dataType` bất biến sau khi tạo

Nếu cho phép đổi `dataType` (vd từ STRING sang NUMBER) sau khi `contact-service` đã lưu value theo
kiểu cũ, dữ liệu value hiện có sẽ sai kiểu ngay lập tức mà không ai biết. Thay vì xử lý migration dữ
liệu chéo service (phức tạp, dễ sai), quyết định: **muốn đổi kiểu dữ liệu → xoá attribute definition
cũ, tạo definition mới với `key` khác**. Endpoint update chỉ cho sửa `label` (đổi tên hiển thị, an
toàn tuyệt đối vì không ảnh hưởng dữ liệu đã lưu).

## 3. API

Quy ước: mọi endpoint đọc `tenantId` từ header `X-Tenant-Id` (nhất quán nội bộ trong
`taxonomy-service`, đúng tinh thần gateway đã validate sự tồn tại của header này cho path
tenant-scoped) — **trừ** các endpoint `internal/*` dành riêng cho service khác gọi qua Feign
(server-to-server, tenant đã được caller tự đảm bảo, giống cách `ContactServiceClient.fetchContactsByIds`
không nhận `tenantId`).

### 3.1. Tag

| Method | Path | Mô tả |
|---|---|---|
| `POST` | `/api/v1/tags` | Tạo tag definition. Body: `{entityType, name, color?}` |
| `GET` | `/api/v1/tags?entityType=CONTACT` | List tag definition theo tenant + entityType |
| `DELETE` | `/api/v1/tags/{id}` | Xoá tag definition (cascade xoá luôn `TagAssignment` liên quan — cùng DB, dùng transaction, không cần event) |
| `POST` | `/api/v1/tags/{id}/assignments` | Gán tag cho 1 entity. Body: `{entityType, entityId}` |
| `DELETE` | `/api/v1/tags/{id}/assignments/{entityId}` | Gỡ tag khỏi 1 entity |
| `GET` | `/api/v1/tags/assignments?entityType=CONTACT&entityId=xxx` | List tag đang gán cho 1 entity |
| `POST` | `/api/v1/tags/assignments/batch` | Internal — body `{entityType, entityIds: []}`, trả `Map<entityId, List<TagResponse>>`, dùng cho trang danh sách contact (tránh N+1 call) |

### 3.2. Attribute Definition

| Method | Path | Mô tả |
|---|---|---|
| `POST` | `/api/v1/attribute-definitions` | Tạo. Body: `{entityType, key, label, dataType}` |
| `GET` | `/api/v1/attribute-definitions?entityType=CONTACT` | List theo tenant + entityType |
| `PATCH` | `/api/v1/attribute-definitions/{id}` | Chỉ sửa `label` (xem 2.5) |
| `DELETE` | `/api/v1/attribute-definitions/{id}` | Xoá + publish `AttributeDefinitionDeletedEvent` sau commit |

Không có endpoint "get 1 tag/definition theo id" riêng ở phase này — chưa có use case cần, thêm khi
F2/F4 thực sự cần.

## 4. Sự kiện RabbitMQ: `AttributeDefinitionDeletedEvent`

Đúng pattern `ContactMergedEvent`/`ContactMergedEventPublisher`:

```java
// event/AttributeDefinitionDeletedEvent.java
@Data @Builder @NoArgsConstructor @AllArgsConstructor
public class AttributeDefinitionDeletedEvent {
    private String tenantId;
    private String entityType;   // "CONTACT" | "COMPANY" | ...
    private String attributeId;
    private String attributeKey; // để consumer xoá đúng key trong JSONB mà không cần tra cứu lại
}
```

```java
// config/RabbitMQConfig.java
public static final String ATTRIBUTE_DEFINITION_DELETED_QUEUE = "taxonomy.attribute-definition.deleted";
public static final String ATTRIBUTE_DEFINITION_DELETED_DLX = "taxonomy.attribute-definition.deleted.dlx";
public static final String ATTRIBUTE_DEFINITION_DELETED_DLQ = "taxonomy.attribute-definition.deleted.dlq";
// ... Queue/DirectExchange/Binding bean + declareTopologyEagerly(ApplicationReadyEvent) y hệt contact-service
```

```java
// event/AttributeDefinitionDeletedEventPublisher.java
@TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
public void onAttributeDefinitionDeleted(AttributeDefinitionDeletedEvent event) {
    rabbitTemplate.convertAndSend(RabbitMQConfig.ATTRIBUTE_DEFINITION_DELETED_QUEUE, event);
}
```

Ở giai đoạn này **không có consumer nào** lắng nghe queue này — `contact-service` sẽ đăng ký
`@RabbitListener` khi triển khai F2 (Giai đoạn 1), lúc đó mới thực sự cần xử lý dọn key mồ côi
trong JSONB. Khai báo topology ngay từ bây giờ để hợp đồng message (tên queue + shape payload) ổn
định trước, tránh đổi lại khi F2 code phần consumer.

## 5. `taxonomy-service` — cấu trúc project

```
backend/taxonomy-service/
├── Dockerfile                              # copy y hệt contact-service/Dockerfile, đổi EXPOSE 8091
├── pom.xml                                 # copy contact-service/pom.xml, KHÔNG cần mapstruct nếu map tay,
│                                            # giữ mapstruct cho nhất quán style toàn repo
├── src/main/java/iuh/fit/taxonomyservice/
│   ├── TaxonomyServiceApplication.java     # @SpringBootApplication (không cần @EnableFeignClients — service này không gọi ai)
│   ├── config/RabbitMQConfig.java
│   ├── model/
│   │   ├── EntityType.java
│   │   ├── AttributeDataType.java
│   │   ├── TagDefinition.java
│   │   ├── TagAssignment.java
│   │   └── AttributeDefinition.java
│   ├── repository/
│   │   ├── TagDefinitionRepository.java
│   │   ├── TagAssignmentRepository.java
│   │   └── AttributeDefinitionRepository.java
│   ├── dto/request/
│   │   ├── CreateTagRequest.java
│   │   ├── AssignTagRequest.java
│   │   ├── BatchTagAssignmentRequest.java
│   │   ├── CreateAttributeDefinitionRequest.java
│   │   └── UpdateAttributeDefinitionRequest.java
│   ├── dto/response/
│   │   ├── TagResponse.java
│   │   └── AttributeDefinitionResponse.java
│   ├── mapper/TaxonomyMapper.java          # MapStruct, giống ContactMapper
│   ├── service/
│   │   ├── TagService.java
│   │   └── AttributeDefinitionService.java
│   ├── controller/
│   │   ├── TagController.java
│   │   └── AttributeDefinitionController.java
│   └── event/
│       ├── AttributeDefinitionDeletedEvent.java
│       └── AttributeDefinitionDeletedEventPublisher.java
└── src/main/resources/application.properties
```

`application.properties`:

```properties
spring.application.name=taxonomy-service
server.port=8091

spring.datasource.url=${SPRING_DATASOURCE_URL:jdbc:postgresql://localhost:5432/taxonomy-service}
spring.datasource.username=${SPRING_DATASOURCE_USERNAME:postgres}
spring.datasource.password=${SPRING_DATASOURCE_PASSWORD:1234}
spring.datasource.driver-class-name=org.postgresql.Driver

spring.jpa.hibernate.ddl-auto=update
spring.jpa.properties.hibernate.dialect=org.hibernate.dialect.PostgreSQLDialect

spring.rabbitmq.host=${RABBITMQ_HOST:localhost}
spring.rabbitmq.port=${RABBITMQ_PORT:5672}
spring.rabbitmq.username=${RABBITMQ_USERNAME:guest}
spring.rabbitmq.password=${RABBITMQ_PASSWORD:guest}
```

`TagService.deleteTag` xoá `TagDefinition` + toàn bộ `TagAssignment` có `tagId` tương ứng trong
cùng 1 `@Transactional` (cùng DB, không cần event — khác hẳn `AttributeDefinition` vì attribute
value nằm ở DB khác).

## 6. `api-gateway` — đấu route

`application.properties`, thêm sau route thứ 11 (contact-service):

```properties
taxonomy.service.base-url=${TAXONOMY_SERVICE_BASE_URL:http://localhost:8091}

spring.cloud.gateway.routes[12].id=taxonomy-service
spring.cloud.gateway.routes[12].uri=${taxonomy.service.base-url}
spring.cloud.gateway.routes[12].predicates[0]=Path=/api/v1/tags/**, /api/v1/attribute-definitions/**
```

`AuthorizationFilter.java`, thêm 2 prefix vào `TENANT_SCOPED_PATH_PREFIXES` (bắt buộc có
`X-Tenant-Id` và phải là thành viên tenant, giống hệt `/api/v1/contacts`):

```java
private static final java.util.List<String> TENANT_SCOPED_PATH_PREFIXES = java.util.List.of(
        "/api/v1/contacts", "/api/v1/conversations",
        "/api/v1/tags", "/api/v1/attribute-definitions"
);
```

Module-permission key sẽ tự suy ra là `"tags"` và `"attribute-definitions"` (theo
`resolveModuleKey` — lấy segment thứ 4 của path khi không có mapping tường minh trong
`PATH_MODULE_MAP`) — đủ dùng cho giai đoạn này, không cần sửa `PATH_MODULE_MAP`.

## 7. `contact-service` — chuẩn bị Feign client (chưa dùng)

### 7.1. `pom.xml` — thêm dependency (hiện chưa có, vì contact-service trước giờ chỉ là người bị gọi)

```xml
<dependency>
    <groupId>org.springframework.cloud</groupId>
    <artifactId>spring-cloud-starter-openfeign</artifactId>
    <version>5.0.2</version>
    <scope>compile</scope>
</dependency>
```

### 7.2. `ContactServiceApplication.java` — thêm `@EnableFeignClients`

### 7.3. `application.properties` — thêm base URL

```properties
taxonomy.service.base-url=${TAXONOMY_SERVICE_BASE_URL:http://localhost:8091}
```

### 7.4. Client mới — `client/TaxonomyServiceClient.java`

```java
@FeignClient(name = "taxonomy", url = "${taxonomy.service.base-url}")
public interface TaxonomyServiceClient {

    @GetMapping("/api/v1/attribute-definitions")
    List<AttributeDefinitionResponse> listAttributeDefinitions(
            @RequestHeader("X-Tenant-Id") String tenantId,
            @RequestParam("entityType") String entityType);

    @PostMapping("/api/v1/tags/assignments/batch")
    Map<String, List<TagResponse>> getTagsForEntities(
            @RequestBody BatchTagAssignmentRequest request);
}
```

Kèm 2 DTO tối giản phía `contact-service` (`AttributeDefinitionResponse`, `TagResponse`,
`BatchTagAssignmentRequest`) — copy shape từ response của `taxonomy-service`, **không** dùng chung
class giữa 2 service (đúng nguyên tắc mỗi service tự có DTO riêng, đã thấy `conversation-service`
tự định nghĩa lại `ContactResponse` của chính nó thay vì import từ `contact-service`).

Client này **không được gọi ở đâu trong code nghiệp vụ** ở giai đoạn 0 — chỉ tồn tại để xác nhận
`contact-service` build được, kết nối được tới `taxonomy-service`, và Giai đoạn 1 (F2/F4) có sẵn
điểm khởi đầu thay vì phải setup lại Feign từ đầu.

## 8. `docker-compose` & DB

`docker/postgres/init/01-create-databases.sql` — thêm dòng:

```sql
CREATE DATABASE "taxonomy-service";
```

`docker-compose.yml` — thêm block mới (copy pattern của `contact-service`, không expose port ra
host vì gọi nội bộ qua gateway/Feign, giống các service backend khác không phải `ai-service`):

```yaml
  taxonomy-service:
    build:
      context: ./backend/taxonomy-service
      dockerfile: Dockerfile
      target: runtime
    container_name: nexushub-taxonomy-service
    restart: always
    mem_limit: 512m
    environment:
      SPRING_DATASOURCE_URL: jdbc:postgresql://postgres:5432/taxonomy-service
      SPRING_DATASOURCE_USERNAME: ${POSTGRES_USER}
      SPRING_DATASOURCE_PASSWORD: ${POSTGRES_PASSWORD}
      RABBITMQ_HOST: rabbitmq
      RABBITMQ_PORT: 5672
      RABBITMQ_USERNAME: ${RABBITMQ_USERNAME}
      RABBITMQ_PASSWORD: ${RABBITMQ_PASSWORD}
    depends_on:
      - postgres
      - rabbitmq
    networks:
      - nexushub-net
```

`docker-compose.dev.yml` — thêm block hot-reload (copy pattern `contact-service`):

```yaml
  taxonomy-service:
    build:
      target: dev
    mem_limit: 800m
    volumes:
      - ./backend/taxonomy-service:/app
      - /app/target
      - maven_repo:/root/.m2
```

`contact-service` (cả 2 file compose) cần thêm biến môi trường `TAXONOMY_SERVICE_BASE_URL:
http://taxonomy-service:8091` để Feign client (mục 7) resolve đúng hostname trong mạng Docker.
`api-gateway` cũng cần thêm `TAXONOMY_SERVICE_BASE_URL` tương tự cho route ở mục 6.

## 9. Kiểm thử Giai đoạn 0

1. `taxonomy-service` chạy độc lập (`mvn spring-boot:run`), kết nối được DB `taxonomy-service` mới,
   Hibernate `ddl-auto=update` tự tạo 3 bảng.
2. Xác nhận RabbitMQ có queue `taxonomy.attribute-definition.deleted` +
   `taxonomy.attribute-definition.deleted.dlq` xuất hiện trên management UI ngay sau khi service
   khởi động xong (không cần trigger action nào — giống cách `contact.merged` hiện xuất hiện).
3. Gọi trực tiếp (Postman, chưa qua gateway) `POST /api/v1/tags`, `GET /api/v1/tags`,
   `POST /api/v1/attribute-definitions`, `DELETE /api/v1/attribute-definitions/{id}` — verify CRUD
   cơ bản + unique constraint (tạo trùng `key` cùng tenant + entityType phải lỗi 409/500 rõ ràng).
4. Xoá 1 `AttributeDefinition` → verify message xuất hiện trong queue
   `taxonomy.attribute-definition.deleted` (xem qua RabbitMQ management UI, chưa cần consumer thật).
5. Qua `api-gateway`: gọi `GET /api/v1/tags` **không kèm** `X-Tenant-Id` → phải nhận `403` ngay tại
   gateway (verify `TENANT_SCOPED_PATH_PREFIXES` hoạt động đúng cho path mới).
6. `contact-service` build thành công sau khi thêm Feign dependency + `TaxonomyServiceClient`
   (chỉ cần compile qua, chưa cần gọi thật trong test case nào).
7. Từ `contact-service` (test thủ công, ví dụ viết 1 `@SpringBootTest` tạm hoặc gọi qua
   controller test), inject `TaxonomyServiceClient` và gọi `listAttributeDefinitions` trỏ tới
   `taxonomy-service` đang chạy local → xác nhận nhận được response rỗng `[]` (chưa có data) thay vì
   lỗi kết nối — chỉ để xác nhận đường dây thông, không phải test nghiệp vụ.

## 10. Danh sách file sẽ tạo/sửa

**Mới — `backend/taxonomy-service/`** (toàn bộ project mới, xem cấu trúc mục 5)

**Sửa — `backend/contact-service/`**
- `pom.xml` — thêm `spring-cloud-starter-openfeign`
- `.../ContactServiceApplication.java` — thêm `@EnableFeignClients`
- `.../client/TaxonomyServiceClient.java` — mới
- `.../dto/response/AttributeDefinitionResponse.java` — mới (bản sao nhẹ phía contact-service)
- `.../dto/response/TagResponse.java` — mới
- `.../dto/request/BatchTagAssignmentRequest.java` — mới
- `src/main/resources/application.properties` — thêm `taxonomy.service.base-url`

**Sửa — `backend/api-gateway/`**
- `src/main/resources/application.properties` — thêm `taxonomy.service.base-url` + route `[12]`
- `.../config/AuthorizationFilter.java` — thêm 2 prefix vào `TENANT_SCOPED_PATH_PREFIXES`

**Sửa — hạ tầng**
- `docker/postgres/init/01-create-databases.sql` — thêm `CREATE DATABASE "taxonomy-service"`
- `docker-compose.yml` — thêm service `taxonomy-service`, thêm env `TAXONOMY_SERVICE_BASE_URL` vào
  `contact-service` và `api-gateway`
- `docker-compose.dev.yml` — thêm block hot-reload cho `taxonomy-service`

## 11. Việc KHÔNG làm trong Giai đoạn 0

- Không lưu attribute value thật cho Contact nào (F2 — Giai đoạn 1).
- Không gọi `TaxonomyServiceClient` trong `ContactService` (F2/F4 — Giai đoạn 1).
- Không viết consumer `@RabbitListener` cho `taxonomy.attribute-definition.deleted` ở
  `contact-service` (F2 — Giai đoạn 1); Giai đoạn 0 chỉ đảm bảo queue tồn tại và payload ổn định.
- Không cấu hình module permission chi tiết cho `tags`/`attribute-definitions` trong
  `membership-service` (module key tự suy ra đã đủ chặn theo tenant-membership; phân quyền
  granular theo role là việc của người quản lý module permission UI, không thuộc phạm vi backend
  nền tảng này).
- Không xử lý dọn `TagAssignment`/attribute value mồ côi khi Contact bị xoá cứng — ghi nhận là nợ kỹ
  thuật đã biết trước (mục 2.3), giải quyết khi có nhu cầu thật (ví dụ thêm 1 job dọn định kỳ, hoặc
  phát thêm sự kiện `ContactDeletedEvent` từ `contact-service` sau này).
