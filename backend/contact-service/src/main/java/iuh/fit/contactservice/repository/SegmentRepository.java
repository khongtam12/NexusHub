package iuh.fit.contactservice.repository;

import iuh.fit.contactservice.model.Segment;
import iuh.fit.contactservice.model.SegmentEntityType;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface SegmentRepository extends JpaRepository<Segment, String> {
    List<Segment> findByTenantIdAndEntityType(String tenantId, SegmentEntityType entityType);

    Segment findByTenantIdAndId(String tenantId, String id);
}
