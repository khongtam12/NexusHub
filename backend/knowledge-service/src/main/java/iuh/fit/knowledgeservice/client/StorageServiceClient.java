package iuh.fit.knowledgeservice.client;

import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.RequestParam;

@FeignClient(name = "storage", url = "${storage.service.base-url}")
public interface StorageServiceClient {

    @DeleteMapping("/api/v1/storage/delete")
    void deleteFile(@RequestParam("key") String key);
}
