package iuh.fit.conversationservice.mapper;

import iuh.fit.conversationservice.dto.response.MacroResponse;
import iuh.fit.conversationservice.model.Macro;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;

@Component
public class MacroMapper {

    public MacroResponse toResponse(Macro macro) {
        return MacroResponse.builder()
                .id(macro.getId())
                .name(macro.getName())
                .body(macro.getBody())
                .visibility(macro.getVisibility())
                .ownerId(macro.getOwnerId())
                .actions(macro.getActions() == null ? List.of() : List.copyOf(macro.getActions()))
                .inboxIds(macro.getInboxIds() == null ? List.of() : new ArrayList<>(macro.getInboxIds()))
                .usageCount(macro.getUsageCount())
                .lastUsedAt(macro.getLastUsedAt())
                .createdBy(macro.getCreatedBy())
                .updatedBy(macro.getUpdatedBy())
                .createdAt(macro.getCreatedAt())
                .updatedAt(macro.getUpdatedAt())
                .build();
    }
}
