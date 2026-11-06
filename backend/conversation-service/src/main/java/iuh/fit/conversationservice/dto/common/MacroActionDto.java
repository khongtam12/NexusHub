package iuh.fit.conversationservice.dto.common;

import iuh.fit.conversationservice.model.MacroActionType;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.HashMap;
import java.util.Map;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class MacroActionDto {
    private MacroActionType type;

    @Builder.Default
    private Map<String, String> params = new HashMap<>();
}
