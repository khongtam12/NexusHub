package iuh.fit.storageservice.controller;

import iuh.fit.storageservice.service.S3Service;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import software.amazon.awssdk.services.s3.model.HeadObjectResponse;

import static org.assertj.core.api.Assertions.assertThat;
class StorageControllerTest {

    @Test
    void pdfSigningRejectsMissingWrongAndDefaultTokens() {
        var request = new StorageController.KnowledgePdfReadRequest("team-a", "knowledges/pdf/team-a/file.pdf");
        var service = org.mockito.Mockito.mock(S3Service.class);
        var controller = new StorageController(service, "internal-secret");
        assertThat(controller.createKnowledgePdfRead(null, request).getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
        assertThat(controller.createKnowledgePdfRead("wrong", request).getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
        var defaults = new StorageController(service, "desk-internal-storage-token");
        assertThat(defaults.createKnowledgePdfRead("desk-internal-storage-token", request).getStatusCode())
                .isEqualTo(HttpStatus.UNAUTHORIZED);
        org.mockito.Mockito.verifyNoInteractions(service);
    }

    @Test
    void privateChatSigningRequiresInternalAuthentication() {
        var controller = new StorageController(new FakeS3Service(null), "internal-secret");
        assertThat(controller.createPrivateChatUpload(null,
                new StorageController.PrivateChatUploadRequest("team-a", "test.png", "image/png")).getStatusCode())
                .isEqualTo(HttpStatus.UNAUTHORIZED);
        assertThat(controller.createPrivateChatRead("wrong",
                new StorageController.PrivateChatReadRequest("team-a", "anything")).getStatusCode())
                .isEqualTo(HttpStatus.UNAUTHORIZED);
        var defaultToken = new StorageController(new FakeS3Service(null), "desk-internal-storage-token");
        assertThat(defaultToken.createPrivateChatRead("desk-internal-storage-token",
                new StorageController.PrivateChatReadRequest("team-a", "anything")).getStatusCode())
                .isEqualTo(HttpStatus.UNAUTHORIZED);
    }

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
