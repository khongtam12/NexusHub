package iuh.fit.knowledgeservice.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import iuh.fit.knowledgeservice.client.StorageServiceClient;
import iuh.fit.knowledgeservice.dto.request.CreateSourceRequest;
import iuh.fit.knowledgeservice.dto.request.UpdateSourceRequest;
import iuh.fit.knowledgeservice.dto.response.DeleteSourceResponse;
import iuh.fit.knowledgeservice.dto.response.SourceResponse;
import iuh.fit.knowledgeservice.dto.response.SyncStartedResponse;
import iuh.fit.knowledgeservice.mapper.KnowledgeMapper;
import iuh.fit.knowledgeservice.model.*;
import iuh.fit.knowledgeservice.repository.KnowledgeContentRepository;
import iuh.fit.knowledgeservice.repository.KnowledgeSourceRepository;
import iuh.fit.knowledgeservice.repository.SourceSyncRunRepository;
import iuh.fit.knowledgeservice.service.connector.GithubConfig;
import iuh.fit.knowledgeservice.service.crawl.CrawlConfig;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.net.URI;
import java.time.LocalDateTime;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;

// Epic 6 -- knowledge-epic6-external-sync-plan-v0.1.md.
//
// Giai đoạn D (knowledge-w1-master-execution-plan-v1.0.md) -- phần crawl/
// trích xuất KHÔNG còn nằm ở đây: đã chuyển sang SourceSyncRunner (chạy
// nền) + service/crawl/* (fetch, chuẩn hoá URL, sitemap, BFS). Class này
// giờ chỉ lo CRUD source và KHỞI ĐỘNG một lần sync.
@Slf4j
@Service
public class KnowledgeSourceService {
    // Giai đoạn H1 -- sàn 15 phút là rào chống tự bắn vào chân: nhịp lịch sự
    // của crawler là ≥1s/request (§4.6 v0.1), nên một nguồn 200 trang mất
    // hơn 3 phút chỉ riêng phần chờ. Đặt interval quá nhỏ thì lần sync sau
    // nối đuôi lần trước và nguồn bị đập liên tục.
    static final int MIN_SYNC_INTERVAL_MINUTES = 15;
    /** 30 ngày -- lớn hơn nữa thì auto-sync không còn khác gì bấm tay. */
    static final int MAX_SYNC_INTERVAL_MINUTES = 60 * 24 * 30;

    private final KnowledgeSourceRepository sourceRepository;
    private final KnowledgeContentRepository contentRepository;
    private final KnowledgeContentService contentService;
    private final StorageServiceClient storageServiceClient;
    private final SourceSyncRunService runService;
    private final SourceSyncRunRepository runRepository;
    private final SourceSyncRunner syncRunner;
    private final KnowledgeMapper mapper;
    private final ObjectMapper objectMapper = new ObjectMapper();

    public KnowledgeSourceService(KnowledgeSourceRepository sourceRepository,
            KnowledgeContentRepository contentRepository, KnowledgeContentService contentService,
            StorageServiceClient storageServiceClient, SourceSyncRunService runService,
            SourceSyncRunRepository runRepository, SourceSyncRunner syncRunner, KnowledgeMapper mapper) {
        this.sourceRepository = sourceRepository;
        this.contentRepository = contentRepository;
        this.contentService = contentService;
        this.storageServiceClient = storageServiceClient;
        this.runService = runService;
        this.runRepository = runRepository;
        this.syncRunner = syncRunner;
        this.mapper = mapper;
    }

    @Transactional
    public SourceResponse createSource(String tenantId, CreateSourceRequest request) {
        KnowledgeSource source = KnowledgeSource.builder()
                .tenantId(tenantId)
                .connectorKind(request.getConnectorKind())
                .name(request.getName())
                .config(request.getConfig())
                .contentType(request.getContentType() != null ? request.getContentType() : ContentType.PUBLIC_ARTICLE)
                .folderId(request.getFolderId())
                // Giai đoạn G1 -- null (client không gửi) = false, đúng
                // mặc định của entity.
                .autoPublish(Boolean.TRUE.equals(request.getAutoPublish()))
                .defaultFinEnabled(Boolean.TRUE.equals(request.getDefaultFinEnabled()))
                .defaultCopilotEnabled(Boolean.TRUE.equals(request.getDefaultCopilotEnabled()))
                .build();
        applyAutoSyncSettings(source, request.getAutoSyncEnabled(), request.getSyncIntervalMinutes());
        return mapper.toSourceResponse(sourceRepository.save(source));
    }

    @Transactional(readOnly = true)
    public List<SourceResponse> listSources(String tenantId) {
        return sourceRepository.findByTenantId(tenantId).stream()
                .map(source -> {
                    SourceResponse response = mapper.toSourceResponse(source);
                    // Giai đoạn G0.3 (§DEC-1) -- MapStruct không tự tính được,
                    // cần query riêng qua contentRepository.
                    response.setPendingChangeCount(
                            contentRepository.countByTenantIdAndSourceIdAndPendingHashIsNotNull(
                                    tenantId, source.getId()));
                    return response;
                })
                .toList();
    }

    // Giai đoạn C2 (knowledge-w1-master-execution-plan-v1.0.md, N7) -- trước
    // đây không sửa được source, gõ sai URL/tên là phải xoá tạo lại. KHÔNG
    // cho đổi contentType -- UpdateSourceRequest không có field đó (đọc
    // JSON thừa trường lạ bị Jackson bỏ qua mặc định), nhất quán luật `type`
    // của content không đổi được sau khi tạo.
    @Transactional
    public SourceResponse updateSource(String tenantId, String id, UpdateSourceRequest request) {
        KnowledgeSource source = requireSource(tenantId, id);
        if (request.getName() != null) {
            source.setName(request.getName());
        }
        if (request.getConfig() != null) {
            source.setConfig(request.getConfig());
        }
        if (Boolean.TRUE.equals(request.getClearFolder())) {
            source.setFolderId(null);
        } else if (request.getFolderId() != null) {
            source.setFolderId(request.getFolderId());
        }
        // Giai đoạn G1 -- cho phép bật/tắt sau khi tạo, không chỉ lúc tạo
        // mới (§DEC-1 không nói autoPublish là bất biến sau khi set).
        if (request.getAutoPublish() != null) {
            source.setAutoPublish(request.getAutoPublish());
        }
        if (request.getDefaultFinEnabled() != null) {
            source.setDefaultFinEnabled(request.getDefaultFinEnabled());
        }
        if (request.getDefaultCopilotEnabled() != null) {
            source.setDefaultCopilotEnabled(request.getDefaultCopilotEnabled());
        }
        applyAutoSyncSettings(source, request.getAutoSyncEnabled(), request.getSyncIntervalMinutes());
        return mapper.toSourceResponse(sourceRepository.save(source));
    }

    /**
     * Giai đoạn H1/H2 -- áp cấu hình auto-sync, dùng chung cho create và
     * update ({@code null} = không đụng tới, đúng khuôn các field khác).
     *
     * <p>Điểm dễ làm sai và là lý do hàm này tồn tại: mốc {@code nextSyncAt}
     * ĐẦU TIÊN được rải NGẪU NHIÊN trong khoảng {@code (now, now+interval)}
     * chứ không phải đúng {@code now+interval}. Bật auto-sync cho 20 nguồn
     * trong một buổi chiều mà đặt cứng thì 20 nguồn đó sẽ mãi mãi nổ cùng
     * một phút mỗi chu kỳ -- executor chỉ có 2 luồng (AsyncConfig), phần dư
     * dồn vào hàng đợi 20 và vượt là {@code TaskRejectedException}. Rải một
     * lần lúc bật là đủ, các chu kỳ sau tự giữ khoảng cách đó.
     */
    private void applyAutoSyncSettings(KnowledgeSource source, Boolean autoSyncEnabled, Integer intervalMinutes) {
        if (intervalMinutes != null) {
            if (intervalMinutes < MIN_SYNC_INTERVAL_MINUTES || intervalMinutes > MAX_SYNC_INTERVAL_MINUTES) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                        "syncIntervalMinutes phải trong khoảng " + MIN_SYNC_INTERVAL_MINUTES + ".."
                                + MAX_SYNC_INTERVAL_MINUTES + " (nhận được: " + intervalMinutes + ")");
            }
            source.setSyncIntervalMinutes(intervalMinutes);
        }

        if (autoSyncEnabled == null) {
            return;
        }
        if (!autoSyncEnabled) {
            source.setAutoSyncEnabled(false);
            // Xoá mốc kế tiếp luôn: để lại một nextSyncAt quá hạn thì lần bật
            // lại sau sẽ sync NGAY lập tức thay vì theo lịch mới.
            source.setNextSyncAt(null);
            return;
        }

        Integer effectiveInterval = source.getSyncIntervalMinutes();
        if (effectiveInterval == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Bật autoSyncEnabled phải kèm syncIntervalMinutes");
        }
        // Đang bật sẵn -> giữ nguyên mốc đã rải, không dời lịch mỗi lần người
        // dùng sửa tên nguồn (gửi lại autoSyncEnabled=true là chuyện thường).
        if (!source.isAutoSyncEnabled() || source.getNextSyncAt() == null) {
            long spreadSeconds = ThreadLocalRandom.current().nextLong(1, effectiveInterval * 60L);
            source.setNextSyncAt(LocalDateTime.now().plusSeconds(spreadSeconds));
        }
        source.setAutoSyncEnabled(true);
    }

    // Giai đoạn C3 (N8) -- trước đây chỉ sourceRepository.delete(source):
    // content sinh ra mồ côi (không đọc được connectorKind qua source đã mất
    // -> biến mất khỏi trang Sources) nhưng vẫn nằm trong AI index.
    // deleteContents=false (mặc định) giữ đúng hành vi cũ, chỉ thêm
    // orphanedContentCount để UI hỏi lại. deleteContents=true xoá content
    // QUA contentService.deleteContent() (tự bắn event -> tự xoá khỏi
    // index), không tự xoá thẳng qua repository ở đây.
    @Transactional
    public DeleteSourceResponse deleteSource(String tenantId, String id, boolean deleteContents) {
        KnowledgeSource source = requireSource(tenantId, id);
        // Giai đoạn D1 -- 1 source giờ có thể có N content (1 trang = 1 bài),
        // không còn 0..1 như trước.
        List<KnowledgeContent> existingContents = contentRepository.findByTenantIdAndSourceId(tenantId, source.getId());

        if (!deleteContents) {
            runRepository.deleteBySourceId(source.getId());
            sourceRepository.delete(source);
            return DeleteSourceResponse.builder()
                    .orphanedContentCount(existingContents.size())
                    .deletedContentCount(0)
                    .build();
        }

        for (KnowledgeContent content : existingContents) {
            contentService.deleteContent(tenantId, content.getId());
        }
        if (source.getConnectorKind() == ConnectorKind.PDF_UPLOAD) {
            deleteSourceFileIfPresent(source);
        }
        runRepository.deleteBySourceId(source.getId());
        sourceRepository.delete(source);

        return DeleteSourceResponse.builder()
                .orphanedContentCount(0)
                .deletedContentCount(existingContents.size())
                .build();
    }

    // Dọn dẹp phụ, không quan trọng bằng việc xoá source/content thành công
    // -- lỗi ở đây (file S3 đã mất từ trước, storage-service tạm không tới
    // được...) chỉ log, không rollback cả giao dịch xoá.
    private void deleteSourceFileIfPresent(KnowledgeSource source) {
        try {
            JsonNode node = objectMapper.readTree(source.getConfig());
            String fileUrl = node.path("fileUrl").asText(null);
            if (fileUrl != null && !fileUrl.isBlank()) {
                storageServiceClient.deleteFile(deriveS3KeyFromUrl(fileUrl));
            }
        } catch (Exception e) {
            log.warn("Không xoá được file S3 cho source {}: {}", source.getId(), e.getMessage());
        }
    }

    // Nghịch đảo S3Service.getFileUrl(key) bên storage-service (virtual-
    // hosted-style URL: https://<bucket>.s3.<region>.amazonaws.com/<key>) --
    // URI.getPath() đã tự giải mã phần trăm, chỉ cần bỏ dấu "/" đầu.
    private String deriveS3KeyFromUrl(String fileUrl) {
        String path = URI.create(fileUrl).getPath();
        return path.startsWith("/") ? path.substring(1) : path;
    }

    /**
     * Giai đoạn D6 (knowledge-w1-master-execution-plan-v1.0.md, §4.5 v0.1) --
     * TRẢ NGAY {@code 202 + runId}, crawl chạy nền.
     *
     * <p>Trước D, hàm này crawl đồng bộ ngay trong request HTTP (nợ N4): 1
     * trang thì còn được, 50 trang × nhịp 1s/host thì không request nào chờ
     * nổi.
     *
     * <p>Cố ý KHÔNG {@code @Transactional}: dòng {@code SourceSyncRun}
     * PENDING phải COMMIT XONG trước khi luồng async claim nó, nếu không
     * luồng async sẽ thấy 0 dòng và bỏ qua im lặng. {@code createPendingRun}
     * tự mở transaction riêng ({@code REQUIRES_NEW}) để đảm bảo điều đó.
     */
    public SyncStartedResponse startSync(String tenantId, String id, String userId) {
        KnowledgeSource source = requireSource(tenantId, id);

        // Cấu hình sai (mode lạ, maxPages vượt trần, thiếu owner/repo/branch)
        // phải lỗi 400 NGAY ở đây, lúc người dùng còn nhìn màn hình -- không
        // để nó thành 1 run FAILED mà họ phải mở lịch sử run mới thấy.
        if (source.getConnectorKind() == ConnectorKind.WEBSITE_CRAWL) {
            CrawlConfig.parse(objectMapper, source.getConfig());
        } else if (source.getConnectorKind() == ConnectorKind.GITHUB) {
            GithubConfig.parse(objectMapper, source.getConfig());
        }

        if (runService.hasActiveRun(id)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Source đang có lần sync chạy dở -- đợi xong rồi thử lại");
        }

        String runId = runService.createPendingRun(tenantId, id, userId);
        syncRunner.run(runId, tenantId, id, userId);
        return SyncStartedResponse.builder()
                .runId(runId)
                .message("Đã nhận yêu cầu đồng bộ, đang chạy nền")
                .build();
    }

    private KnowledgeSource requireSource(String tenantId, String id) {
        return sourceRepository.findByIdAndTenantId(id, tenantId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Source not found: " + id));
    }
}
