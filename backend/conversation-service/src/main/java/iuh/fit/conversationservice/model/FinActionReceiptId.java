package iuh.fit.conversationservice.model;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;
import java.util.UUID;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class FinActionReceiptId implements Serializable {
    private String tenantId;
    private UUID actionId;
}

