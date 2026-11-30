package iuh.fit.storageservice.service;

import iuh.fit.storageservice.service.S3Service.PrivateChatReadOptions;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;
import software.amazon.awssdk.auth.credentials.AwsBasicCredentials;
import software.amazon.awssdk.auth.credentials.StaticCredentialsProvider;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.s3.presigner.S3Presigner;

import java.net.URLDecoder;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class PrivateChatReadPolicyTest {

    private static final String V2_KEY = "chat/attachments/v2/team-a/123e4567-e89b-12d3-a456-426614174000_report.pdf";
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

    private static String decoded(String url) {
        return URLDecoder.decode(url, UTF_8);
    }

    @Test
    void readUrlForcesTypeDispositionAndLifetime() {
        var read = storage.createPrivateChatRead("team-a", V2_KEY,
                new PrivateChatReadOptions("application/pdf", "Báo cáo.pdf", "attachment", 600, false));

        String url = decoded(read.url());
        assertThat(url).contains("X-Amz-Expires=600")
                .contains("response-content-type=application/pdf")
                .contains("response-content-disposition=attachment; filename=\"B_o c_o.pdf\"")
                .contains("filename*=UTF-8''B%C3%A1o%20c%C3%A1o.pdf")
                .contains("response-cache-control=private, no-store");
    }

    @Test
    void activeContentIsNeverServedInline() {
        var html = storage.createPrivateChatRead("team-a", V2_KEY,
                new PrivateChatReadOptions("text/html", null, "inline", null, false));
        assertThat(decoded(html.url()))
                .contains("response-content-type=application/octet-stream")
                .contains("response-content-disposition=attachment")
                .contains("X-Amz-Expires=300");

        var svg = storage.createPrivateChatRead("team-a", V2_KEY,
                new PrivateChatReadOptions("image/svg+xml", null, null, null, false));
        assertThat(decoded(svg.url())).contains("response-content-disposition=attachment");

        var png = storage.createPrivateChatRead("team-a", V2_KEY,
                new PrivateChatReadOptions("image/png", null, null, null, false));
        assertThat(decoded(png.url())).contains("response-content-disposition=inline");
    }

    @Test
    void readUrlLifetimeIsBounded() {
        assertThatThrownBy(() -> storage.createPrivateChatRead("team-a", V2_KEY,
                new PrivateChatReadOptions(null, null, null, 601, false)))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> storage.createPrivateChatRead("team-a", V2_KEY,
                new PrivateChatReadOptions(null, null, null, 59, false)))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> storage.createPrivateChatRead("team-a", V2_KEY,
                new PrivateChatReadOptions("image/png", null, "evil", null, false)))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void legacyKeysNeedExplicitOptInAndMatchingTenant() {
        String inbound = "telegram/team-a/channel-1/msg-9/" + UUID + ".jpg";
        String widget = "widget/team-a/channel-1/1732950000000_1a2b3c4d_photo.png";
        String agent = "chat/attachments/" + UUID + "_photo.png";

        for (String key : new String[]{inbound, widget, agent}) {
            assertThatThrownBy(() -> storage.createPrivateChatRead("team-a", key, PrivateChatReadOptions.DEFAULT))
                    .isInstanceOf(IllegalArgumentException.class);
            assertThat(storage.createPrivateChatRead("team-a", key,
                    new PrivateChatReadOptions(null, null, null, null, true)).url()).contains(key.split("/")[0]);
        }

        var legacy = new PrivateChatReadOptions(null, null, null, null, true);
        for (String key : new String[]{
                "telegram/team-b/channel-1/msg-9/" + UUID + ".jpg",
                "widget/team-b/channel-1/1732950000000_1a2b3c4d_photo.png",
                "chat/attachments/v2/team-b/" + UUID + "_photo.png",
                "knowledges/pdf/team-a/file.pdf",
                "knowledge/team-a/" + "a".repeat(64) + ".png",
                "email/attachments/v2/team-b/" + UUID + "_a.pdf",
                "email/raw/v2/team-a/" + UUID + "_mail.eml",
                "public/avatars/team-a/" + UUID + "_a.png",
                "telegram/team-a/../team-b/msg/" + UUID,
                "chat/attachments/legacy.png"}) {
            assertThatThrownBy(() -> storage.createPrivateChatRead("team-a", key, legacy))
                    .as(key).isInstanceOf(IllegalArgumentException.class);
        }
    }

    @Test
    void uploadGrantsFollowTheTypeAndSizeAllowlist() {
        var pdf = storage.createPrivateChatUpload("team-a", "report.pdf", "application/pdf", 20L * 1024 * 1024);
        assertThat(pdf.requiredHeaders().entrySet())
                .anyMatch(e -> e.getKey().equalsIgnoreCase("content-type")
                        && e.getValue().equals(java.util.List.of("application/pdf")));

        assertThatThrownBy(() -> storage.createPrivateChatUpload("team-a", "a.png", "image/png", 11L * 1024 * 1024))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> storage.createPrivateChatUpload("team-a", "a.pdf", "application/pdf",
                26L * 1024 * 1024)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> storage.createPrivateChatUpload("team-a", "a.html", "text/html", 10L))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> storage.createPrivateChatUpload("team-a", "a.svg", "image/svg+xml", 10L))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> storage.createPrivateChatUpload("team-a", "a.png", "image/png", 0L))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void downloadValidatesTheKeyBeforeTouchingS3() {
        // The S3 client is null here, so reaching it would fail with a NullPointerException instead.
        assertThatThrownBy(() -> storage.downloadPrivateChatObject("team-b", V2_KEY, false))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> storage.downloadPrivateChatObject("team-a",
                "telegram/team-a/channel-1/msg-9/" + UUID + ".jpg", false))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
