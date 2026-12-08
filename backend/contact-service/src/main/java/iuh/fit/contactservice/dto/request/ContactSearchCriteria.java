package iuh.fit.contactservice.dto.request;

import iuh.fit.contactservice.model.ContactStatus;
import iuh.fit.contactservice.model.ContactType;

import java.util.List;

/**
 * Filters of the contact list/export. Every field is optional and they combine
 * with AND; {@code tagIds} matches contacts carrying any of the tags.
 * {@code createdWithinDays}/{@code activeWithinDays} back the
 * "New"/"Recently active" built-in views; the server resolves them against its
 * own clock so they match the segment engine's {@code NOW-7d}.
 */
public record ContactSearchCriteria(
        ContactStatus status,
        ContactType type,
        String q,
        List<String> tagIds,
        Integer createdWithinDays,
        Integer activeWithinDays) {

    public ContactSearchCriteria {
        q = blankToNull(q);
        tagIds = tagIds == null ? List.of()
                : tagIds.stream().map(ContactSearchCriteria::blankToNull).filter(id -> id != null).distinct().toList();
    }

    public static ContactSearchCriteria empty() {
        return new ContactSearchCriteria(null, null, null, null, null, null);
    }

    public boolean hasTagFilter() {
        return !tagIds.isEmpty();
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }
}
