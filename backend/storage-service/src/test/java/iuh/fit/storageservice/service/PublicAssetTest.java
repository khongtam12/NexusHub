package iuh.fit.storageservice.service;

import iuh.fit.storageservice.controller.PublicAssetController;
import iuh.fit.storageservice.controller.PublicAssetUrls;
import iuh.fit.storageservice.controller.StorageController;
import iuh.fit.storageservice.service.ClientUploadKey.PublicAssetKind;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.test.util.ReflectionTestUtils;
import software.amazon.awssdk.auth.credentials.AwsBasicCredentials;
import software.amazon.awssdk.auth.credentials.StaticCredentialsProvider;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.s3.presigner.S3Presigner;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class PublicAssetTest {

    private static final String UUID = "123e4567-e89b-12d3-a456-426614174000";

    private S3Presigner signer;
    private S3Service storage;

    @BeforeEach
    void setUp() {
        signer = S3Presigner.builder().region(Region.AP_SOUTHEAST_1)
                .credentialsProvider(StaticCredentialsProvider.create(AwsBasicCredentials.create("test", "test")))
                .build();
        storage = new S3Service(signer, null);
        ReflectionTestUtils.setField(storage, "bucketName", "test-private-bucket");
    }

    @AfterEach
    void tearDown() {
        signer.close();
    }

    @Test
    void uploadsAreRasterImagesUnderTheOwnersFolder() {
        var avatar = storage.createPublicAssetUpload(PublicAssetKind.AVATAR, "user-1", "me.png", "image/png", 10L);
        assertThat(avatar.key()).matches("public/avatars/user-1/[0-9a-f-]{36}_me.png");
        assertThat(storage.createPublicAssetUpload(PublicAssetKind.WIDGET, "team-a", "logo.webp", "image/webp", 10L)
                .key()).startsWith("public/widget/team-a/");

        assertThatThrownBy(() -> storage.createPublicAssetUpload(PublicAssetKind.BRAND, "team-a", "logo.svg",
                "image/svg+xml", 10L)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> storage.createPublicAssetUpload(PublicAssetKind.BRAND, "team-a", "a.pdf",
                "application/pdf", 10L)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> storage.createPublicAssetUpload(PublicAssetKind.BRAND, "team-a", "a.png",
                "image/png", S3Service.MAX_PUBLIC_ASSET_BYTES + 1)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> storage.createPublicAssetUpload(PublicAssetKind.BRAND, "../x", "a.png",
                "image/png", 10L)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> ClientUploadKey.forClient("public/brand/team-a", "a.png", "team-a"))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void redirectServesOnlyPublicAssetKeys() {
        var controller = new PublicAssetController(storage);
        var ok = new MockHttpServletRequest("GET", "/api/v1/public/assets/public/brand/team-a/" + UUID + "_logo.png");
        var response = controller.redirect(ok);
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.FOUND);
        assertThat(response.getHeaders().getLocation().toString())
                .contains("test-private-bucket").contains("X-Amz-Signature");
        assertThat(response.getHeaders().getCacheControl()).contains("max-age=1800");

        for (String key : new String[]{
                "chat/attachments/v2/team-a/" + UUID + "_a.png",
                "email/templates/v2/team-a/" + UUID + "_a.png",
                "knowledges/pdf/team-a/a.pdf",
                "public/brand/team-a/../../chat/x.png",
                "public/other/team-a/" + UUID + "_a.png",
                ""}) {
            var request = new MockHttpServletRequest("GET", "/api/v1/public/assets/" + key);
            assertThat(controller.redirect(request).getStatusCode()).as(key).isEqualTo(HttpStatus.NOT_FOUND);
        }
    }

    @Test
    void grantUsesTheUserForAvatarsAndTheWorkspaceForLogos() {
        var urls = new PublicAssetUrls("", "http://localhost:8080/api/v1/");
        var controller = new StorageController(storage, "internal-secret", urls);

        var avatar = controller.createPublicAssetUpload("team-a", "user-1",
                new StorageController.PublicAssetUploadRequest("avatar", "me.png", "image/png", 10L)).getBody();
        assertThat(avatar.key()).startsWith("public/avatars/user-1/");
        assertThat(avatar.url()).isEqualTo("http://localhost:8080/api/v1/public/assets/" + avatar.key());

        var logo = controller.createPublicAssetUpload("team-a", "user-1",
                new StorageController.PublicAssetUploadRequest("brand", "logo.png", "image/png", 10L)).getBody();
        assertThat(logo.key()).startsWith("public/brand/team-a/");

        assertThat(controller.createPublicAssetUpload("team-a", null,
                new StorageController.PublicAssetUploadRequest("avatar", "me.png", "image/png", 10L))
                .getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(controller.createPublicAssetUpload("team-a", "user-1",
                new StorageController.PublicAssetUploadRequest("chat", "a.png", "image/png", 10L))
                .getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);

        assertThat(new PublicAssetUrls("https://bucket.s3.amazonaws.com/", "http://x/api/v1").urlFor("public/a"))
                .isEqualTo("https://bucket.s3.amazonaws.com/public/a");
    }
}
