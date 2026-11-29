package iuh.fit.storageservice.service;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ClientUploadKeyTest {

    @Test
    void knowledgePdfUploadsUseGatewayTenantAndReserveTheirNamespace() {
        assertThat(ClientUploadKey.forClient("knowledges", "report.pdf", "team-a"))
                .startsWith("knowledges/pdf/team-a/");
        assertThatThrownBy(() -> ClientUploadKey.forClient("knowledges/pdf/team-b", "report.pdf", "team-a"))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> ClientUploadKey.forClient("knowledges", "report.pdf", null))
                .isInstanceOf(IllegalArgumentException.class);
        assertThat(ClientUploadKey.forClient("knowledges/images", "photo.png", null))
                .startsWith("knowledges/images/");
    }

    @Test
    void keyIsPlacedUnderTheFolderWithAUniquePrefix() {
        String key = ClientUploadKey.build("chat/attachments", "report.pdf");

        assertThat(key).matches("chat/attachments/[0-9a-f-]{36}_report\\.pdf");
    }

    @Test
    void sameFileNameNeverProducesTheSameKey() {
        assertThat(ClientUploadKey.build("avatars", "me.png"))
                .isNotEqualTo(ClientUploadKey.build("avatars", "me.png"));
    }

    @Test
    void nestedFoldersWithIdsAreAccepted() {
        String folder = "email/templates/3f2a9c1e-0b7d-4e55-9a51-2c8d6f1b0e4a/drafts/Ab_12-x";

        assertThat(ClientUploadKey.build(folder, "logo.png")).startsWith(folder + "/");
    }

    @Test
    void folderThatEscapesOrIsMalformedIsRejected() {
        for (String folder : new String[]{"../secrets", "chat/../other", "/chat", "chat/", "chat//x", "chat x", "", null}) {
            assertThatThrownBy(() -> ClientUploadKey.build(folder, "a.txt"))
                    .as("folder=%s", folder)
                    .isInstanceOf(IllegalArgumentException.class);
        }
    }

    @Test
    void overlyLongFolderIsRejected() {
        assertThatThrownBy(() -> ClientUploadKey.build("a".repeat(201), "a.txt"))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void fileNameIsCleanedAndKeepsItsExtensionWhenTruncated() {
        assertThat(ClientUploadKey.cleanFileName("my photo (1).jpg")).isEqualTo("my_photo__1_.jpg");
        assertThat(ClientUploadKey.cleanFileName("../../etc/passwd")).isEqualTo(".._.._etc_passwd");
        assertThat(ClientUploadKey.cleanFileName(" ")).isEqualTo("file");

        String truncated = ClientUploadKey.cleanFileName("x".repeat(300) + ".png");
        assertThat(truncated).hasSize(100).endsWith(".png");
    }
}
