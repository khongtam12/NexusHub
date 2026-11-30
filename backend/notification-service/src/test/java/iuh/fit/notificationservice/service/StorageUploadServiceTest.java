package iuh.fit.notificationservice.service;

import iuh.fit.notificationservice.client.StorageClient;
import iuh.fit.notificationservice.dto.StorageUploadResponse;
import iuh.fit.notificationservice.dto.StorageUploadResult;
import org.junit.jupiter.api.Test;
import org.springframework.http.ResponseEntity;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class StorageUploadServiceTest {

    private static final String TOKEN = "real-internal-token";
    private static final String KEY = "email/attachments/v2/tenant-1/123e4567-e89b-12d3-a456-426614174000_a.pdf";

    private final StorageClient client = mock(StorageClient.class);

    @Test
    void privateModeStoresInboundFilesUnderTheTenantWithoutAUrl() {
        var service = new StorageUploadService(client, TOKEN, true);
        when(client.storeEmailFile(eq(TOKEN), eq("tenant-1"), eq("attachment"), any()))
                .thenReturn(new StorageClient.StoredEmailFile(KEY, "application/pdf", 3));

        StorageUploadResult result = service.uploadInboundAttachment("tenant-1", new byte[]{1, 2, 3}, "a.pdf",
                "application/pdf");

        assertThat(result.getId()).isEqualTo(KEY);
        assertThat(result.getUrl()).isEmpty();
        verify(client, never()).uploadFile(any(), anyString());

        when(client.storeEmailFile(eq(TOKEN), eq("tenant-1"), eq("raw"), any()))
                .thenReturn(new StorageClient.StoredEmailFile("email/raw/v2/tenant-1/x_mail.eml", "message/rfc822", 1));
        assertThat(service.archiveRawEmail("tenant-1", new byte[]{1}, "mail.eml").getId())
                .startsWith("email/raw/v2/tenant-1/");

        assertThatThrownBy(() -> service.uploadInboundAttachment(null, new byte[]{1}, "a.pdf", "application/pdf"))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void legacyUploadStaysWhenTheFlagIsOffOrTheTokenIsAPlaceholder() {
        when(client.uploadFile(any(), eq("email-attachments")))
                .thenReturn(new StorageUploadResponse(200, "ok", new StorageUploadResult("k", "https://u", "a.pdf")));

        for (var service : new StorageUploadService[]{
                new StorageUploadService(client, TOKEN, false),
                new StorageUploadService(client, "desk-internal-storage-token", true),
                new StorageUploadService(client, "", true)}) {
            assertThat(service.privateMode()).isFalse();
            assertThat(service.uploadInboundAttachment("tenant-1", new byte[]{1}, "a.pdf", "application/pdf").getUrl())
                    .isEqualTo("https://u");
        }
        verify(client, never()).storeEmailFile(anyString(), anyString(), anyString(), any());
    }

    @Test
    void privateKeysAreReadForTheSendingTenantOnly() {
        var service = new StorageUploadService(client, TOKEN, true);
        String reply = "email/outbound/v2/tenant-1/123e4567-e89b-12d3-a456-426614174000_q.pdf";
        when(client.getPrivateObject(TOKEN, "tenant-1", reply, false)).thenReturn(ResponseEntity.ok(new byte[]{7}));

        assertThat(service.downloadAttachment("tenant-1", reply)).containsExactly(7);
        verify(client, never()).downloadFile(anyString());
    }

    @Test
    void privateModeRefusesLegacyKeysExceptTheTenantsOwnTemplateFolder() {
        var service = new StorageUploadService(client, TOKEN, true);
        String ownTemplate = "email/templates/tenant-1/tpl-9/123e4567-e89b-12d3-a456-426614174000_logo.png";
        when(client.downloadFile(ownTemplate)).thenReturn(ResponseEntity.ok(new byte[]{1}));

        assertThat(service.downloadAttachment("tenant-1", ownTemplate)).containsExactly(1);
        for (String key : new String[]{
                "email/templates/tenant-2/tpl-9/x_logo.png",
                "email/templates/tenant-1/../tenant-2/x.png",
                "chat/attachments/123e4567-e89b-12d3-a456-426614174000_a.pdf",
                "email-attachments/123e4567-e89b-12d3-a456-426614174000.pdf",
                "knowledges/pdf/tenant-1/a.pdf"}) {
            assertThatThrownBy(() -> service.downloadAttachment("tenant-1", key))
                    .as(key).isInstanceOf(IllegalArgumentException.class);
        }
        verify(client, never()).downloadFile("chat/attachments/123e4567-e89b-12d3-a456-426614174000_a.pdf");
    }

    @Test
    void flagOffKeepsTheLegacyDownload() {
        var service = new StorageUploadService(client, "", false);
        when(client.downloadFile("chat/attachments/x_a.pdf")).thenReturn(ResponseEntity.ok(new byte[]{2}));
        assertThat(service.downloadAttachment("tenant-1", "chat/attachments/x_a.pdf")).containsExactly(2);
        assertThatThrownBy(() -> service.downloadAttachment("tenant-1", KEY)).isInstanceOf(IllegalStateException.class);
    }
}
