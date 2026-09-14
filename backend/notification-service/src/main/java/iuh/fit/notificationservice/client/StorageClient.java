package iuh.fit.notificationservice.client;

import iuh.fit.notificationservice.dto.StorageUploadResponse;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.multipart.MultipartFile;

@FeignClient(name = "storage-service-client", url = "${storage.service.base-url}")
public interface StorageClient {

    @PostMapping(value = "/api/v1/storage/upload", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    StorageUploadResponse uploadFile(
            @RequestPart("file") MultipartFile file,
            @RequestParam(value = "folder", required = false) String folder
    );
    @DeleteMapping("/api/v1/storage/delete")
    void deleteFile(@RequestParam("key") String key);

    @GetMapping(value = "/api/v1/storage/download", produces = MediaType.APPLICATION_OCTET_STREAM_VALUE)
    ResponseEntity<byte[]> downloadFile(@RequestParam("key") String key);


}
