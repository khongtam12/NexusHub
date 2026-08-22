package iuh.fit.knowledgeservice.dto.request;

import lombok.*;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class CreateTranslationRequest {
    // Không validate whitelist locale ở P1 (knowledge-api-contract-v0.1.md §3
    // -- để mở, không giới hạn 45 ngôn ngữ như Intercom cho tới khi cần).
    private String locale;
    private String title;
    private String body;
}
