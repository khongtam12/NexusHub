package iuh.fit.knowledgeservice.dto.response;

import lombok.*;

import java.time.LocalDateTime;

// Epic 5.2 (Help Center) -- CHỈ field an toàn hiển thị công khai. Cố ý
// không dùng chung ContentResponse: field như authorId/reviewStatus/source
// không nên lộ ra khách vãng lai, và giữ 2 DTO riêng khiến việc thêm field
// nội bộ vào ContentResponse sau này không vô tình rò rỉ qua đây.
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class PublicContentResponse {
    private String id;
    private String folderId;
    private String title;
    // knowledge-helpcenter-ui-polish-plan-v0.1.md §4 D36 -- CHỈ có ở endpoint
    // chi tiết. Nhánh danh sách trả null (toPublicContentSummaryResponse):
    // sau khi thiết kế lại, cả trang chủ lẫn trang category đều không hiện
    // đoạn trích nữa, kéo toàn văn mọi bài về chỉ để vứt đi là lãng phí.
    private String body;
    private String locale;
    private String translationGroupId;
    private LocalDateTime publishedAt;
    // D29 -- dòng "Updated <thời gian tương đối>" ở trang bài viết lấy từ đây,
    // KHÔNG phải publishedAt (publishedAt không đổi khi sửa bài).
    private LocalDateTime updatedAt;
    // D26/D28 -- byline "Written by ...". Đây là TÊN ĐÃ QUY ĐỔI, không phải
    // authorId: id nội bộ và email TUYỆT ĐỐI không đi ra route public. null
    // khi không tra được (membership-service lỗi, hoặc tác giả đã rời
    // workspace) -- UI phải ẩn dòng byline, không hiện chỗ trống.
    private String authorName;
    private String authorAvatarUrl;
}
