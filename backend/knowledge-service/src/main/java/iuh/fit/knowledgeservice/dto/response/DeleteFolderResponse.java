package iuh.fit.knowledgeservice.dto.response;

import lombok.*;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class DeleteFolderResponse {
    private int deletedFolderCount;
    private int deletedContentCount;
    // Source không bị xoá theo folder -- chỉ bị gỡ liên kết (folderId về null),
    // vì folder chỉ là nơi source xếp content đồng bộ về, không sở hữu source.
    private int detachedSourceCount;
}
