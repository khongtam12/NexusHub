package iuh.fit.contactservice.dto.request;

import iuh.fit.contactservice.model.ContactStatus;
import iuh.fit.contactservice.model.ContactType;

/**
 * Filters of the contact list/export. Every field is optional and they combine
 * with AND. {@code createdWithinDays}/{@code activeWithinDays} back the
 * "New"/"Recently active" built-in views; the server resolves them against its
 * own clock so they match the segment engine's {@code NOW-7d}.
 */
public record ContactSearchCriteria(
        ContactStatus status,
        ContactType type,
        String q,
        String tagId,
        Integer createdWithinDays,
        Integer activeWithinDays) {

    public ContactSearchCriteria {
        q = blankToNull(q);
        tagId = blankToNull(tagId);
    }

    public static ContactSearchCriteria empty() {
        return new ContactSearchCriteria(null, null, null, null, null, null);
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }
}
