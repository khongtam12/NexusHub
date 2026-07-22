package iuh.fit.channelservice.repository;

import iuh.fit.channelservice.model.TenantInboxMember;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;
import java.util.List;
import java.util.Optional;

@Repository
public interface TenantInboxMemberRepository extends JpaRepository<TenantInboxMember, String> {
    List<TenantInboxMember> findByTenantId(String tenantId);
    List<TenantInboxMember> findByInboxId(String inboxId);
    List<TenantInboxMember> findByMemberId(String memberId);
    Optional<TenantInboxMember> findByInboxIdAndMemberId(String inboxId, String memberId);
    void deleteByInboxIdAndMemberId(String inboxId, String memberId);
}
