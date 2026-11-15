package iuh.fit.membershipservice.repository;

import iuh.fit.membershipservice.model.MembershipRole;
import iuh.fit.membershipservice.model.MembershipStatus;
import iuh.fit.membershipservice.model.SeatType;
import iuh.fit.membershipservice.model.TenantMember;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface MemberRepository extends JpaRepository<TenantMember, String> {
   List<TenantMember> findByUserId(String userId);

   Optional<TenantMember> findByTenantIdAndUserId(String tenantId, String userId);

   List<TenantMember> findByTenantId(String tenantId);

   List<TenantMember> findByTenantIdAndStatus(String tenantId, MembershipStatus status);

   long countByTenantIdAndStatus(String tenantId, MembershipStatus status);

   List<TenantMember> findByTenantIdAndSeatType(String tenantId, SeatType seatType);

   List<TenantMember> findByTenantIdAndRole(String tenantId, MembershipRole role);

   @Lock(LockModeType.PESSIMISTIC_WRITE)
   @Query("SELECT m FROM TenantMember m WHERE m.tenantId = :tenantId AND m.role = iuh.fit.membershipservice.model.MembershipRole.OWNER")
   List<TenantMember> lockOwners(@Param("tenantId") String tenantId);

   List<TenantMember> findByCustomRole_Id(String customRoleId);
}
