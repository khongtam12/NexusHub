package iuh.fit.knowledgeservice.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import iuh.fit.knowledgeservice.dto.request.CreateContentRequest;
import iuh.fit.knowledgeservice.dto.request.CreateTranslationRequest;
import iuh.fit.knowledgeservice.dto.request.UpdateContentRequest;
import iuh.fit.knowledgeservice.dto.response.ContentResponse;
import iuh.fit.knowledgeservice.dto.response.ContentSummaryResponse;
import iuh.fit.knowledgeservice.dto.response.ContentVersionResponse;
import iuh.fit.knowledgeservice.dto.response.PageResponse;
import iuh.fit.knowledgeservice.event.ContentChangedAction;
import iuh.fit.knowledgeservice.event.ContentChangedEvent;
import iuh.fit.knowledgeservice.mapper.KnowledgeMapper;
import iuh.fit.knowledgeservice.model.AuthorityLevel;
import iuh.fit.knowledgeservice.model.ConnectorKind;
import iuh.fit.knowledgeservice.model.ContentSource;
import iuh.fit.knowledgeservice.model.ContentStatus;
import iuh.fit.knowledgeservice.model.ContentType;
import iuh.fit.knowledgeservice.model.KnowledgeContent;
import iuh.fit.knowledgeservice.model.KnowledgeContentVersion;
import iuh.fit.knowledgeservice.model.KnowledgeOutboxEvent;
import iuh.fit.knowledgeservice.model.KnowledgeSource;
import iuh.fit.knowledgeservice.model.OutboxStatus;
import iuh.fit.knowledgeservice.model.ReviewStatus;
import iuh.fit.knowledgeservice.model.VersionTrigger;
import iuh.fit.knowledgeservice.model.Visibility;
import iuh.fit.knowledgeservice.repository.KnowledgeContentRepository;
import iuh.fit.knowledgeservice.repository.KnowledgeContentVersionRepository;
import iuh.fit.knowledgeservice.repository.KnowledgeOutboxEventRepository;
import iuh.fit.knowledgeservice.repository.KnowledgeSourceRepository;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

// Epic 1.2 (CRUD + workflow Draft/Published/Archived) + Epic 1.4 (snapshot
// version mỗi lần publish) -- gộp chung 1 service vì publish luôn kéo theo
// tạo version, tách ra sẽ phải mở 2 transaction cho cùng 1 thao tác nghiệp vụ.
//
// Giai đoạn F2 (knowledge-w1-master-execution-plan-v1.0.md, N9) -- trước
// đây publishChangedEvent() gọi ApplicationEventPublisher.publishEvent(),
// và ContentChangedEventPublisher (đã xoá) gửi Rabbit ở
// @TransactionalEventListener(AFTER_COMMIT) -- Rabbit chết đúng lúc đó thì
// event mất vĩnh viễn dù content đã lưu (Postgres đúng, chỉ mục AI thiếu,
// không ai biết). Giờ ghi thẳng 1 dòng KnowledgeOutboxEvent TRONG CHÍNH
// transaction này (không qua event bus) -- đúng khuôn conversation-service
// (ConversationService.java: gọi outboxRepository.save() inline, không
// dùng ApplicationEventPublisher/@TransactionalEventListener). content và
// outbox event cùng commit hoặc cùng rollback; KnowledgeOutboxPublisher lo
// phần đẩy lên Rabbit ở luồng nền.
@Service
public class KnowledgeContentService {
    private final KnowledgeContentRepository contentRepository;
    private final KnowledgeContentVersionRepository versionRepository;
    private final KnowledgeOutboxEventRepository outboxRepository;
    private final KnowledgeMapper mapper;
    // Giai đoạn B6 (knowledge-b6-source-origin-ui-plan-v0.1.md) -- CHỈ dùng
    // để tra connectorKind theo sourceId (searchContent) và lọc theo
    // connectorKind. Cố ý inject thẳng repository, không phải
    // KnowledgeSourceService -- tránh phụ thuộc vòng (chiều đúng đã có sẵn
    // là KnowledgeSourceService -> KnowledgeContentService, không phải
    // ngược lại).
    private final KnowledgeSourceRepository sourceRepository;
    // KHÔNG @Autowired -- spring-boot-starter-webmvc ở phiên bản Spring Boot
    // này auto-config ObjectMapper của Jackson 3.x (tools.jackson), không
    // phải com.fasterxml.jackson.databind.ObjectMapper (Jackson 2.x) mà repo
    // này dùng khắp nơi (jackson-databind:2.17.0 thêm tay ở pom.xml). Không
    // có bean Spring-managed kiểu này để inject -- đúng lý do
    // KnowledgeSourceService/KnowledgeGapSuggestionService cũng tự
    // `new ObjectMapper()` thay vì @Autowired, giữ nhất quán ở đây.
    private final ObjectMapper objectMapper = new ObjectMapper();

    public KnowledgeContentService(KnowledgeContentRepository contentRepository,
            KnowledgeContentVersionRepository versionRepository, KnowledgeOutboxEventRepository outboxRepository,
            KnowledgeMapper mapper, KnowledgeSourceRepository sourceRepository) {
        this.contentRepository = contentRepository;
        this.versionRepository = versionRepository;
        this.outboxRepository = outboxRepository;
        this.mapper = mapper;
        this.sourceRepository = sourceRepository;
    }

    @Transactional
    public ContentResponse createContent(String tenantId, String userId, CreateContentRequest request) {
        KnowledgeContent content = KnowledgeContent.builder()
                .tenantId(tenantId)
                .folderId(request.getFolderId())
                .type(request.getType())
                .title(request.getTitle())
                .body(request.getBody())
                .visibility(Visibility.fromContentType(request.getType()))
                .authorityLevel(request.getAuthorityLevel())
                .locale(request.getLocale() != null ? request.getLocale() : "vi")
                .effectiveFrom(request.getEffectiveFrom())
                .effectiveTo(request.getEffectiveTo())
                .authorId(userId)
                .build();
        return mapper.toContentResponse(contentRepository.save(content));
    }

    // Epic 3.4 gap tìm thấy lúc audit (knowledge-frontend-plan-v0.1.md §1.3) --
    // KnowledgeGapSuggestionService gọi hàm này để tạo draft từ 1 gợi ý content
    // gap, KHÔNG đi qua CreateContentRequest công khai (request đó không có
    // field source/reviewStatus, cố ý -- người dùng bình thường không được tự
    // đặt content của mình là "do AI đề xuất").
    @Transactional
    public ContentResponse createFromGapSuggestion(String tenantId, String userId, String title, String body) {
        KnowledgeContent content = KnowledgeContent.builder()
                .tenantId(tenantId)
                .type(ContentType.PUBLIC_ARTICLE)
                .title(title)
                .body(body)
                .visibility(Visibility.INTERNAL)
                .authorityLevel(AuthorityLevel.FAQ)
                .authorId(userId)
                .source(ContentSource.AGENT_ANSWER_PROMOTED)
                .reviewStatus(ReviewStatus.PENDING_REVIEW)
                .build();
        return mapper.toContentResponse(contentRepository.save(content));
    }

    // Giai đoạn C1 (knowledge-w1-master-execution-plan-v1.0.md) -- trả
    // ContentSummaryResponse (không có `body`), không phải ContentResponse.
    // getContent() (1 bài, bên dưới) vẫn trả đầy đủ.
    @Transactional(readOnly = true)
    public List<ContentSummaryResponse> listContent(String tenantId, String folderId) {
        List<KnowledgeContent> contents = folderId != null
                ? contentRepository.findByTenantIdAndFolderId(tenantId, folderId)
                : contentRepository.findByTenantId(tenantId);
        return toEnrichedSummaries(contents);
    }

    @Transactional(readOnly = true)
    public ContentResponse getContent(String tenantId, String id) {
        return mapper.toContentResponse(requireContent(tenantId, id));
    }

    // Epic 1 gap tìm thấy lúc audit (knowledge-frontend-plan-v0.1.md §1.2) --
    // publishContent() đã ghi KnowledgeContentVersion từ đầu nhưng chưa từng
    // có endpoint đọc lại. requireContent() trước để xác nhận content thuộc
    // đúng tenant (chặn đọc version của content tenant khác qua đoán id).
    @Transactional(readOnly = true)
    public List<ContentVersionResponse> listVersions(String tenantId, String contentId) {
        requireContent(tenantId, contentId);
        return versionRepository.findByContentIdOrderByCreatedAtDesc(contentId).stream()
                .map(mapper::toContentVersionResponse)
                .toList();
    }

    // Giai đoạn C6 (knowledge-w1-master-execution-plan-v1.0.md, N10) --
    // caller (UI, Giai đoạn E4) chọn đúng versionId từ listVersions() ở trên
    // và truyền tường minh xuống đây; hàm này không tự đoán "bản trước đó
    // là gì". Nhắc quan trọng cho phía gọi: snapshot được ghi SAU khi mutate
    // (xem comment ở updateContent()/publishContent() bên dưới), nên phần tử
    // ĐẦU của listVersions() (mới nhất) là ảnh chụp của TRẠNG THÁI HIỆN TẠI,
    // không phải "bản trước" -- restore về đúng phần tử đó sẽ không có tác
    // dụng gì nhìn thấy được.
    @Transactional
    public ContentResponse restoreVersion(String tenantId, String contentId, String versionId, String userId) {
        KnowledgeContent content = requireContent(tenantId, contentId);
        if (content.getStatus() == ContentStatus.ARCHIVED) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Cannot restore an archived content");
        }
        KnowledgeContentVersion target = versionRepository.findById(versionId)
                .filter(v -> v.getContentId().equals(contentId))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Version not found: " + versionId));

        content.setTitle(target.getTitleSnapshot());
        content.setBody(target.getBodySnapshot());
        KnowledgeContent saved = contentRepository.save(content);

        KnowledgeContentVersion version = KnowledgeContentVersion.builder()
                .contentId(saved.getId())
                .titleSnapshot(saved.getTitle())
                .bodySnapshot(saved.getBody())
                .statusSnapshot(saved.getStatus())
                .triggerType(VersionTrigger.RESTORE)
                .editedBy(userId)
                .build();
        versionRepository.save(version);

        // title/body luôn touchesIndex (đúng khuôn updateContent() ở trên) --
        // restore đổi cả hai, nên PUBLISHED thì luôn đồng bộ lại chỉ mục.
        if (saved.getStatus() == ContentStatus.PUBLISHED) {
            publishChangedEvent(saved, ContentChangedAction.PUBLISHED);
        }

        return mapper.toContentResponse(saved);
    }

    // B0.2/B0.3/B0.5/B0.6 (knowledge-b0-index-sync-fix-plan-v0.1.md §4) --
    // trước B0, hàm này không bao giờ bắn ContentChangedEvent: sửa body/
    // visibility/finEnabled... trên content ĐÃ PUBLISHED không đồng bộ lại
    // chỉ mục AI (bug B0-A), và request gửi folderId/effectiveTo=null bị
    // nuốt im lặng vì khuôn "field != null mới áp dụng" (bug B0-C).
    //
    // `touchesIndex` liệt kê ĐÚNG những field thật sự đi vào payload chunk
    // (đối chiếu app/ingestion/seed.py::_chunk_payload() bên ai-service) --
    // đây là 1 liên kết ngầm giữa 2 service, SỬA Ở ĐÂY THÌ PHẢI SỬA CẢ BÊN
    // ĐÓ. Cố ý không bắn event cho locale/folderId/helpcenterEnabled (không
    // vào chunk payload). `title` ĐÃ vào payload từ Giai đoạn A2
    // (knowledge-w1-master-execution-plan-v1.0.md, _chunk_payload() +
    // KBChunk.title) -- trước đó cố tình bỏ qua để đỡ tốn 1 lượt embedding
    // lại toàn bài mỗi lần "Save draft" chỉ đổi tiêu đề, nhưng citation của
    // Fin cần title đúng nên đánh đổi đó không còn hợp lệ.
    @Transactional
    public ContentResponse updateContent(String tenantId, String id, UpdateContentRequest request, String userId) {
        KnowledgeContent content = requireContent(tenantId, id);
        if (content.getStatus() == ContentStatus.ARCHIVED) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Cannot edit an archived content");
        }

        boolean touchesIndex = false;

        if (Boolean.TRUE.equals(request.getClearFolder())) {
            content.setFolderId(null);
        } else if (request.getFolderId() != null) {
            content.setFolderId(request.getFolderId());
        }
        if (request.getTitle() != null) {
            content.setTitle(request.getTitle());
            touchesIndex = true;
        }
        if (request.getBody() != null) {
            content.setBody(request.getBody());
            touchesIndex = true;
        }
        if (request.getAuthorityLevel() != null) {
            content.setAuthorityLevel(request.getAuthorityLevel());
            touchesIndex = true;
        }
        if (request.getFinEnabled() != null) {
            content.setFinEnabled(request.getFinEnabled());
            touchesIndex = true;
        }
        if (request.getCopilotEnabled() != null) {
            // B0.5 -- trước B0 cờ này không có tác dụng gì ở ai-service, giờ
            // quyết định thật Copilot có index bài này hay không.
            content.setCopilotEnabled(request.getCopilotEnabled());
            touchesIndex = true;
        }
        if (request.getHelpcenterEnabled() != null) {
            // B1.2 (knowledge-b1-backend-prep-plan-v0.1.md §4) -- ma trận
            // Intercom chỉ cho Public article lên Help Center; bật cờ này
            // trên Internal article/Snippet là trạng thái vô nghĩa.
            if (Boolean.TRUE.equals(request.getHelpcenterEnabled()) && content.getType() != ContentType.PUBLIC_ARTICLE) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                        "helpcenterEnabled chỉ hợp lệ với PUBLIC_ARTICLE (loại hiện tại: " + content.getType() + ")");
            }
            // knowledge-helpcenter-ui-polish-plan-v0.1.md §4 D25 -- đóng dấu
            // ai bật/lúc nào. ĐÂY LÀ CHỖ DUY NHẤT: KnowledgeContentBulkService
            // gọi lại chính hàm này, không tự set cờ. Ba nhánh phân biệt rõ:
            // false->true ghi dấu mới; true->false xoá dấu; true->true GIỮ
            // NGUYÊN người bật đầu tiên (không để mỗi lần bulk lặp lại ghi đè).
            boolean wasEnabled = content.isHelpcenterEnabled();
            boolean willBeEnabled = request.getHelpcenterEnabled();
            if (!wasEnabled && willBeEnabled) {
                content.setHelpcenterEnabledBy(userId);
                content.setHelpcenterEnabledAt(LocalDateTime.now());
            } else if (wasEnabled && !willBeEnabled) {
                content.setHelpcenterEnabledBy(null);
                content.setHelpcenterEnabledAt(null);
            }
            content.setHelpcenterEnabled(willBeEnabled);
        }
        if (request.getLocale() != null) {
            content.setLocale(request.getLocale());
        }
        if (request.getEffectiveFrom() != null) {
            content.setEffectiveFrom(request.getEffectiveFrom());
            touchesIndex = true;
        }
        if (Boolean.TRUE.equals(request.getClearEffectiveTo())) {
            content.setEffectiveTo(null);
            touchesIndex = true;
        } else if (request.getEffectiveTo() != null) {
            content.setEffectiveTo(request.getEffectiveTo());
            touchesIndex = true;
        }

        KnowledgeContent saved = contentRepository.save(content);

        // Chỉ nội dung ĐÃ PUBLISHED mới cần đồng bộ lại -- DRAFT chưa từng
        // được index (publishChangedEvent lần đầu chỉ bắn ở publishContent()).
        if (touchesIndex && saved.getStatus() == ContentStatus.PUBLISHED) {
            KnowledgeContentVersion version = KnowledgeContentVersion.builder()
                    .contentId(saved.getId())
                    .titleSnapshot(saved.getTitle())
                    .bodySnapshot(saved.getBody())
                    .statusSnapshot(saved.getStatus())
                    .triggerType(VersionTrigger.EDIT)
                    .editedBy(userId)
                    .build();
            versionRepository.save(version);
            publishChangedEvent(saved, ContentChangedAction.PUBLISHED);
        }

        return mapper.toContentResponse(saved);
    }

    // Giai đoạn G2 (knowledge-w1-master-execution-plan-v1.0.md) -- nhánh TẠO
    // MỚI dùng bởi SourceContentUpserter khi source.autoPublish=true: content
    // ra PUBLISHED thẳng (bỏ qua DRAFT) kèm finEnabled/copilotEnabled lấy từ
    // default của source. Đây là "cổng bắt buộc" mà §Ràng buộc G1/G2 yêu
    // cầu -- KHÔNG để SourceContentUpserter tự contentRepository.save() với
    // status=PUBLISHED (đó chính là lỗi lớp B0-A: DB đổi mà chỉ mục không
    // biết). reviewStatus VẪN PENDING_REVIEW dù đã publish -- auto-publish
    // nghĩa là "không chặn trước", không phải "không cần ai xem lại" (xem
    // Rào an toàn G1/G2 trong kế hoạch).
    @Transactional
    public ContentResponse createAutoPublished(String tenantId, String userId, KnowledgeSource source,
            String externalRef, String hash, String title, String body) {
        KnowledgeContent content = KnowledgeContent.builder()
                .tenantId(tenantId)
                .folderId(source.getFolderId())
                .type(source.getContentType())
                .title(title)
                .body(body)
                .visibility(Visibility.fromContentType(source.getContentType()))
                .authorityLevel(AuthorityLevel.EXTERNAL_CONTRIBUTED)
                .source(ContentSource.IMPORT)
                .sourceId(source.getId())
                .externalRef(externalRef)
                .externalHash(hash)
                .reviewStatus(ReviewStatus.PENDING_REVIEW)
                .authorId(userId)
                .status(ContentStatus.PUBLISHED)
                .publishedAt(LocalDateTime.now())
                .finEnabled(source.isDefaultFinEnabled())
                .copilotEnabled(source.isDefaultCopilotEnabled())
                .build();
        KnowledgeContent saved = contentRepository.save(content);

        KnowledgeContentVersion version = KnowledgeContentVersion.builder()
                .contentId(saved.getId())
                .titleSnapshot(saved.getTitle())
                .bodySnapshot(saved.getBody())
                .statusSnapshot(saved.getStatus())
                .triggerType(VersionTrigger.PUBLISH)
                .editedBy(userId)
                .build();
        versionRepository.save(version);

        publishChangedEvent(saved, ContentChangedAction.PUBLISHED);
        return mapper.toContentResponse(saved);
    }

    // Publish -- chuyển status, ghi 1 dòng KnowledgeContentVersion (snapshot
    // append-only, knowledge-schema-v0.1.md §2.3). Bắn ContentChangedEvent
    // (Epic 2) -- ai-service tự lọc theo finEnabled trong payload, không phải
    // logic ở đây (knowledge-epic2-ai-sync-plan-v0.1.md §2).
    @Transactional
    public ContentResponse publishContent(String tenantId, String id, String userId) {
        return publishContent(tenantId, id, userId, null);
    }

    // Bug tìm thấy khi test E4 (knowledge-w1-user-tasks-guide-v1.0.md) --
    // "Republish" trên editor gọi updateContent(title, body) RỒI publishContent()
    // riêng: 2 lệnh cho đúng 1 hành động người dùng thấy, mỗi lệnh tự ghi 1
    // KnowledgeContentVersion (EDIT rồi PUBLISH) với NỘI DUNG GIỐNG HỆT NHAU --
    // lịch sử phiên bản thấy 2 bản trùng lặp cho 1 lần bấm nút. `edits` cho
    // phép sửa title/body ngay TRONG lần publish này, chỉ ghi đúng 1 version
    // (trigger PUBLISH). null = publish không kèm sửa gì (bulk publish, test).
    @Transactional
    public ContentResponse publishContent(String tenantId, String id, String userId, UpdateContentRequest edits) {
        KnowledgeContent content = requireContent(tenantId, id);
        if (content.getStatus() == ContentStatus.ARCHIVED) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Cannot publish an archived content");
        }
        if (edits != null) {
            if (edits.getTitle() != null) {
                content.setTitle(edits.getTitle());
            }
            if (edits.getBody() != null) {
                content.setBody(edits.getBody());
            }
        }
        content.setStatus(ContentStatus.PUBLISHED);
        content.setPublishedAt(LocalDateTime.now());
        KnowledgeContent saved = contentRepository.save(content);

        KnowledgeContentVersion version = KnowledgeContentVersion.builder()
                .contentId(saved.getId())
                .titleSnapshot(saved.getTitle())
                .bodySnapshot(saved.getBody())
                .statusSnapshot(saved.getStatus())
                .triggerType(VersionTrigger.PUBLISH)
                .editedBy(userId)
                .build();
        versionRepository.save(version);

        publishChangedEvent(saved, ContentChangedAction.PUBLISHED);
        return mapper.toContentResponse(saved);
    }

    @Transactional
    public ContentResponse archiveContent(String tenantId, String id) {
        KnowledgeContent content = requireContent(tenantId, id);
        // Thiếu guard này ở bản đầu (phát hiện lúc audit, 2026-08-20) --
        // không nhất quán với publishContent() vốn chặn publish lại content
        // đã ARCHIVED. Không sai dữ liệu (ai-service xử lý xoá idempotent)
        // nhưng cho phép archive lặp lại vô nghĩa, bắn event thừa mỗi lần.
        if (content.getStatus() == ContentStatus.ARCHIVED) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Content already archived");
        }
        content.setStatus(ContentStatus.ARCHIVED);
        KnowledgeContent saved = contentRepository.save(content);
        publishChangedEvent(saved, ContentChangedAction.ARCHIVED);
        return mapper.toContentResponse(saved);
    }

    @Transactional
    public void deleteContent(String tenantId, String id) {
        KnowledgeContent content = requireContent(tenantId, id);
        contentRepository.delete(content);
        publishChangedEvent(content, ContentChangedAction.DELETED);
    }

    private void publishChangedEvent(KnowledgeContent content, ContentChangedAction action) {
        ContentChangedEvent event = ContentChangedEvent.builder()
                .contentId(content.getId())
                .tenantId(content.getTenantId())
                .action(action)
                .finEnabled(content.isFinEnabled())
                .copilotEnabled(content.isCopilotEnabled())
                .build();
        try {
            outboxRepository.save(KnowledgeOutboxEvent.builder()
                    .tenantId(content.getTenantId())
                    .aggregateId(content.getId())
                    .eventType(action.name())
                    .payload(objectMapper.writeValueAsString(event))
                    .status(OutboxStatus.PENDING)
                    .build());
        } catch (com.fasterxml.jackson.core.JsonProcessingException e) {
            // ContentChangedEvent chỉ có String/boolean/enum -- không có field
            // nào khiến Jackson ném lỗi ở runtime thực tế. Nếu xảy ra thì là
            // lỗi lập trình (đổi field không tương thích JSON) -- fail nhanh
            // ngay trong transaction thay vì nuốt lỗi rồi thiếu event, đúng
            // đằng nào cũng phải rollback content lẫn event cùng nhau.
            throw new IllegalStateException("Không serialize được ContentChangedEvent", e);
        }
    }

    // Epic 1.7 (bulk MOVE) -- tách riêng khỏi updateContent vì bulk chỉ đổi
    // đúng 1 field, không muốn kéo theo toàn bộ shape UpdateContentRequest.
    @Transactional
    public ContentResponse changeFolder(String tenantId, String id, String folderId) {
        KnowledgeContent content = requireContent(tenantId, id);
        content.setFolderId(folderId);
        return mapper.toContentResponse(contentRepository.save(content));
    }

    // Epic 1.6 -- knowledge-api-contract-v0.1.md §1. LIKE đơn giản trên
    // title/body, không tsvector -- xem lý do ở tài liệu đó (tránh thêm 1
    // loại DDL Postgres đặc thù nữa sau khi đã gặp 2 lỗi ddl-auto=update
    // hôm nay, knowledge-schema-v0.1.md §6b).
    private static final Set<String> SEARCH_SORT_WHITELIST = Set.of("updatedAt", "createdAt", "title", "publishedAt");

    @Transactional(readOnly = true)
    public PageResponse<ContentSummaryResponse> searchContent(String tenantId, String q, ContentType type,
            ContentStatus status, String folderId, String authorId, LocalDateTime dateFrom, LocalDateTime dateTo,
            Boolean finEnabled, Boolean copilotEnabled, Boolean helpcenterEnabled, String locale,
            ContentSource source, ContentSource sourceNot, ReviewStatus reviewStatus, String sourceId,
            ConnectorKind connectorKind, Boolean hasPendingChange, int page, int size, String sort) {
        Specification<KnowledgeContent> spec = buildSearchSpec(
                tenantId, q, type, status, folderId, authorId, dateFrom, dateTo, finEnabled, copilotEnabled,
                helpcenterEnabled, locale, source, sourceNot, reviewStatus, sourceId, connectorKind,
                hasPendingChange);
        Pageable pageable = PageRequest.of(page, Math.min(size, 100), resolveSort(sort));
        Page<KnowledgeContent> result = contentRepository.findAll(spec, pageable);
        return PageResponse.<ContentSummaryResponse>builder()
                .items(toEnrichedSummaries(result.getContent()))
                .page(result.getNumber())
                .size(result.getSize())
                .totalElements(result.getTotalElements())
                .totalPages(result.getTotalPages())
                .build();
    }

    /**
     * Giai đoạn B6 (knowledge-b6-source-origin-ui-plan-v0.1.md, D1) -- điền
     * {@code connectorKind} sau khi MapStruct map xong, bằng 1 lượt tra cứu
     * GỘP theo {@code sourceId} (không phải 1 query/content -- N+1). Content
     * viết tay ({@code sourceId == null}) giữ {@code connectorKind == null}.
     */
    private List<ContentSummaryResponse> toEnrichedSummaries(List<KnowledgeContent> contents) {
        Set<String> sourceIds = contents.stream()
                .map(KnowledgeContent::getSourceId)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());
        // findAllById(emptySet()) an toàn (trả list rỗng), không cần đặc cách
        // -- Collectors.toMap() luôn trả HashMap thường, KHÔNG dùng Map.of()
        // (bẫy thật gặp lúc viết test: Map.of().get(null) ném NPE, khác hẳn
        // HashMap.get(null) trả null bình thường -- content viết tay có
        // sourceId=null nên luôn đụng đúng ca này).
        Map<String, ConnectorKind> connectorKindBySourceId = sourceRepository.findAllById(sourceIds).stream()
                .collect(Collectors.toMap(KnowledgeSource::getId, KnowledgeSource::getConnectorKind));

        return contents.stream()
                .map(content -> {
                    ContentSummaryResponse dto = mapper.toContentSummaryResponse(content);
                    dto.setConnectorKind(connectorKindBySourceId.get(content.getSourceId()));
                    return dto;
                })
                .toList();
    }

    private Specification<KnowledgeContent> buildSearchSpec(String tenantId, String q, ContentType type,
            ContentStatus status, String folderId, String authorId, LocalDateTime dateFrom, LocalDateTime dateTo,
            Boolean finEnabled, Boolean copilotEnabled, Boolean helpcenterEnabled, String locale,
            ContentSource source, ContentSource sourceNot, ReviewStatus reviewStatus, String sourceId,
            ConnectorKind connectorKind, Boolean hasPendingChange) {
        Specification<KnowledgeContent> spec = (root, query, cb) -> cb.equal(root.get("tenantId"), tenantId);
        if (q != null && !q.isBlank()) {
            String like = "%" + q.toLowerCase() + "%";
            spec = spec.and((root, query, cb) -> cb.or(
                    cb.like(cb.lower(root.get("title")), like),
                    cb.like(cb.lower(root.get("body")), like)));
        }
        if (type != null) {
            spec = spec.and((root, query, cb) -> cb.equal(root.get("type"), type));
        }
        if (status != null) {
            spec = spec.and((root, query, cb) -> cb.equal(root.get("status"), status));
        }
        if (folderId != null) {
            spec = spec.and((root, query, cb) -> cb.equal(root.get("folderId"), folderId));
        }
        if (authorId != null) {
            spec = spec.and((root, query, cb) -> cb.equal(root.get("authorId"), authorId));
        }
        if (dateFrom != null) {
            spec = spec.and((root, query, cb) -> cb.greaterThanOrEqualTo(root.get("createdAt"), dateFrom));
        }
        if (dateTo != null) {
            spec = spec.and((root, query, cb) -> cb.lessThanOrEqualTo(root.get("createdAt"), dateTo));
        }
        if (finEnabled != null) {
            spec = spec.and((root, query, cb) -> cb.equal(root.get("finEnabled"), finEnabled));
        }
        // B2 (knowledge-b2-content-search-channel-filters-plan-v0.1.md) --
        // đúng khuôn finEnabled ở trên, mở khoá tab Copilot/Help Center ở
        // trang Sources (F2) lọc được khi bấm vào một dòng.
        if (copilotEnabled != null) {
            spec = spec.and((root, query, cb) -> cb.equal(root.get("copilotEnabled"), copilotEnabled));
        }
        if (helpcenterEnabled != null) {
            spec = spec.and((root, query, cb) -> cb.equal(root.get("helpcenterEnabled"), helpcenterEnabled));
        }
        // B1.5 (knowledge-b1-backend-prep-plan-v0.1.md §6) -- trước B1
        // không có cách nào lọc theo bản dịch dù CreateTranslationRequest đã
        // cho tạo nhiều locale cho cùng translationGroupId.
        if (locale != null && !locale.isBlank()) {
            spec = spec.and((root, query, cb) -> cb.equal(root.get("locale"), locale));
        }
        // F8 (knowledge-f8-source-content-visibility-plan-v0.1.md §2b) --
        // tách bảng "Articles" (viết tay/AI gợi ý) khỏi "Documents" (import từ
        // PDF/Website) ở trang Content -- 2 query riêng, mỗi bảng phân trang
        // độc lập, không lọc phía client trên 1 trang dữ liệu đã trộn sẵn.
        if (source != null) {
            spec = spec.and((root, query, cb) -> cb.equal(root.get("source"), source));
        }
        if (sourceNot != null) {
            spec = spec.and((root, query, cb) -> cb.notEqual(root.get("source"), sourceNot));
        }
        // Giai đoạn C4 (knowledge-w1-master-execution-plan-v1.0.md, N12) --
        // dựng được view "Cần duyệt" (reviewStatus=PENDING_REVIEW) cho content
        // import từ source, kể cả sau khi auto-publish (Giai đoạn G) đã đưa
        // nó thẳng lên PUBLISHED.
        if (reviewStatus != null) {
            spec = spec.and((root, query, cb) -> cb.equal(root.get("reviewStatus"), reviewStatus));
        }
        // Giai đoạn E (knowledge-w1-master-execution-plan-v1.0.md) -- E3 cần
        // biết TRƯỚC số content của 1 source để hỏi "xoá luôn N bài đã tạo",
        // E6 cần liệt kê từng trang đã crawl của 1 source. Cả 2 chỉ cần
        // đúng field này, không cần endpoint riêng.
        if (sourceId != null) {
            spec = spec.and((root, query, cb) -> cb.equal(root.get("sourceId"), sourceId));
        }
        // Giai đoạn B6 (D2) -- lọc theo LOẠI connector (khác sourceId ở trên,
        // vốn chỉ khớp đúng 1 source cụ thể). KnowledgeContent không có quan
        // hệ JPA sang KnowledgeSource nên tra trước danh sách id rồi lọc
        // "sourceId IN (...)" -- không viết subquery trong Specification.
        // 0 nguồn khớp -> ép kết quả rỗng tường minh (cb.disjunction()),
        // không để "IN ()" mập mờ.
        if (connectorKind != null) {
            List<String> matchingSourceIds = sourceRepository.findByTenantIdAndConnectorKind(tenantId, connectorKind)
                    .stream().map(KnowledgeSource::getId).toList();
            spec = spec.and(matchingSourceIds.isEmpty()
                    ? (root, query, cb) -> cb.disjunction()
                    : (root, query, cb) -> root.get("sourceId").in(matchingSourceIds));
        }
        // Giai đoạn G0.3 (§DEC-1) -- filter đi kèm badge "N trang đã thay đổi
        // trên nguồn" ở trang chi tiết nguồn (E6).
        if (hasPendingChange != null) {
            spec = spec.and((root, query, cb) -> hasPendingChange
                    ? cb.isNotNull(root.get("pendingHash"))
                    : cb.isNull(root.get("pendingHash")));
        }
        return spec;
    }

    private Sort resolveSort(String sortParam) {
        if (sortParam == null || sortParam.isBlank()) {
            return Sort.by(Sort.Direction.DESC, "updatedAt");
        }
        String[] parts = sortParam.split(",");
        String field = parts[0];
        if (!SEARCH_SORT_WHITELIST.contains(field)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid sort field: " + field);
        }
        Sort.Direction direction = (parts.length > 1 && "asc".equalsIgnoreCase(parts[1]))
                ? Sort.Direction.ASC : Sort.Direction.DESC;
        return Sort.by(direction, field);
    }

    // Epic 1.9 -- mỗi bản dịch là 1 KnowledgeContent row độc lập, publish độc
    // lập theo locale (knowledge-api-contract-v0.1.md §3). Copy mọi field trừ
    // title/body/locale/status -- status bản dịch luôn bắt đầu DRAFT.
    @Transactional
    public ContentResponse createTranslation(String tenantId, String userId, String sourceId,
            CreateTranslationRequest request) {
        KnowledgeContent source = requireContent(tenantId, sourceId);
        String groupId = source.getTranslationGroupId();
        if (groupId == null) {
            groupId = source.getId();
            source.setTranslationGroupId(groupId);
            contentRepository.save(source);
        }
        KnowledgeContent translation = KnowledgeContent.builder()
                .tenantId(tenantId)
                .folderId(source.getFolderId())
                .type(source.getType())
                .title(request.getTitle())
                .body(request.getBody())
                .visibility(source.getVisibility())
                .authorityLevel(source.getAuthorityLevel())
                .finEnabled(source.isFinEnabled())
                .copilotEnabled(source.isCopilotEnabled())
                .helpcenterEnabled(source.isHelpcenterEnabled())
                .locale(request.getLocale())
                .translationGroupId(groupId)
                .ownerId(source.getOwnerId())
                .effectiveFrom(source.getEffectiveFrom())
                .effectiveTo(source.getEffectiveTo())
                .authorId(userId)
                .build();
        return mapper.toContentResponse(contentRepository.save(translation));
    }

    @Transactional(readOnly = true)
    public List<ContentResponse> listTranslations(String tenantId, String contentId) {
        KnowledgeContent content = requireContent(tenantId, contentId);
        if (content.getTranslationGroupId() == null) {
            return List.of(mapper.toContentResponse(content));
        }
        return contentRepository.findByTenantIdAndTranslationGroupId(tenantId, content.getTranslationGroupId())
                .stream().map(mapper::toContentResponse).toList();
    }

    private KnowledgeContent requireContent(String tenantId, String id) {
        return contentRepository.findByIdAndTenantId(id, tenantId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Content not found: " + id));
    }
}
