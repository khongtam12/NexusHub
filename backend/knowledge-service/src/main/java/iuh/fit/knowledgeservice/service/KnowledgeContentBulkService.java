package iuh.fit.knowledgeservice.service;

import iuh.fit.knowledgeservice.dto.request.BulkContentActionRequest;
import iuh.fit.knowledgeservice.dto.request.UpdateContentRequest;
import iuh.fit.knowledgeservice.dto.response.BulkActionResult;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.util.ArrayList;
import java.util.List;

@Service
public class KnowledgeContentBulkService {
    private final KnowledgeContentService contentService;

    public KnowledgeContentBulkService(KnowledgeContentService contentService) {
        this.contentService = contentService;
    }

    public BulkActionResult execute(String tenantId, String userId, BulkContentActionRequest request) {
        if (request.getAction() == null || request.getIds() == null || request.getIds().isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "action and ids are required");
        }
        if (request.getAction() == iuh.fit.knowledgeservice.dto.request.BulkActionType.MOVE
                && (request.getTargetFolderId() == null || request.getTargetFolderId().isBlank())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "targetFolderId is required for MOVE");
        }
        boolean isChannelAction = request.getAction() == iuh.fit.knowledgeservice.dto.request.BulkActionType.SET_FIN_ENABLED
                || request.getAction() == iuh.fit.knowledgeservice.dto.request.BulkActionType.SET_COPILOT_ENABLED
                || request.getAction() == iuh.fit.knowledgeservice.dto.request.BulkActionType.SET_HELPCENTER_ENABLED;
        if (isChannelAction && request.getChannelValue() == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "channelValue is required for " + request.getAction());
        }

        List<String> succeeded = new ArrayList<>();
        List<BulkActionResult.FailedItem> failed = new ArrayList<>();

        for (String id : request.getIds()) {
            try {
                switch (request.getAction()) {
                    case PUBLISH -> contentService.publishContent(tenantId, id, userId);
                    case ARCHIVE -> contentService.archiveContent(tenantId, id);
                    case DELETE -> contentService.deleteContent(tenantId, id);
                    case MOVE -> contentService.changeFolder(tenantId, id, request.getTargetFolderId());
                    case SET_FIN_ENABLED -> contentService.updateContent(tenantId, id,
                            UpdateContentRequest.builder().finEnabled(request.getChannelValue()).build(), userId);
                    case SET_COPILOT_ENABLED -> contentService.updateContent(tenantId, id,
                            UpdateContentRequest.builder().copilotEnabled(request.getChannelValue()).build(), userId);
                    case SET_HELPCENTER_ENABLED -> contentService.updateContent(tenantId, id,
                            UpdateContentRequest.builder().helpcenterEnabled(request.getChannelValue()).build(), userId);
                }
                succeeded.add(id);
            } catch (ResponseStatusException e) {
                failed.add(BulkActionResult.FailedItem.builder()
                        .id(id)
                        .reason(e.getReason() != null ? e.getReason() : e.getMessage())
                        .build());
            } catch (Exception e) {
                failed.add(BulkActionResult.FailedItem.builder().id(id).reason(e.getMessage()).build());
            }
        }

        return BulkActionResult.builder().succeeded(succeeded).failed(failed).build();
    }
}
