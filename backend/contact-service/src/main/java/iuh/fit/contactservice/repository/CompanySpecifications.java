package iuh.fit.contactservice.repository;

import iuh.fit.contactservice.model.Company;
import jakarta.persistence.criteria.Predicate;
import org.springframework.data.jpa.domain.Specification;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

public final class CompanySpecifications {

    private CompanySpecifications() {
    }

    /**
     * @param q                 name contains, ignoring case; null for any
     * @param createdWithinDays companies created within the last N days (server clock); null for any
     */
    public static Specification<Company> matching(String tenantId, String q, Integer createdWithinDays) {
        return (root, query, cb) -> {
            List<Predicate> predicates = new ArrayList<>();
            predicates.add(cb.equal(root.get("tenantId"), tenantId));
            if (q != null) {
                predicates.add(cb.like(cb.lower(root.get("name")), "%" + q.toLowerCase() + "%"));
            }
            if (createdWithinDays != null) {
                predicates.add(cb.greaterThan(root.get("createdAt"), LocalDateTime.now().minusDays(createdWithinDays)));
            }
            return cb.and(predicates.toArray(Predicate[]::new));
        };
    }
}
