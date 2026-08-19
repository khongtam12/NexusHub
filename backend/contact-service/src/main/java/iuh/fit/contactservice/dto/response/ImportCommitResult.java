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
public class ImportCommitResult {
    private int created;
    private int updated;
    private int skipped;
    private int failed;
    private List<ImportRowError> errors;
}
