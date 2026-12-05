package iuh.fit.storageservice.service;

import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;
import software.amazon.awssdk.auth.credentials.AwsBasicCredentials;
import software.amazon.awssdk.auth.credentials.StaticCredentialsProvider;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.s3.presigner.S3Presigner;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class KnowledgePdfSigningTest {
    @Test
    void videoUsesSizeBoundConditionalPutAndRangeCompatibleGet() {
        try (var signer = S3Presigner.builder().region(Region.AP_SOUTHEAST_1)
                .credentialsProvider(StaticCredentialsProvider.create(AwsBasicCredentials.create("test", "test")))
                .build()) {
            var storage = new S3Service(signer, null);
            ReflectionTestUtils.setField(storage, "bucketName", "test-private-bucket");
            var key = "knowledge-attachments/v2/team-a/article-a/" + "c".repeat(64);
            var upload = storage.createKnowledgeVideoUpload("team-a", "article-a", key, 100);
            assertThat(upload.uploadUrl()).contains("X-Amz-Expires=900",
                    "X-Amz-SignedHeaders=content-length%3Bcontent-type%3Bhost%3Bif-none-match");
            assertThat(upload.requiredHeaders()).doesNotContainKey("content-length");
            assertThat(storage.createKnowledgeVideoRead("team-a", "article-a", key).url())
                    .contains("X-Amz-SignedHeaders=host", "response-content-type=video%2Fmp4",
                            "response-content-disposition=inline");
            assertThatThrownBy(() -> storage.createKnowledgeVideoRead("team-a", "wrong-article", key))
                    .isInstanceOf(IllegalArgumentException.class);
            assertThatThrownBy(() -> storage.createKnowledgeVideoUpload("team-a", "article-a", key, 201L * 1024 * 1024))
                    .isInstanceOf(IllegalArgumentException.class);
        }
    }

    @Test
    void articleAttachmentsRequireScopedSigningAndAlwaysDownload() {
        try (var signer = S3Presigner.builder().region(Region.AP_SOUTHEAST_1)
                .credentialsProvider(StaticCredentialsProvider.create(AwsBasicCredentials.create("test", "test")))
                .build()) {
            var storage = new S3Service(signer, null);
            ReflectionTestUtils.setField(storage, "bucketName", "test-private-bucket");
            var key = "knowledge-attachments/v2/team-a/article-a/" + "b".repeat(64);
            assertThat(storage.createKnowledgeAttachmentRead("team-a", "article-a", key, "report.xlsx").url())
                    .contains("/" + key, "X-Amz-Expires=300", "response-content-type=application%2Foctet-stream",
                            "response-content-disposition=attachment", "response-cache-control=private%2C%20no-store");
            assertThatThrownBy(() -> storage.createKnowledgeAttachmentRead("team-b", "article-a", key, "report.xlsx"))
                    .isInstanceOf(IllegalArgumentException.class);
            assertThatThrownBy(() -> storage.createKnowledgeAttachmentRead("team-a", "article-b", key, "report.xlsx"))
                    .isInstanceOf(IllegalArgumentException.class);
            assertThatThrownBy(() -> storage.generatePresignedUrl(key, "application/octet-stream"))
                    .isInstanceOf(IllegalArgumentException.class);
            assertThatThrownBy(() -> storage.downloadFile(key)).isInstanceOf(IllegalArgumentException.class);
            assertThatThrownBy(() -> storage.deleteFile(key)).isInstanceOf(IllegalArgumentException.class);
        }
    }

    @Test
    void articleAttachmentsOpenInlineOnlyForSafeTypes() {
        try (var signer = S3Presigner.builder().region(Region.AP_SOUTHEAST_1)
                .credentialsProvider(StaticCredentialsProvider.create(AwsBasicCredentials.create("test", "test")))
                .build()) {
            var storage = new S3Service(signer, null);
            ReflectionTestUtils.setField(storage, "bucketName", "test-private-bucket");
            var key = "knowledge-attachments/v2/team-a/article-a/" + "d".repeat(64);

            assertThat(storage.createKnowledgeAttachmentRead("team-a", "article-a", key, "guide.pdf",
                    "application/pdf", "inline").url())
                    .contains("response-content-type=application%2Fpdf",
                            "response-content-disposition=inline%3B%20filename%3D%22guide.pdf%22");
            assertThat(storage.createKnowledgeAttachmentRead("team-a", "article-a", key, "notes.txt",
                    "text/plain; charset=utf-8", "inline").url())
                    .contains("response-content-type=text%2Fplain%3B%20charset%3Dutf-8",
                            "response-content-disposition=inline");
            assertThat(storage.createKnowledgeAttachmentRead("team-a", "article-a", key, "guide.pdf",
                    "application/pdf", "attachment").url())
                    .contains("response-content-type=application%2Foctet-stream",
                            "response-content-disposition=attachment%3B%20filename%3D%22guide.pdf%22");
            // Unsafe or unknown types are downloaded however the caller asks.
            for (String unsafe : new String[]{"text/html", "image/svg+xml", "application/octet-stream", null}) {
                assertThat(storage.createKnowledgeAttachmentRead("team-a", "article-a", key, "page.bin",
                        unsafe, "inline").url())
                        .contains("response-content-type=application%2Foctet-stream",
                                "response-content-disposition=attachment");
            }
            assertThatThrownBy(() -> storage.createKnowledgeAttachmentRead("team-a", "article-a", key, "a.pdf",
                    "application/pdf", "evil")).isInstanceOf(IllegalArgumentException.class);
        }
    }

    @Test
    void originalPdfCanBeOpenedOrDownloadedWithItsName() {
        try (var signer = S3Presigner.builder().region(Region.AP_SOUTHEAST_1)
                .credentialsProvider(StaticCredentialsProvider.create(AwsBasicCredentials.create("test", "test")))
                .build()) {
            var storage = new S3Service(signer, null);
            ReflectionTestUtils.setField(storage, "bucketName", "test-private-bucket");
            var key = "knowledges/pdf/team-a/file.pdf";

            assertThat(storage.createKnowledgePdfRead("team-a", key, "attachment", "Báo cáo.pdf").url())
                    .contains("response-content-type=application%2Fpdf", "response-content-disposition=attachment",
                            "filename%2A%3DUTF-8%27%27B%25C3%25A1o%2520c%25C3%25A1o.pdf");
            assertThat(storage.createKnowledgePdfRead("team-a", key, "inline", null).url())
                    .contains("response-content-disposition=inline&");
            assertThatThrownBy(() -> storage.createKnowledgePdfRead("team-a", key, "evil", null))
                    .isInstanceOf(IllegalArgumentException.class);
        }
    }

    @Test
    void signsOnlyRasterImagesInTheRequestedTenantNamespace() {
        try (var signer = S3Presigner.builder().region(Region.AP_SOUTHEAST_1)
                .credentialsProvider(StaticCredentialsProvider.create(AwsBasicCredentials.create("test", "test")))
                .build()) {
            var storage = new S3Service(signer, null);
            ReflectionTestUtils.setField(storage, "bucketName", "test-private-bucket");
            String key = "knowledge/team-a/" + "a".repeat(64) + ".jpg";
            assertThat(storage.createKnowledgeImageReads("team-a", java.util.List.of(key)).get(key).url())
                    .contains("/" + key, "X-Amz-Expires=300", "response-content-type=image%2Fjpeg");
            assertThatThrownBy(() -> storage.createKnowledgeImageReads("team-b", java.util.List.of(key)))
                    .isInstanceOf(IllegalArgumentException.class);
            assertThatThrownBy(() -> storage.createKnowledgeImageReads("team-a",
                    java.util.List.of(key.replace(".jpg", ".svg")))).isInstanceOf(IllegalArgumentException.class);
        }
    }
    @Test
    void createsBrowserPdfGetUrlOnlyForTheWorkspaceNamespace() {
        try (var signer = S3Presigner.builder().region(Region.AP_SOUTHEAST_1)
                .credentialsProvider(StaticCredentialsProvider.create(AwsBasicCredentials.create("test", "test")))
                .build()) {
            var storage = new S3Service(signer, null);
            ReflectionTestUtils.setField(storage, "bucketName", "test-private-bucket");
            var key = "knowledges/pdf/team-a/file.pdf";

            assertThat(storage.createKnowledgePdfRead("team-a", key).url())
                    .startsWith("https://test-private-bucket.")
                    .contains("/" + key, "X-Amz-Expires=300", "X-Amz-SignedHeaders=host",
                            "response-content-type=application%2Fpdf", "response-content-disposition=inline",
                            "response-cache-control=private%2C%20no-store");
            assertThatThrownBy(() -> storage.createKnowledgePdfRead("team-b", key))
                    .isInstanceOf(IllegalArgumentException.class);
            assertThatThrownBy(() -> storage.createKnowledgePdfRead("team-a", "knowledges/legacy.pdf"))
                    .isInstanceOf(IllegalArgumentException.class);
        }
    }
}
