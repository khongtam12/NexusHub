package iuh.fit.knowledgeservice.dto.response;

import iuh.fit.knowledgeservice.model.*;
import lombok.*;

import java.time.LocalDateTime;
import java.util.List;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ContentResponse {
    private String id;
    private String tenantId;
    private String folderId;
    private ContentType type;
    private String title;
    private String body;
    private ContentStatus status;
    private Visibility visibility;
    private AuthorityLevel authorityLevel;
    private boolean finEnabled;
    private boolean copilotEnabled;
    private boolean helpcenterEnabled;
    private String helpcenterEnabledBy;
    private LocalDateTime helpcenterEnabledAt;
    private String locale;
    private String translationGroupId;
    private ReviewStatus reviewStatus;
    private ContentSource source;
    private String sourceId;
    private ConnectorKind connectorKind;
    private String externalRef;
    private boolean hasPendingChange;
    private QualityReason qualityFlag;
    private String ownerId;
    private LocalDateTime effectiveFrom;
    private LocalDateTime effectiveTo;
    private String authorId;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
    private LocalDateTime publishedAt;
    @Builder.Default
    private List<MediaAttachmentResponse> attachments = List.of();
}
