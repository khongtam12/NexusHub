package iuh.fit.storageservice.controller;

import iuh.fit.storageservice.service.S3Service;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import software.amazon.awssdk.services.s3.model.HeadObjectResponse;

import static org.assertj.core.api.Assertions.assertThat;
class StorageControllerTest {

    @Test
    void internalMetadataRejectsRequestsWithoutServiceToken() {
        FakeS3Service s3Service = new FakeS3Service(null);
        StorageController controller = new StorageController(s3Service, "internal-secret");

        var response = controller.getInternalMetadata(null, "knowledge/file.pdf");

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
        assertThat(s3Service.metadataRequested).isFalse();
    }

    @Test
    void internalMetadataReturnsTrustedObjectSizeForValidServiceToken() {
        FakeS3Service s3Service = new FakeS3Service(
                HeadObjectResponse.builder()
                        .contentLength(4096L)
                        .contentType("application/pdf")
                        .build());
        StorageController controller = new StorageController(s3Service, "internal-secret");

        var response = controller.getInternalMetadata("internal-secret", "knowledge/file.pdf");

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(response.getBody()).isEqualTo(java.util.Map.of(
                "key", "knowledge/file.pdf",
                "sizeBytes", 4096L,
                "contentType", "application/pdf"));
    }

    private static final class FakeS3Service extends S3Service {
        private final HeadObjectResponse metadata;
        private boolean metadataRequested;
        private boolean pdfRequested;

        private FakeS3Service(HeadObjectResponse metadata) {
            super(null, null);
            this.metadata = metadata;
        }

        @Override
        public HeadObjectResponse getObjectMetadata(String key) {
            metadataRequested = true;
            return metadata;
        }

        @Override
        public byte[] downloadKnowledgePdf(String key) {
            pdfRequested = true;
            return new byte[]{1, 2};
        }
    }

    @Test
    void privatePdfDownloadRequiresServiceTokenAndPdfKey() {
        FakeS3Service s3 = new FakeS3Service(null);
        StorageController controller = new StorageController(s3, "internal-secret");
        assertThat(controller.getInternalKnowledgePdf("wrong", "knowledges/old.pdf").getStatusCode())
                .isEqualTo(HttpStatus.UNAUTHORIZED);
        assertThat(controller.getInternalKnowledgePdf("internal-secret", "chat/attachments/file.pdf").getStatusCode())
                .isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(controller.getInternalKnowledgePdf("internal-secret", "knowledges/old.pdf").getStatusCode())
                .isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(s3.pdfRequested).isFalse();
        assertThat(controller.getInternalKnowledgePdf("internal-secret", "knowledges/pdf/team-a/file.pdf").getBody())
                .containsExactly(1, 2);
    }
}
