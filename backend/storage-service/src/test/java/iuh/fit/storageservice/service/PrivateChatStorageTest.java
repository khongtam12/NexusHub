package iuh.fit.storageservice.service;

import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;
import software.amazon.awssdk.auth.credentials.AwsBasicCredentials;
import software.amazon.awssdk.auth.credentials.StaticCredentialsProvider;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.s3.presigner.S3Presigner;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class PrivateChatStorageTest {
    @Test
    void signsConditionalPutAndSeparateGetWithoutCallingS3() {
        try (var signer = S3Presigner.builder().region(Region.AP_SOUTHEAST_1)
                .credentialsProvider(StaticCredentialsProvider.create(AwsBasicCredentials.create("test", "test")))
                .build()) {
            var storage = new S3Service(signer, null);
            ReflectionTestUtils.setField(storage, "bucketName", "test-private-bucket");

            var upload = storage.createPrivateChatUpload("team-a", "my diagram.png", "image/png");
            assertThat(upload.key()).startsWith("chat/attachments/v2/team-a/").endsWith("_my_diagram.png");
            assertThat(upload.requiredHeaders().entrySet())
                    .anyMatch(e -> e.getKey().equalsIgnoreCase("if-none-match") && e.getValue().equals(List.of("*")))
                    .anyMatch(e -> e.getKey().equalsIgnoreCase("content-type") && e.getValue().equals(List.of("image/png")))
                    .noneMatch(e -> e.getKey().equalsIgnoreCase("host"));
            assertThat(upload.uploadUrl()).contains("X-Amz-Expires=300");

            var read = storage.createPrivateChatRead("team-a", upload.key());
            assertThat(read.url()).contains("X-Amz-Expires=300").doesNotContain("if-none-match");
            assertThatThrownBy(() -> storage.createPrivateChatRead("team-b", upload.key()))
                    .isInstanceOf(IllegalArgumentException.class);
            assertThatThrownBy(() -> storage.createPrivateChatRead("team-a", "chat/attachments/legacy.png"))
                    .isInstanceOf(IllegalArgumentException.class);
            assertThatThrownBy(() -> storage.generatePresignedUrl(upload.key(), "image/png"))
                    .isInstanceOf(IllegalArgumentException.class);
            assertThatThrownBy(() -> storage.deleteFile(upload.key()))
                    .isInstanceOf(IllegalArgumentException.class);
            assertThatThrownBy(() -> storage.downloadFile(upload.key()))
                    .isInstanceOf(IllegalArgumentException.class);
            assertThatThrownBy(() -> ClientUploadKey.forClient("chat/attachments/v2/team-a", "a.png", "team-a"))
                    .isInstanceOf(IllegalArgumentException.class);
        }
    }
}
