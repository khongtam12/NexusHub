package iuh.fit.contactservice.dto.request;

import lombok.*;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class CreateContactNoteRequest {
    private String authorId;
    private String content;
}
