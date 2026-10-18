package iuh.fit.knowledgeservice.client;

import iuh.fit.knowledgeservice.dto.response.PresignedUrlResponse;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;

@FeignClient(name = "storage", url = "${storage.service.base-url}")
public interface StorageServiceClient {

    @DeleteMapping("/api/v1/storage/delete")
    void deleteFile(@RequestParam("key") String key);

    @GetMapping("/api/v1/storage/presigned-url")
    PresignedUrlResponse getPresignedUrl(@RequestParam("key") String key,
            @RequestParam("contentType") String contentType);

    @GetMapping("/api/v1/storage/download")
    byte[] downloadFile(@RequestParam("key") String key);
}
