package iuh.fit.storageservice.service;

import iuh.fit.storageservice.service.ClientUploadKey.EmailArea;
import iuh.fit.storageservice.service.S3Service.PrivateChatReadOptions;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;
import software.amazon.awssdk.auth.credentials.AwsBasicCredentials;
import software.amazon.awssdk.auth.credentials.StaticCredentialsProvider;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.s3.presigner.S3Presigner;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class PrivateEmailFilesTest {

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
    void browserUploadsLandInTheTenantsReplyOrTemplateArea() {
        var reply = storage.createPrivateEmailUpload("team-a", EmailArea.OUTBOUND, "Báo giá.pdf",
                "application/pdf", 1024L);
        assertThat(reply.key()).matches("email/outbound/v2/team-a/" + "[0-9a-f-]{36}_B_o_gi_.pdf");
        var template = storage.createPrivateEmailUpload("team-a", EmailArea.TEMPLATES, "logo.png", "image/png", 10L);
        assertThat(template.key()).startsWith("email/templates/v2/team-a/");

        assertThatThrownBy(() -> storage.createPrivateEmailUpload("team-a", EmailArea.ATTACHMENTS, "a.pdf",
                "application/pdf", 10L)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> storage.createPrivateEmailUpload("team-a", EmailArea.RAW, "a.eml",
                "message/rfc822", 10L)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> storage.createPrivateEmailUpload("team-a", EmailArea.OUTBOUND, "a.html",
                "text/html", 10L)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> storage.createPrivateEmailUpload("team-a", EmailArea.OUTBOUND, "a.pdf",
                "application/pdf", 26L * 1024 * 1024)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> storage.createPrivateEmailUpload("../x", EmailArea.OUTBOUND, "a.pdf",
                "application/pdf", 10L)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void conversationReadsAcceptTheTenantsEmailFilesButNeverRawEmails() {
        var options = new PrivateChatReadOptions("text/html", "page.html", "inline", null, false);
        for (String area : new String[]{"attachments", "outbound", "templates"}) {
            String key = "email/" + area + "/v2/team-a/" + UUID + "_page.html";
            assertThat(java.net.URLDecoder.decode(storage.createPrivateChatRead("team-a", key, options).url(), java.nio.charset.StandardCharsets.UTF_8))
                    .contains("response-content-type=application/octet-stream");
            assertThatThrownBy(() -> storage.createPrivateChatRead("team-b", key, options))
                    .as(key).isInstanceOf(IllegalArgumentException.class);
        }
        for (String key : new String[]{
                "email/raw/v2/team-a/" + UUID + "_mail.eml",
                "email/attachments/v2/team-a/" + UUID + "_a.pdf/../x",
                "email/attachments/v2/team-a/nested/" + UUID + "_a.pdf",
                "email/other/v2/team-a/" + UUID + "_a.pdf"}) {
            assertThatThrownBy(() -> storage.createPrivateChatRead("team-a", key, options))
                    .as(key).isInstanceOf(IllegalArgumentException.class);
        }
    }

    @Test
    void templateLinksAreSignedOnlyForTheTenantsTemplateFiles() {
        String key = "email/templates/v2/team-a/" + UUID + "_logo.png";
        var links = storage.createEmailTemplateReads("team-a", List.of(key));
        assertThat(links).containsOnlyKeys(key);

        for (String other : new String[]{
                "email/templates/v2/team-b/" + UUID + "_logo.png",
                "email/attachments/v2/team-a/" + UUID + "_a.pdf",
                "email/outbound/v2/team-a/" + UUID + "_a.pdf",
                "email/templates/team-a/tpl-1/" + UUID + "_logo.png"}) {
            assertThatThrownBy(() -> storage.createEmailTemplateReads("team-a", List.of(key, other)))
                    .as(other).isInstanceOf(IllegalArgumentException.class);
        }
        assertThatThrownBy(() -> storage.createEmailTemplateReads("team-a", List.of()))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void serverWritesAreLimitedToInboundAndRawAreasAndCheckedBeforeS3() {
        // The S3 client is null here, so reaching it would fail with a NullPointerException instead.
        assertThatThrownBy(() -> storage.storePrivateEmailFile("team-a", EmailArea.OUTBOUND, "a.pdf",
                "application/pdf", new byte[]{1})).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> storage.storePrivateEmailFile("team-a", EmailArea.ATTACHMENTS, "a.pdf",
                "application/pdf", new byte[0])).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> storage.storePrivateEmailFile("bad/tenant", EmailArea.RAW, "a.eml",
                "message/rfc822", new byte[]{1})).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void storedContentTypeKeepsValidTypesOnly() {
        assertThat(S3Service.storedContentType("Application/PDF; name=a.pdf")).isEqualTo("application/pdf");
        assertThat(S3Service.storedContentType("text/html")).isEqualTo("text/html");
        assertThat(S3Service.storedContentType("not a type")).isEqualTo("application/octet-stream");
        assertThat(S3Service.storedContentType(null)).isEqualTo("application/octet-stream");
    }

    @Test
    void privateEmailAreasAreReservedForTheLegacyClientUploadAndDownload() {
        assertThatThrownBy(() -> ClientUploadKey.forClient("email/outbound/v2/team-a", "a.pdf", "team-a"))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> ClientUploadKey.forClient("email/templates/v2", "a.pdf", "team-a"))
                .isInstanceOf(IllegalArgumentException.class);
        // The legacy template folder keeps working while the feature flag is off.
        assertThat(ClientUploadKey.forClient("email/templates/team-a/tpl-1", "a.pdf", "team-a"))
                .startsWith("email/templates/team-a/tpl-1/");
        assertThatThrownBy(() -> storage.downloadFile("email/attachments/v2/team-a/" + UUID + "_a.pdf"))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
