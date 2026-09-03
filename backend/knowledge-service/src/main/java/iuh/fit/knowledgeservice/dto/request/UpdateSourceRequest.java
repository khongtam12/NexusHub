package iuh.fit.knowledgeservice.dto.request;

import lombok.*;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class UpdateSourceRequest {
    private String name;
    private String config;
    private String folderId;
    private Boolean clearFolder;
    private Boolean autoPublish;
    private Boolean defaultFinEnabled;
    private Boolean defaultCopilotEnabled;
    private Boolean autoSyncEnabled;
    private Integer syncIntervalMinutes;
}
