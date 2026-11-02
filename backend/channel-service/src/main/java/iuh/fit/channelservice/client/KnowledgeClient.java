package iuh.fit.channelservice.client;

import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestHeader;

@FeignClient(name = "knowledge-service", url = "${knowledge.service.base-url}")
public interface KnowledgeClient {
    @GetMapping("/api/v1/knowledge/media/{assetId}")
    ResponseEntity<byte[]> downloadMedia(
            @RequestHeader("X-Tenant-Id") String tenantId,
            @PathVariable("assetId") String assetId);
}
