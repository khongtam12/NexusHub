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

    @Transactional
    public PageOutcome upsertPage(String tenantId, String userId, KnowledgeSource source,
            String externalRef, String title, String body, boolean isSeedUrl) {
        return upsertPage(tenantId, userId, source, externalRef, title, body, isSeedUrl, sha256(body));
    }

    @Transactional
    public PageOutcome upsertPage(String tenantId, String userId, KnowledgeSource source,
            String externalRef, String title, String body, boolean isSeedUrl, String hash) {
        Optional<KnowledgeContent> found =
                contentRepository.findByTenantIdAndSourceIdAndExternalRef(tenantId, source.getId(), externalRef);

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
            if (source.isAutoPublish()) {
                contentService.createAutoPublished(tenantId, userId, source, externalRef, hash, title, body);
                return PageOutcome.CREATED;
            }
            KnowledgeContent content = KnowledgeContent.builder()
                    .tenantId(tenantId)
                    .folder(source.getFolder())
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
                    .build();
            contentRepository.save(content);
            return PageOutcome.CREATED;
        }

        KnowledgeContent content = found.get();

        if (backfilled) {
            content.setExternalRef(externalRef);
        }

        if (!backfilled && hash.equals(content.getExternalHash())) {
            if (content.getPendingHash() != null) {
                content.setPendingHash(null);
                contentRepository.save(content);
            }
            return PageOutcome.SKIPPED_UNCHANGED;
        }

        // Bài đã bị archive: tôn trọng quyết định của người dùng, không ghi đè. Trước đây nhánh
        // auto-publish gọi updateContent lên bài archived -> 409 -> trang bị tính lỗi ở mọi lần sync.
        if (content.getStatus() == ContentStatus.ARCHIVED) {
            if (backfilled) {
                contentRepository.save(content);
            }
            return PageOutcome.SKIPPED_ALREADY_PUBLISHED;
        }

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
                contentService.archiveContent(tenantId, content.getId());
            }
        }
        return missing.size();
    }

    @Transactional(readOnly = true)
    public boolean isUnchanged(String tenantId, String sourceId, String externalRef, String hash) {
        return contentRepository.findByTenantIdAndSourceIdAndExternalRef(tenantId, sourceId, externalRef)
                .map(content -> hash.equals(content.getExternalHash()))
                .orElse(false);
    }

    @Transactional(readOnly = true)
    public Optional<String> findContentId(String tenantId, String sourceId, String externalRef) {
        return contentRepository.findByTenantIdAndSourceIdAndExternalRef(tenantId, sourceId, externalRef)
                .map(KnowledgeContent::getId);
    }

    public static String sha256(String value) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(digest.digest(value.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 không khả dụng", e);
        }
    }
}
