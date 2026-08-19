package iuh.fit.contactservice.dto.response;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ImportPreviewResponse {
    private List<ImportRowResult> rows;
    private int newCount;
    private int duplicateCount;
    private int duplicateInFileCount;
    private int invalidCount;
}
