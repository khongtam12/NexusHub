package iuh.fit.channelservice.dto.telegram;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import lombok.*;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
@JsonIgnoreProperties(ignoreUnknown = true)
public class TelegramChat {

    /** chat_id dùng khi gọi sendMessage để trả lời. */
    private Long id;

    /** "private" | "group" | "supergroup" | "channel". */
    private String type;
}
