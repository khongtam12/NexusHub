package iuh.fit.knowledgeservice.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import iuh.fit.knowledgeservice.dto.request.CreateSourceRequest;
import iuh.fit.knowledgeservice.dto.response.SourceResponse;
import iuh.fit.knowledgeservice.dto.response.SyncResultResponse;
import iuh.fit.knowledgeservice.mapper.KnowledgeMapper;
import iuh.fit.knowledgeservice.model.*;
import iuh.fit.knowledgeservice.repository.KnowledgeContentRepository;
import iuh.fit.knowledgeservice.repository.KnowledgeSourceRepository;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.LocalDateTime;
import java.util.List;

// Epic 6 -- knowledge-epic6-external-sync-plan-v0.1.md. Trigger tay, không
// lập lịch. Extraction (PDF/website) giữ ngay trong service này -- chỉ 2
// connector_kind, ~10 dòng mỗi loại, tách class riêng không đáng lúc này.
@Service
public class KnowledgeSourceService {
    private final KnowledgeSourceRepository sourceRepository;
    private final KnowledgeContentRepository contentRepository;
    private final KnowledgeMapper mapper;
    private final ObjectMapper objectMapper = new ObjectMapper();
    private final HttpClient httpClient = HttpClient.newHttpClient();

    public KnowledgeSourceService(KnowledgeSourceRepository sourceRepository,
            KnowledgeContentRepository contentRepository, KnowledgeMapper mapper) {
        this.sourceRepository = sourceRepository;
        this.contentRepository = contentRepository;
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
                .build();
        return mapper.toSourceResponse(sourceRepository.save(source));
    }

    @Transactional(readOnly = true)
    public List<SourceResponse> listSources(String tenantId) {
        return sourceRepository.findByTenantId(tenantId).stream().map(mapper::toSourceResponse).toList();
    }

    @Transactional
    public void deleteSource(String tenantId, String id) {
        KnowledgeSource source = requireSource(tenantId, id);
        sourceRepository.delete(source);
    }

    // §1/§3 knowledge-epic6-external-sync-plan-v0.1.md: content luôn vào
    // DRAFT+PENDING_REVIEW; re-sync không ghi đè content đã PUBLISHED/ARCHIVED.
    @Transactional
    public SyncResultResponse syncSource(String tenantId, String id, String userId) {
        KnowledgeSource source = requireSource(tenantId, id);
        String title;
        String body;
        try {
            switch (source.getConnectorKind()) {
                case PDF_UPLOAD -> {
                    String fileUrl = readConfigField(source.getConfig(), "fileUrl");
                    body = extractPdfText(fetchBytesSafely(fileUrl));
                    title = source.getName();
                }
                case WEBSITE_CRAWL -> {
                    String url = readConfigField(source.getConfig(), "url");
                    byte[] html = fetchBytesSafely(url);
                    Document doc = Jsoup.parse(new ByteArrayInputStream(html), null, url);
                    body = doc.body().text();
                    title = !doc.title().isBlank() ? doc.title() : source.getName();
                }
                default -> throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                        "Connector chưa hỗ trợ ở P1: " + source.getConnectorKind()
                                + " (chỉ PDF_UPLOAD/WEBSITE_CRAWL, OAuth connector hoãn — knowledge-epic6-external-sync-plan-v0.1.md §6)");
            }
        } catch (ResponseStatusException e) {
            throw e;
        } catch (Exception e) {
            source.setSyncStatus(SourceSyncStatus.BROKEN);
            source.setLastError(e.getMessage());
            sourceRepository.save(source);
            return SyncResultResponse.builder().outcome("FAILED").message(e.getMessage()).build();
        }

        SyncResultResponse result = upsertContent(tenantId, userId, source, title, body);
        source.setSyncStatus(SourceSyncStatus.ACTIVE);
        source.setLastSyncedAt(LocalDateTime.now());
        source.setLastError(null);
        sourceRepository.save(source);
        return result;
    }

    private SyncResultResponse upsertContent(String tenantId, String userId, KnowledgeSource source, String title,
            String body) {
        var existing = contentRepository.findByTenantIdAndSourceId(tenantId, source.getId());
        if (existing.isEmpty()) {
            KnowledgeContent content = KnowledgeContent.builder()
                    .tenantId(tenantId)
                    .folderId(source.getFolderId())
                    .type(source.getContentType())
                    .title(title)
                    .body(body)
                    // B1.0 (knowledge-b1-backend-prep-plan-v0.1.md §11.5) --
                    // trước đây gán cứng PUBLIC bất kể source.getContentType(),
                    // cùng lớp lỗi create-content-modal.tsx đã có ở frontend
                    // (§2). KnowledgeSource cho phép contentType=INTERNAL_ARTICLE/
                    // SNIPPET (model KnowledgeSource, field contentType), nên
                    // đây là bug thật, không phải lý thuyết.
                    .visibility(Visibility.fromContentType(source.getContentType()))
                    .authorityLevel(AuthorityLevel.EXTERNAL_CONTRIBUTED)
                    .source(ContentSource.IMPORT)
                    .sourceId(source.getId())
                    .reviewStatus(ReviewStatus.PENDING_REVIEW)
                    .authorId(userId)
                    .build();
            KnowledgeContent saved = contentRepository.save(content);
            // syncSource() lưu lại `source` ngay sau khi gọi hàm này -- gán ở
            // đây để lastContentId được ghi cùng 1 transaction, không cần
            // save() riêng (F7 §1 mục 5).
            source.setLastContentId(saved.getId());
            return SyncResultResponse.builder().outcome("CREATED").contentId(saved.getId())
                    .message("Đã tạo bản nháp mới, cần duyệt trước khi publish").build();
        }

        KnowledgeContent content = existing.get();
        if (content.getStatus() != ContentStatus.DRAFT) {
            return SyncResultResponse.builder().outcome("SKIPPED_ALREADY_PUBLISHED").contentId(content.getId())
                    .message("Content đã " + content.getStatus() + " -- không tự ghi đè, cập nhật tay nếu cần").build();
        }
        content.setTitle(title);
        content.setBody(body);
        KnowledgeContent saved = contentRepository.save(content);
        return SyncResultResponse.builder().outcome("UPDATED").contentId(saved.getId())
                .message("Đã cập nhật bản nháp").build();
    }

    private String extractPdfText(byte[] pdfBytes) throws IOException {
        try (PDDocument document = Loader.loadPDF(pdfBytes)) {
            return new PDFTextStripper().getText(document);
        }
    }

    // Phát hiện lúc audit (2026-08-20): SsrfGuard trước đây chỉ kiểm tra URL
    // GỐC rồi giao thẳng cho Jsoup.connect().get() (mặc định tự follow
    // redirect) -- 1 URL công khai hợp lệ redirect (3xx) sang IP nội bộ sẽ
    // lọt qua hoàn toàn, vô hiệu hoá SsrfGuard. Tự follow redirect thủ công
    // ở đây, validate lại qua SsrfGuard ở MỖI hop (không chỉ hop đầu), giới
    // hạn tối đa 5 hop để không vòng lặp vô hạn. Dùng chung cho cả 2
    // connector (PDF_UPLOAD/WEBSITE_CRAWL) thay vì để Jsoup tự quản lý
    // redirect theo cách riêng của nó.
    private byte[] fetchBytesSafely(String url) throws IOException, InterruptedException {
        String currentUrl = url;
        for (int hop = 0; hop < 5; hop++) {
            SsrfGuard.assertPublicHttpUrl(currentUrl);
            HttpRequest request = HttpRequest.newBuilder(URI.create(currentUrl)).GET().build();
            HttpResponse<byte[]> response = httpClient.send(request, HttpResponse.BodyHandlers.ofByteArray());
            int status = response.statusCode();
            if (status >= 300 && status < 400) {
                String location = response.headers().firstValue("Location")
                        .orElseThrow(() -> new IOException("Redirect (HTTP " + status + ") thiếu header Location"));
                currentUrl = URI.create(currentUrl).resolve(location).toString();
                continue;
            }
            if (status >= 400) {
                throw new IOException("Tải thất bại, HTTP " + status);
            }
            return response.body();
        }
        throw new IOException("Quá nhiều redirect (>5) -- dừng lại để tránh vòng lặp/SSRF qua chuỗi redirect");
    }

    private String readConfigField(String configJson, String field) {
        try {
            JsonNode node = objectMapper.readTree(configJson);
            String value = node.path(field).asText(null);
            if (value == null || value.isBlank()) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "config thiếu field \"" + field + "\"");
            }
            return value;
        } catch (com.fasterxml.jackson.core.JsonProcessingException e) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "config không phải JSON hợp lệ");
        }
    }

    private KnowledgeSource requireSource(String tenantId, String id) {
        return sourceRepository.findByIdAndTenantId(id, tenantId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Source not found: " + id));
    }
}
