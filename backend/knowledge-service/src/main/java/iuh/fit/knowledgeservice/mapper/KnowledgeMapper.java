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

    // authorName/authorAvatarUrl KHÔNG lấy từ entity (entity chỉ có authorId
    // thô) -- KnowledgePublicContentService gắn vào sau bằng TeammateDirectory.
    // Khai báo ignore tường minh để MapStruct không cảnh báo và để người đọc
    // biết ngay đây là field điền ở tầng service.
    @Mapping(target = "authorName", ignore = true)
    @Mapping(target = "authorAvatarUrl", ignore = true)
    PublicContentResponse toPublicContentResponse(KnowledgeContent content);

    // knowledge-helpcenter-ui-polish-plan-v0.1.md §4 D36 -- BẢN RÚT GỌN cho
    // nhánh danh sách: giống hệt trên nhưng bỏ `body`. Tách thành method
    // riêng (thay vì set null trong service) để MapStruct sinh code và mọi
    // field thêm sau này tự có mặt ở cả 2 nhánh, không lệch âm thầm.
    @Mapping(target = "body", ignore = true)
    @Mapping(target = "authorName", ignore = true)
    @Mapping(target = "authorAvatarUrl", ignore = true)
    PublicContentResponse toPublicContentSummaryResponse(KnowledgeContent content);

    SourceResponse toSourceResponse(KnowledgeSource source);

    ContentVersionResponse toContentVersionResponse(KnowledgeContentVersion version);
}
