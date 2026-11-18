package iuh.fit.knowledgeservice.dto.response;

import lombok.*;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class HelpCenterArticleStatsResponse {
    private String contentId;
    // null khi bài đã bị xoá nhưng vẫn còn số liệu trong khoảng thời gian.
    private String title;
    // false khi bài không còn hiện trên Help Center (gỡ publish, tắt Help Center, đã xoá).
    private boolean live;
    private long views;
    private long helpfulCount;
    private long notHelpfulCount;
    // helpful / (helpful + notHelpful); null khi chưa có phiếu nào.
    private Double helpfulRatio;
}
