package iuh.fit.knowledgeservice.dto.response;

import iuh.fit.knowledgeservice.model.ConnectorKind;
import iuh.fit.knowledgeservice.model.ContentType;
import iuh.fit.knowledgeservice.model.SourceSyncStatus;
import lombok.*;

import java.time.LocalDateTime;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class SourceResponse {
    private String id;
    private String tenantId;
    private ConnectorKind connectorKind;
    private String name;
    private String config;
    private ContentType contentType;
    private SourceSyncStatus syncStatus;
    private LocalDateTime lastSyncedAt;
    private String lastError;
    public String getLastError() {
        return lastError == null || lastError.isBlank() ? null
                : "The source could not be synchronized. Please try again or contact support.";
    }
    private String publicErrorCode;
    private LocalDateTime createdAt;
    private String folderId;
    private String lastContentId;
    private boolean autoPublish;
    private boolean defaultFinEnabled;
    private boolean defaultCopilotEnabled;
    private boolean autoSyncEnabled;
    private Integer syncIntervalMinutes;
    private LocalDateTime nextSyncAt;
    private long pendingChangeCount;
}
