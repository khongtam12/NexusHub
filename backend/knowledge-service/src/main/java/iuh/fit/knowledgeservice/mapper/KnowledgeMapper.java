package iuh.fit.knowledgeservice.mapper;

import iuh.fit.knowledgeservice.dto.response.ContentResponse;
import iuh.fit.knowledgeservice.dto.response.ContentSummaryResponse;
import iuh.fit.knowledgeservice.dto.response.ContentVersionResponse;
import iuh.fit.knowledgeservice.dto.response.FolderResponse;
import iuh.fit.knowledgeservice.dto.response.PublicContentResponse;
import iuh.fit.knowledgeservice.dto.response.SavedViewResponse;
import iuh.fit.knowledgeservice.dto.response.SourceResponse;
import iuh.fit.knowledgeservice.model.KnowledgeContent;
import iuh.fit.knowledgeservice.model.KnowledgeContentVersion;
import iuh.fit.knowledgeservice.model.KnowledgeFolder;
import iuh.fit.knowledgeservice.model.KnowledgeSavedView;
import iuh.fit.knowledgeservice.model.KnowledgeSource;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

@Mapper(componentModel = "spring")
public interface KnowledgeMapper {
    FolderResponse toFolderResponse(KnowledgeFolder folder);

    // Giai đoạn G0.2/G0.3 (§DEC-1) -- boolean dẫn xuất, không lộ hash thô ra
    // API. pendingHash chỉ dùng nội bộ để so sánh (SourceContentUpserter).
    @Mapping(target = "hasPendingChange", expression = "java(content.getPendingHash() != null)")
    ContentResponse toContentResponse(KnowledgeContent content);

    @Mapping(target = "hasPendingChange", expression = "java(content.getPendingHash() != null)")
    ContentSummaryResponse toContentSummaryResponse(KnowledgeContent content);

    SavedViewResponse toSavedViewResponse(KnowledgeSavedView savedView);

    PublicContentResponse toPublicContentResponse(KnowledgeContent content);

    SourceResponse toSourceResponse(KnowledgeSource source);

    ContentVersionResponse toContentVersionResponse(KnowledgeContentVersion version);
}
