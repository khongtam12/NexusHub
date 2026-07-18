package iuh.fit.membershipservice.repository;

import iuh.fit.membershipservice.model.TenantMember;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface MemberRepository extends JpaRepository<TenantMember,String> {
   @Query("select max(t.id) from TenantMember t")
    Optional<String> findMaxMemberId();

   List<TenantMember> findByUserId(String userId);
}

