package iuh.fit.membershipservice.service;

import iuh.fit.membershipservice.dto.request.CreateTenantMemberRequest;
import iuh.fit.membershipservice.model.MembershipRole;
import iuh.fit.membershipservice.model.MembershipStatus;
import iuh.fit.membershipservice.model.TenantMember;
import iuh.fit.membershipservice.repository.MemberRepository;
import iuh.fit.membershipservice.util.IdGeneratorService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;

@Service
public class MemberService {
    private final MemberRepository memberRepository;
    private final IdGeneratorService idGeneratorService;

    public MemberService(MemberRepository memberRepository, IdGeneratorService idGeneratorService) {
        this.memberRepository = memberRepository;
        this.idGeneratorService = idGeneratorService;
    }

    @Transactional
    public TenantMember create(CreateTenantMemberRequest request) {
        TenantMember tenantMember = TenantMember.builder()
                .id(idGeneratorService.generateNextMemberId())
                .tenantId(request.getTenantId())
                .userId(request.getUserId())
                .role(MembershipRole.OWNER)
                .status(MembershipStatus.ACTIVE)
                .joinedAt(request.getJoinedAt() == null ? LocalDateTime.now() : request.getJoinedAt())
                .build();

        return memberRepository.save(tenantMember);
    }

    public java.util.List<TenantMember> getMembershipsByUserId(String userId) {
        return memberRepository.findByUserId(userId);
    }
}
