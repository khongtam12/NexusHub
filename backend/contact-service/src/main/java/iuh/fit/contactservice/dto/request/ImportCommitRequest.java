package iuh.fit.contactservice.dto.request;

import lombok.*;

import java.util.List;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ImportCommitRequest {
    private List<ImportCommitRow> rows;
}
