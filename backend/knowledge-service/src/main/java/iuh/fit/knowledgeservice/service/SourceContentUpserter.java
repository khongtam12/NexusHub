package iuh.fit.knowledgeservice.service;

import iuh.fit.knowledgeservice.dto.request.UpdateContentRequest;
import iuh.fit.knowledgeservice.model.*;
import iuh.fit.knowledgeservice.repository.KnowledgeContentRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/**
 * Giai đoạn D (knowledge-w1-master-execution-plan-v1.0.md) -- upsert nội
 * dung của MỘT trang crawl được. Bean riêng, transaction ngắn theo từng
 * trang: {@code SourceSyncRunner} là {@code @Async} nên không thể tự mình
 * mở transaction (bẫy self-invocation), và ôm 1 transaction dài suốt 200
 * trang là cách chắc chắn làm cạn connection pool.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class SourceContentUpserter {

    private final KnowledgeContentRepository contentRepository;
    private final KnowledgeContentService contentService;

    public enum PageOutcome {
        CREATED,
        UPDATED,
        SKIPPED_UNCHANGED,
        SKIPPED_ALREADY_PUBLISHED
    }

    /**
     * @param isSeedUrl {@code true} khi {@code externalRef} trùng đúng URL đã
     *                  cấu hình cho source ({@code config.url}) -- chỉ trang
     *                  này mới được phép backfill bản legacy, xem javadoc bên
     *                  dưới. CỐ Ý không dùng "trang xử lý đầu tiên trong vòng
     *                  lặp" (bug tìm thấy 2026-08-30): với {@code SITEMAP},
     *                  seed không hề nằm trong {@code discovery.pages()} nên
     *                  "trang đầu" có thể là BẤT KỲ URL nào trong sitemap;
     *                  với {@code CRAWL} có {@code includePatterns} lọc
     *                  seed ra, trang kế tiếp sẽ vô tình thừa kế quyền
     *                  backfill của 1 trang không liên quan. So theo URL thật
     *                  loại bỏ hoàn toàn phụ thuộc vào thứ tự.
     */
    @Transactional
    public PageOutcome upsertPage(String tenantId, String userId, KnowledgeSource source,
            String externalRef, String title, String body, boolean isSeedUrl) {
        return upsertPage(tenantId, userId, source, externalRef, title, body, isSeedUrl, sha256(body));
    }

    /**
     * Giai đoạn B4 (knowledge-b4-github-connector-plan-v0.1.md, D5/D6) --
     * overload nhận HASH LÀM SẴN thay vì tự tính {@code sha256(body)}. Dành
     * cho connector đã có sẵn 1 mã định danh thay đổi đáng tin cậy từ chính
     * API nguồn (vd. blob SHA của Git) -- so được với {@code externalHash}
     * đã lưu MÀ KHÔNG CẦN tải nội dung về trước (xem {@link #isUnchanged}).
     * Bản 7-tham số ở trên chỉ là lối gọi thuận tiện, hành vi giữ nguyên
     * 100% cho {@code PdfUploadConnector}/{@code WebsiteCrawlConnector}.
     */
    @Transactional
    public PageOutcome upsertPage(String tenantId, String userId, KnowledgeSource source,
            String externalRef, String title, String body, boolean isSeedUrl, String hash) {
        Optional<KnowledgeContent> found =
                contentRepository.findByTenantIdAndSourceIdAndExternalRef(tenantId, source.getId(), externalRef);

        // ---- LUẬT BACKFILL DỮ LIỆU CŨ (§4.1 v0.1, RỦI RO #1) ----
        // Content import TRƯỚC Giai đoạn D có external_ref = NULL. Nếu chỉ
        // tra theo external_ref, lần sync đầu sau nâng cấp sẽ KHÔNG thấy nó
        // và tạo bản TRÙNG -- đúng rủi ro #1 mà tài liệu cảnh báo. Nhận nuôi
        // bản cũ nhất đó và gán external_ref cho nó.
        //
        // Chỉ áp dụng cho trang khớp đúng URL seed: source cũ chỉ có tối đa 1
        // content, và chính seed là URL đã tạo ra content đó từ đầu -- cho
        // trang khác cùng nhận nuôi sẽ ghi nhầm nội dung không liên quan lên
        // bản ghi legacy.
        boolean backfilled = false;
        if (found.isEmpty() && isSeedUrl) {
            found = contentRepository
                    .findFirstByTenantIdAndSourceIdAndExternalRefIsNullOrderByCreatedAtAsc(tenantId, source.getId());
            backfilled = found.isPresent();
            if (backfilled) {
                log.info("Backfill external_ref cho content legacy {} của source {} -> {}",
                        found.get().getId(), source.getId(), externalRef);
            }
        }

        if (found.isEmpty()) {
            // Giai đoạn G1/G2 -- nguồn autoPublish=true đi thẳng qua
            // KnowledgeContentService.createAutoPublished() (PUBLISHED +
            // fin/copilot theo default của source + bắn event đồng bộ chỉ
            // mục). KHÔNG tự contentRepository.save() với status PUBLISHED
            // ở đây -- đúng ràng buộc bắt buộc của G1/G2 trong kế hoạch.
            if (source.isAutoPublish()) {
                contentService.createAutoPublished(tenantId, userId, source, externalRef, hash, title, body);
                return PageOutcome.CREATED;
            }
            KnowledgeContent content = KnowledgeContent.builder()
                    .tenantId(tenantId)
                    .folderId(source.getFolderId())
                    .type(source.getContentType())
                    .title(title)
                    .body(body)
                    // B1.0 -- visibility suy từ contentType của source, không
                    // gán cứng PUBLIC.
                    .visibility(Visibility.fromContentType(source.getContentType()))
                    .authorityLevel(AuthorityLevel.EXTERNAL_CONTRIBUTED)
                    .source(ContentSource.IMPORT)
                    .sourceId(source.getId())
                    .externalRef(externalRef)
                    .externalHash(hash)
                    .reviewStatus(ReviewStatus.PENDING_REVIEW)
                    .authorId(userId)
                    .build();
            contentRepository.save(content);
            return PageOutcome.CREATED;
        }

        KnowledgeContent content = found.get();

        // Bản legacy PHẢI được ghi external_ref ngay, kể cả khi nhánh bên
        // dưới quyết định không cập nhật nội dung (đã PUBLISHED). Bỏ qua
        // bước này thì lần sync sau lại không tìm thấy nó -> vẫn tạo bản
        // trùng, tức là backfill coi như chưa từng xảy ra.
        if (backfilled) {
            content.setExternalRef(externalRef);
        }

        // Trang không đổi -> không update, KHÔNG bắn event, không re-index
        // (§4.4 v0.1). Đây là nhánh khiến auto-sync khả thi về chi phí.
        // Bản legacy có external_hash = null nên không bao giờ khớp ở đây,
        // luôn đi tiếp xuống dưới -- đúng ý đồ.
        if (!backfilled && hash.equals(content.getExternalHash())) {
            // G0.2 -- site quay lại khớp đúng bản đang publish (revert, hoặc
            // trước đó lệch tạm thời): hết lệch thật, không còn gì để báo.
            if (content.getPendingHash() != null) {
                content.setPendingHash(null);
                contentRepository.save(content);
            }
            return PageOutcome.SKIPPED_UNCHANGED;
        }

        // Luật v1 giữ nguyên ở Giai đoạn D: không tự ghi đè bản đã publish.
        // Giai đoạn G2 nới lệ này CHỈ khi source bật autoPublish -- đi qua
        // KnowledgeContentService.updateContent() (không phải
        // contentRepository.save() thẳng) để version snapshot + đồng bộ chỉ
        // mục đều chạy đúng, giống mọi lối ghi khác trong service đó.
        //
        // Cố ý KHÔNG đụng finEnabled/copilotEnabled ở đây (để null trong
        // UpdateContentRequest, khuôn "field != null mới áp dụng" giữ
        // nguyên giá trị hiện tại) -- người dùng có thể đã tự đổi 2 cờ này
        // tay sau khi content được tạo, G chỉ chịu trách nhiệm đồng bộ
        // title/body theo site nguồn, không phải quyết định lại có nên vào
        // Fin/Copilot hay không mỗi lần site đổi 1 chữ.
        if (content.getStatus() != ContentStatus.DRAFT) {
            if (source.isAutoPublish()) {
                content.setExternalHash(hash);
                content.setPendingHash(null);
                if (backfilled) {
                    content.setExternalRef(externalRef);
                }
                contentRepository.save(content);
                contentService.updateContent(tenantId, content.getId(),
                        UpdateContentRequest.builder().title(title).body(body).build(), userId);
                return PageOutcome.UPDATED;
            }
            // G0.2 -- không tự ghi đè (luật v1), nhưng ghi lại hash MỚI để UI
            // báo "trang đã đổi trên nguồn" (§DEC-1, quyết BỎ G ngày
            // 2026-08-30: không có ai/nhịp duyệt cụ thể).
            content.setPendingHash(hash);
            contentRepository.save(content);
            return PageOutcome.SKIPPED_ALREADY_PUBLISHED;
        }

        content.setTitle(title);
        content.setBody(body);
        content.setExternalRef(externalRef);
        content.setExternalHash(hash);
        contentRepository.save(content);
        return PageOutcome.UPDATED;
    }

    /**
     * Trang có trong DB nhưng lần crawl này không thấy nữa (§4.4 v0.1).
     * Mặc định CHỈ ĐẾM, không đụng dữ liệu: một lần crawl hỏng giữa chừng
     * (site đổi cấu trúc, bị rate-limit) không được phép xoá nội dung thật.
     *
     * @return số trang biến mất (đã archive nếu {@code pruneMissing}).
     */
    @Transactional
    public int handleMissingPages(String tenantId, String sourceId, Set<String> seenRefs, boolean pruneMissing) {
        List<KnowledgeContent> existing = contentRepository.findByTenantIdAndSourceId(tenantId, sourceId);
        List<KnowledgeContent> missing = existing.stream()
                .filter(c -> c.getExternalRef() != null)
                .filter(c -> !seenRefs.contains(c.getExternalRef()))
                .filter(c -> c.getStatus() != ContentStatus.ARCHIVED)
                .toList();

        if (pruneMissing) {
            for (KnowledgeContent content : missing) {
                // Đi qua service để tự bắn event -> tự xoá khỏi chỉ mục AI.
                // KHÔNG set status rồi save thẳng repository (lỗi lớp B0-A).
                contentService.archiveContent(tenantId, content.getId());
            }
        }
        return missing.size();
    }

    /**
     * Giai đoạn B4 (D5) -- true nếu ĐÃ có content khớp {@code externalRef}
     * VÀ hash không đổi. Dùng để connector API-based (GitHub, sau này
     * Drive) bỏ qua HẲN việc tải nội dung khi nguồn báo trước "không đổi"
     * (blob SHA của Git, {@code modifiedTime} của Drive...), không phải đợi
     * tải xong rồi mới biết như crawl phải làm.
     *
     * <p>Read-only, không transaction ghi -- không dùng lại được logic
     * backfill của {@link #upsertPage}: content legacy ({@code
     * externalRef=null}) không có hash để so, nên coi như "đã đổi" (trả
     * false), đi tiếp vào {@code upsertPage} như bình thường.
     */
    @Transactional(readOnly = true)
    public boolean isUnchanged(String tenantId, String sourceId, String externalRef, String hash) {
        return contentRepository.findByTenantIdAndSourceIdAndExternalRef(tenantId, sourceId, externalRef)
                .map(content -> hash.equals(content.getExternalHash()))
                .orElse(false);
    }

    static String sha256(String value) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(digest.digest(value.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            // SHA-256 là thuật toán bắt buộc có trong mọi JVM -- không thể xảy ra.
            throw new IllegalStateException("SHA-256 không khả dụng", e);
        }
    }
}
