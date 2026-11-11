package iuh.fit.conversationservice.repository;

import iuh.fit.conversationservice.model.TeamInboxMember;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface TeamInboxMemberRepository extends JpaRepository<TeamInboxMember, String> {
    List<TeamInboxMember> findByInboxId(String inboxId);
    List<TeamInboxMember> findByTenantIdAndMemberId(String tenantId, String memberId);
    Optional<TeamInboxMember> findByInboxIdAndMemberId(String inboxId, String memberId);
    void deleteByInboxIdAndMemberId(String inboxId, String memberId);
    void deleteByInboxId(String inboxId);

    List<TeamInboxMember> findByTenantId(String tenantId);
}
