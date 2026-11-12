package iuh.fit.channelservice.dto.response;

import java.util.List;

public record TelegramBrandSyncResponse(
        String brandId,
        String brandName,
        boolean nameUpdated,
        boolean photoUpdated,
        String photoSkippedReason,
        List<String> errors) {
}
