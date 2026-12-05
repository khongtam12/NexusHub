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
    @Mapping(target = "parentId", source = "parent.id")
    FolderResponse toFolderResponse(KnowledgeFolder folder);

    @Mapping(target = "hasPendingChange", expression = "java(content.getPendingHash() != null)")
    @Mapping(target = "folderId", source = "folder.id")
    @Mapping(target = "attachments", ignore = true)
    @Mapping(target = "connectorKind", ignore = true)
    ContentResponse toContentResponse(KnowledgeContent content);

    @Mapping(target = "hasPendingChange", expression = "java(content.getPendingHash() != null)")
    @Mapping(target = "folderId", source = "folder.id")
    @Mapping(target = "connectorKind", ignore = true)
    ContentSummaryResponse toContentSummaryResponse(KnowledgeContent content);

    SavedViewResponse toSavedViewResponse(KnowledgeSavedView savedView);

    @Mapping(target = "authorName", ignore = true)
    @Mapping(target = "authorAvatarUrl", ignore = true)
    @Mapping(target = "snippet", ignore = true)
    @Mapping(target = "originalFile", ignore = true)
    @Mapping(target = "attachments", ignore = true)
    @Mapping(target = "folderId", source = "folder.id")
    PublicContentResponse toPublicContentResponse(KnowledgeContent content);

    @Mapping(target = "body", ignore = true)
    @Mapping(target = "authorName", ignore = true)
    @Mapping(target = "authorAvatarUrl", ignore = true)
    @Mapping(target = "snippet", ignore = true)
    @Mapping(target = "folderId", source = "folder.id")
    PublicContentResponse toPublicContentSummaryResponse(KnowledgeContent content);

    @Mapping(target = "folderId", source = "folder.id")
    @Mapping(target = "pendingChangeCount", ignore = true)
    SourceResponse toSourceResponse(KnowledgeSource source);

    @Mapping(target = "contentId", source = "content.id")
    ContentVersionResponse toContentVersionResponse(KnowledgeContentVersion version);
}
