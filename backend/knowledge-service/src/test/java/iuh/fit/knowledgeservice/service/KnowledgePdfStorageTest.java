package iuh.fit.knowledgeservice.service;

import iuh.fit.knowledgeservice.client.StorageServiceClient;
import org.junit.jupiter.api.Test;
import org.springframework.web.server.ResponseStatusException;

import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class KnowledgePdfStorageTest {
    private final StorageServiceClient client = mock(StorageServiceClient.class);
    private final KnowledgePdfStorage storage = new KnowledgePdfStorage(client, "secret");

    @Test
    void readsScopedPrivateObjectThroughStorageInsteadOfFetchingFileUrl() {
        byte[] expected = "%PDF-1.7".getBytes(StandardCharsets.US_ASCII);
        when(client.downloadKnowledgePdf("secret", "knowledges/pdf/team-a/new.pdf")).thenReturn(expected);
        assertArrayEquals(expected, storage.read("team-a",
                """
                {"storageKey":"knowledges/pdf/team-a/new.pdf","fileUrl":"https://example.invalid/elsewhere"}
                """));
    }

    @Test
    void rejectsForeignAndUnscopedObjectsBeforeCallingStorage() {
        assertThrows(ResponseStatusException.class,
                () -> storage.read("team-b", "{\"storageKey\":\"knowledges/pdf/team-a/new.pdf\"}"));
        assertThrows(ResponseStatusException.class,
                () -> storage.read("team-b", "{\"storageKey\":\"knowledges/old.pdf\"}"));
        assertThrows(ResponseStatusException.class,
                () -> storage.read("team-a", "{\"storageKey\":\"knowledges/unverified.pdf\"}"));
        verifyNoInteractions(client);
    }

    @Test
    void rejectsUrlOnlyReferencesEvenWhenTheirPathContainsTheWorkspace() {
        assertThrows(ResponseStatusException.class, () -> storage.read("team-a",
                "{\"fileUrl\":\"https://example.invalid/knowledges/pdf/team-a/new.pdf\"}"));
        verifyNoInteractions(client);
    }

    @Test
    void rejectsNonPdfBytes() {
        when(client.downloadKnowledgePdf("secret", "knowledges/pdf/team-a/new.pdf"))
                .thenReturn("<html>".getBytes(StandardCharsets.US_ASCII));
        assertEquals(415, assertThrows(ResponseStatusException.class,
                () -> storage.read("team-a", "{\"storageKey\":\"knowledges/pdf/team-a/new.pdf\"}"))
                .getStatusCode().value());
    }
}
