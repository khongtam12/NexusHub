package iuh.fit.knowledgeservice.mapper;

import iuh.fit.knowledgeservice.dto.response.ContentResponse;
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

@Mapper(componentModel = "spring")
public interface KnowledgeMapper {
    FolderResponse toFolderResponse(KnowledgeFolder folder);

    ContentResponse toContentResponse(KnowledgeContent content);

    SavedViewResponse toSavedViewResponse(KnowledgeSavedView savedView);

    PublicContentResponse toPublicContentResponse(KnowledgeContent content);

    SourceResponse toSourceResponse(KnowledgeSource source);

    ContentVersionResponse toContentVersionResponse(KnowledgeContentVersion version);
}
