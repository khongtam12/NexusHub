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
public class ImportRowResult {
    private int rowIndex;
    private String name;
    private String email;
    private String phone;
    private String companyName;
    /** Gia tri type/status doc tu cot "type"/"status" trong CSV (co the null neu file khong co cot nay).
     * Chi duoc ap dung khi CREATE - xem javadoc class ContactImportService. */
    private String contactStatus;
    private String contactType;
    private String status;
    private String matchedContactId;
    private String matchedContactName;
    /** Gia tri hien tai cua contact da khop, dung de UI hien diff cu/moi khi chon UPDATE. */
    private String matchedContactEmail;
    private String matchedContactPhone;
    private String matchedContactCompanyName;
    /** Chi co gia tri khi status = DUPLICATE_IN_FILE: tro ve dong dau tien trong file co cung email/phone. */
    private Integer duplicateOfRowIndex;
    private List<String> errors;
}
