package iuh.fit.knowledgeservice.dto.response;

import iuh.fit.knowledgeservice.model.SourceSyncRunStatus;
import lombok.*;

import java.time.LocalDateTime;
import java.util.Map;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class SourceSyncRunResponse {
    private String id;
    private String sourceId;
    private SourceSyncRunStatus status;
    private int pagesFound;
    private int pagesCreated;
    private int pagesUpdated;
    private int pagesUnchanged;
    private int pagesSkipped;
    private int pagesChangedButSkipped;
    private int pagesFailed;
    private int pagesMissing;
    private int imagesFound;
    private int imagesMirrored;
    private int imagesSkipped;
    private int videosSkipped;
    private int pagesFlagged;
    private Map<String, Integer> skipReasons;
    private LocalDateTime startedAt;
    private LocalDateTime finishedAt;
    private String lastError;
    public String getLastError() {
        return lastError == null || lastError.isBlank() ? null
                : "The source could not be synchronized. Please try again or contact support.";
    }
    private String publicErrorCode;
    private String triggeredBy;
    private LocalDateTime createdAt;
}
