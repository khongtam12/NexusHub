package iuh.fit.contactservice.dto.request;

import lombok.*;

import java.util.List;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ImportCommitRow {
    private int rowIndex;
    private String name;
    private String email;
    private String phone;
    private String companyName;
    /** Chi ap dung khi decision = CREATE - bo qua hoan toan khi UPDATE (khong cho doi status/type
     * cua contact da co qua import, tranh archive/unarchive hang loat hoac bypass luong identify). */
    private String contactStatus;
    private String contactType;
    private String decision;
    private String matchedContactId;
    /** Chi dung khi decision = UPDATE: field nao duoc phep ghi de len contact da khop (vd "name", "phone", "companyName"). */
    private List<String> fieldsToUpdate;
}
