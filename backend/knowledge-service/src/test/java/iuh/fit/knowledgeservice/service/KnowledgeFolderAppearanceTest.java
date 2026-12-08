package iuh.fit.knowledgeservice.service;

import org.junit.jupiter.api.Test;
import org.springframework.web.server.ResponseStatusException;

import static org.junit.jupiter.api.Assertions.*;

class KnowledgeFolderAppearanceTest {

    @Test
    void description_isTrimmedAndCollapsed() {
        assertEquals("Invoices and payments", KnowledgeFolderService.normalizeDescription("  Invoices \n and   payments "));
    }

    @Test
    void description_blankClears() {
        assertNull(KnowledgeFolderService.normalizeDescription("   "));
        assertNull(KnowledgeFolderService.normalizeDescription(null));
    }

    @Test
    void description_tooLong_isRejected() {
        String tooLong = "a".repeat(KnowledgeFolderService.MAX_DESCRIPTION_LENGTH + 1);
        assertThrows(ResponseStatusException.class, () -> KnowledgeFolderService.normalizeDescription(tooLong));
    }

    @Test
    void icon_acceptsKeys() {
        assertEquals("credit-card", KnowledgeFolderService.normalizeIcon(" credit-card "));
        assertNull(KnowledgeFolderService.normalizeIcon(""));
    }

    @Test
    void icon_rejectsAnythingButKeys() {
        assertThrows(ResponseStatusException.class, () -> KnowledgeFolderService.normalizeIcon("<svg>"));
        assertThrows(ResponseStatusException.class, () -> KnowledgeFolderService.normalizeIcon("CreditCard"));
        assertThrows(ResponseStatusException.class, () -> KnowledgeFolderService.normalizeIcon("a".repeat(41)));
    }
}
