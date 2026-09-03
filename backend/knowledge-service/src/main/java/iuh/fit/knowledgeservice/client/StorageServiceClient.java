package iuh.fit.knowledgeservice.client;

import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.RequestParam;

// Giai đoạn C3 (knowledge-w1-master-execution-plan-v1.0.md, N8) -- xoá file
// PDF gốc trên S3 khi xoá source có deleteContents=true. Endpoint đã có sẵn
// (StorageController.java:41-46, storage-service) -- chỉ thêm client gọi
// tới, cùng khuôn Feign đã dùng ở client/TaxonomyServiceClient.java.
@FeignClient(name = "storage", url = "${storage.service.base-url}")
public interface StorageServiceClient {

    @DeleteMapping("/api/v1/storage/delete")
    void deleteFile(@RequestParam("key") String key);
}
