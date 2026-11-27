package iuh.fit.knowledgeservice.dto.response;

import lombok.*;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class HelpCenterArticleStatsResponse {
    private String contentId;
    private String title;
    private boolean live;
    private long views;
    private long helpfulCount;
    private long notHelpfulCount;
    private Double helpfulRatio;
}
