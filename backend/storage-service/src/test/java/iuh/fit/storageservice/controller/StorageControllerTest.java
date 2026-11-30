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
                new StorageController.PrivateChatUploadRequest("team-a", "test.png", "image/png", null)).getStatusCode())
                .isEqualTo(HttpStatus.UNAUTHORIZED);
        assertThat(controller.createPrivateChatRead("wrong",
                new StorageController.PrivateChatReadRequest("team-a", "anything", null, null, null, null, null)).getStatusCode())
                .isEqualTo(HttpStatus.UNAUTHORIZED);
        var defaultToken = new StorageController(new FakeS3Service(null), "desk-internal-storage-token");
        assertThat(defaultToken.createPrivateChatRead("desk-internal-storage-token",
                new StorageController.PrivateChatReadRequest("team-a", "anything", null, null, null, null, null)).getStatusCode())
                .isEqualTo(HttpStatus.UNAUTHORIZED);
    }

    @Test
    void emailUploadsUseTheGatewayTenantAndKnownPurposes() {
        var service = org.mockito.Mockito.mock(S3Service.class);
        var controller = new StorageController(service, "internal-secret");
        var reply = new StorageController.EmailUploadRequest("reply", "a.pdf", "application/pdf", 10L);

        assertThat(controller.createEmailUpload(null, reply).getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(controller.createEmailUpload("team-a",
                new StorageController.EmailUploadRequest("attachment", "a.pdf", "application/pdf", 10L))
                .getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(new StorageController(service, "desk-internal-storage-token").createEmailUpload("team-a", reply)
                .getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        org.mockito.Mockito.verifyNoInteractions(service);

        assertThat(controller.createEmailUpload("team-a", reply).getStatusCode()).isEqualTo(HttpStatus.OK);
        org.mockito.Mockito.verify(service).createPrivateEmailUpload("team-a",
                iuh.fit.storageservice.service.ClientUploadKey.EmailArea.OUTBOUND, "a.pdf", "application/pdf", 10L);
        controller.createEmailUpload("team-a",
                new StorageController.EmailUploadRequest("template", "a.png", "image/png", 10L));
        org.mockito.Mockito.verify(service).createPrivateEmailUpload("team-a",
                iuh.fit.storageservice.service.ClientUploadKey.EmailArea.TEMPLATES, "a.png", "image/png", 10L);
    }

    @Test
    void internalEmailFileStoreRequiresTokenAndServerArea() throws Exception {
        var service = org.mockito.Mockito.mock(S3Service.class);
        var controller = new StorageController(service, "internal-secret");
        var file = new org.springframework.mock.web.MockMultipartFile("file", "a.pdf", "application/pdf", new byte[]{1});

        assertThat(controller.storeEmailFile("wrong", "team-a", "attachment", file).getStatusCode())
                .isEqualTo(HttpStatus.UNAUTHORIZED);
        assertThat(controller.storeEmailFile("internal-secret", "team-a", "reply", file).getStatusCode())
                .isEqualTo(HttpStatus.BAD_REQUEST);
        org.mockito.Mockito.verifyNoInteractions(service);

        controller.storeEmailFile("internal-secret", "team-a", "raw", file);
        org.mockito.Mockito.verify(service).storePrivateEmailFile("team-a",
                iuh.fit.storageservice.service.ClientUploadKey.EmailArea.RAW, "a.pdf", "application/pdf", new byte[]{1});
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
        private boolean chatObjectRequested;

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
        public PrivateChatObject downloadPrivateChatObject(String tenantId, String key, boolean legacy) {
            chatObjectRequested = true;
            if (key.contains("missing")) {
                throw (software.amazon.awssdk.services.s3.model.S3Exception)
                        software.amazon.awssdk.services.s3.model.S3Exception.builder().statusCode(404).build();
            }
            if (!key.startsWith("chat/attachments/v2/" + tenantId + "/")) {
                throw new IllegalArgumentException("Invalid workspace chat attachment key");
            }
            return new PrivateChatObject(new byte[]{7, 8}, "audio/ogg");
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

    @Test
    void chatObjectDownloadRequiresSigningTokenAndTenantKey() {
        FakeS3Service s3 = new FakeS3Service(null);
        StorageController controller = new StorageController(s3, "internal-secret");
        String key = "chat/attachments/v2/team-a/123e4567-e89b-12d3-a456-426614174000_voice.ogg";

        assertThat(controller.getPrivateChatObject(null, "team-a", key, false).getStatusCode())
                .isEqualTo(HttpStatus.UNAUTHORIZED);
        assertThat(new StorageController(s3, "desk-internal-storage-token")
                .getPrivateChatObject("desk-internal-storage-token", "team-a", key, false).getStatusCode())
                .isEqualTo(HttpStatus.UNAUTHORIZED);
        assertThat(s3.chatObjectRequested).isFalse();

        assertThat(controller.getPrivateChatObject("internal-secret", "team-b", key, false).getStatusCode())
                .isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(controller.getPrivateChatObject("internal-secret", "team-a",
                "chat/attachments/v2/team-a/missing.ogg", false).getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);

        var ok = controller.getPrivateChatObject("internal-secret", "team-a", key, false);
        assertThat(ok.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(ok.getHeaders().getContentType()).hasToString("audio/ogg");
        assertThat(ok.getHeaders().getCacheControl()).isEqualTo("no-store");
        assertThat(ok.getBody()).containsExactly(7, 8);
    }

    @Test
    void chatReadPassesOptionsAndRejectsInvalidRequests() {
        var service = org.mockito.Mockito.mock(S3Service.class);
        var controller = new StorageController(service, "internal-secret");
        String key = "telegram/team-a/c/m/123e4567-e89b-12d3-a456-426614174000.jpg";
        var request = new StorageController.PrivateChatReadRequest("team-a", key, "image/jpeg", "a.jpg",
                "inline", 600, true);
        org.mockito.Mockito.when(service.createPrivateChatRead("team-a", key,
                        new S3Service.PrivateChatReadOptions("image/jpeg", "a.jpg", "inline", 600, true)))
                .thenReturn(new S3Service.PrivateChatRead("https://signed", java.time.Instant.EPOCH));

        assertThat(controller.createPrivateChatRead("internal-secret", request).getBody().url())
                .isEqualTo("https://signed");

        org.mockito.Mockito.when(service.createPrivateChatRead(org.mockito.ArgumentMatchers.eq("team-b"),
                org.mockito.ArgumentMatchers.anyString(), org.mockito.ArgumentMatchers.any()))
                .thenThrow(new IllegalArgumentException("bad key"));
        assertThat(controller.createPrivateChatRead("internal-secret",
                new StorageController.PrivateChatReadRequest("team-b", key, null, null, null, null, null))
                .getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
    }
}
