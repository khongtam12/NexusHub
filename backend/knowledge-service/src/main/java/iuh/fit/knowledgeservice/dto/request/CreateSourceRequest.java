package iuh.fit.knowledgeservice.dto.request;

import iuh.fit.knowledgeservice.model.ConnectorKind;
import iuh.fit.knowledgeservice.model.ContentType;
import lombok.*;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class CreateSourceRequest {
    private ConnectorKind connectorKind;
    private String name;
    private String config;
    private ContentType contentType;
    private String folderId;
    private Boolean autoPublish;
    private Boolean defaultFinEnabled;
    private Boolean defaultCopilotEnabled;
    private Boolean autoSyncEnabled;
    private Integer syncIntervalMinutes;
}
