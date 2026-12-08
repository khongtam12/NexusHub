package iuh.fit.contactservice.repository;

import iuh.fit.contactservice.dto.request.ContactSearchCriteria;
import iuh.fit.contactservice.model.Contact;
import jakarta.persistence.criteria.JoinType;
import jakarta.persistence.criteria.Predicate;
import org.springframework.data.jpa.domain.Specification;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

public final class ContactSpecifications {

    private ContactSpecifications() {
    }

    /**
     * @param ids when non-null, restricts the result to these contact ids (resolved
     *            from a tag); the caller handles an empty list without querying.
     */
    public static Specification<Contact> matching(String tenantId, ContactSearchCriteria criteria, List<String> ids) {
        return (root, query, cb) -> {
            // Fetch the company only for the row query: a fetch join in the
            // count query that Pageable issues is rejected by Hibernate.
            Class<?> resultType = query.getResultType();
            if (resultType != Long.class && resultType != long.class) {
                root.fetch("company", JoinType.LEFT);
            }
            List<Predicate> predicates = new ArrayList<>();
            predicates.add(cb.equal(root.get("tenantId"), tenantId));
            if (criteria.status() != null) {
                predicates.add(cb.equal(root.get("status"), criteria.status()));
            }
            if (criteria.type() != null) {
                predicates.add(cb.equal(root.get("type"), criteria.type()));
            }
            if (criteria.q() != null) {
                // Same matching as the former JPQL search: name/email ignore case, phone is literal.
                String like = "%" + criteria.q().toLowerCase() + "%";
                predicates.add(cb.or(
                        cb.like(cb.lower(root.get("name")), like),
                        cb.like(cb.lower(root.get("email")), like),
                        cb.like(root.get("phone"), "%" + criteria.q() + "%")));
            }
            LocalDateTime now = LocalDateTime.now();
            if (criteria.createdWithinDays() != null) {
                predicates.add(cb.greaterThan(root.get("createdAt"), now.minusDays(criteria.createdWithinDays())));
            }
            if (criteria.activeWithinDays() != null) {
                predicates.add(cb.greaterThan(root.get("lastActivityAt"), now.minusDays(criteria.activeWithinDays())));
            }
            if (ids != null) {
                predicates.add(root.get("id").in(ids));
            }
            return cb.and(predicates.toArray(Predicate[]::new));
        };
    }
}
