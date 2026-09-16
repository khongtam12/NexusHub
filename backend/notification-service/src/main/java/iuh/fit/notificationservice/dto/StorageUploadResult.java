package iuh.fit.notificationservice.dto;

import lombok.AllArgsConstructor;
import lombok.Data;

@Data
@AllArgsConstructor
public  class StorageUploadResult {
    private String id;
    private String url;
    private String fileName;
}
