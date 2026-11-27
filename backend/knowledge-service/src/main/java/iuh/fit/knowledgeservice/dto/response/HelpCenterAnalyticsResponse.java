package iuh.fit.knowledgeservice.dto.response;

import lombok.*;

import java.util.List;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class HelpCenterAnalyticsResponse {
    private long totalViews;
    private long totalHelpful;
    private long totalNotHelpful;
    private Double helpfulRatio;
    private List<HelpCenterArticleStatsResponse> articles;
}
