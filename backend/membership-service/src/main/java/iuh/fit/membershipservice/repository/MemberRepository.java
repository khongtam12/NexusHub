package iuh.fit.membershipservice.repository;

import iuh.fit.membershipservice.model.MembershipStatus;
import iuh.fit.membershipservice.model.SeatType;
import iuh.fit.membershipservice.model.TenantMember;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface MemberRepository extends JpaRepository<TenantMember, String> {
   List<TenantMember> findByUserId(String userId);

   Optional<TenantMember> findByTenantIdAndUserId(String tenantId, String userId);

   List<TenantMember> findByTenantId(String tenantId);

   List<TenantMember> findByTenantIdAndStatus(String tenantId, MembershipStatus status);

   List<TenantMember> findByTenantIdAndSeatType(String tenantId, SeatType seatType);

   List<TenantMember> findByCustomRole_Id(String customRoleId);
}
