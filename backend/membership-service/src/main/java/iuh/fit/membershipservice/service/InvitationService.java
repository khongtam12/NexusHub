package iuh.fit.membershipservice.service;

import iuh.fit.membershipservice.client.ConversationClient;
import iuh.fit.membershipservice.client.IdentityClient;
import iuh.fit.membershipservice.dto.event.TenantInvitationCreatedEvent;
import iuh.fit.membershipservice.dto.request.AssignMemberInboxesRequest;
import iuh.fit.membershipservice.dto.request.InvitationRequest;
import iuh.fit.membershipservice.dto.response.TenantInvitationResponse;
import iuh.fit.membershipservice.dto.response.UserResponse;
import iuh.fit.membershipservice.exception.AppException;
import iuh.fit.membershipservice.exception.ErrorCode;
import iuh.fit.membershipservice.mapper.TenantInvitationMapper;
import iuh.fit.membershipservice.model.*;
import iuh.fit.membershipservice.repository.InvitationRepository;
import iuh.fit.membershipservice.repository.MemberRepository;
import iuh.fit.membershipservice.repository.TenantCustomRoleRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Base64;
import java.util.HexFormat;
import java.util.List;
import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor
public class InvitationService {
    @Value("${frontend.invite-url:http://localhost:3000/accept-invite}")
    private String inviteUrl;
    private final InvitationRepository invitationRepository;
    private final RabbitTemplate rabbitTemplate;
    private final IdentityClient identityClient;
    private final MemberRepository memberRepository;
    private final ConversationClient conversationClient;
    private final TenantInvitationMapper tenantInvitationMapper;
    private final TenantCustomRoleRepository tenantCustomRoleRepository;
    private final MemberAccessService memberAccessService;
    private final PlanAgentLimitService planAgentLimitService;

    public void sendInvitation(InvitationRequest rq, String callerId) throws NoSuchAlgorithmException {
        TenantMember caller = memberAccessService.requireTeamManager(rq.getTenantId(), callerId);
        memberAccessService.requireAssignableRole(caller, rq.getRole());
        planAgentLimitService.assertCanAddAgent(rq.getTenantId());
        rq.setInvitedBy(callerId);

        List<String> targetEmails = new ArrayList<>();
        if (rq.getEmails() != null && !rq.getEmails().isEmpty()) {
            targetEmails.addAll(rq.getEmails());
        } else if (rq.getEmail() != null && !rq.getEmail().isBlank()) {
            targetEmails.add(rq.getEmail());
        }

        for (String email : targetEmails) {
            if (email == null || email.isBlank())
                continue;
            sendSingleInvitation(rq, email.trim());
        }
    }

    private void sendSingleInvitation(InvitationRequest rq, String email) throws NoSuchAlgorithmException {
        TenantInvitation invitation = new TenantInvitation();
        invitation.setTenantId(rq.getTenantId());
        invitation.setEmail(email);
        invitation.setInvitedBy(rq.getInvitedBy());
        invitation.setRole(rq.getRole() != null ? rq.getRole() : MembershipRole.AGENT);
        invitation.setSeatType(rq.getSeatType() != null ? rq.getSeatType() : SeatType.FULL_SEAT);
        // Do not snapshot role permissions into every invitation. A snapshot would
        // permanently override later changes to SYS_AGENT/SYS_ADMIN/custom roles.
        invitation.setCustomPermissions(Boolean.TRUE.equals(rq.getOverrideRolePermissions())
                ? rq.getCustomPermissions()
                : null);
        invitation.setStatus(TenantInvitationStatus.PENDING);
        invitation.setExpiresAt(LocalDateTime.now(ZoneOffset.UTC).plusHours(24));
        invitation.setPrimaryInbox(rq.getPrimaryInbox());
        invitation.setSecondaryInbox(rq.getSecondaryInbox());

        if (rq.getCustomRoleId() != null && !rq.getCustomRoleId().isBlank()) {
            TenantCustomRole customRole = tenantCustomRoleRepository.findById(rq.getCustomRoleId()).orElse(null);
            if (customRole != null) {
                if (customRole.getTenantId() != null && !customRole.getTenantId().equals(rq.getTenantId())) {
                    throw new AppException(ErrorCode.ROLE_NOT_FOUND);
                }
                invitation.setCustomRole(customRole);

            }
        }

        SecureRandom random = new SecureRandom();
        byte[] randomBytes = new byte[32];
        random.nextBytes(randomBytes);
        String token = Base64.getUrlEncoder().withoutPadding().encodeToString(randomBytes);

        MessageDigest md = MessageDigest.getInstance("SHA-256");
        byte[] digest = md.digest(token.getBytes(StandardCharsets.UTF_8));
        String tokenHash = HexFormat.of().formatHex(digest);

        invitation.setTokenHash(tokenHash);
        invitationRepository.save(invitation);
        log.info("Saved invitation to DB successfully for email={}, tokenHash={}", email, tokenHash);

        try {
            TenantInvitationCreatedEvent event = TenantInvitationCreatedEvent.builder()
                    .tenantId(invitation.getTenantId())
                    .email(invitation.getEmail())
                    .inviteLink(inviteUrl + "?token=" + token + "&email=" + java.net.URLEncoder.encode(invitation.getEmail(), java.nio.charset.StandardCharsets.UTF_8))
                    .invitedBy(invitation.getInvitedBy())
                    .nameInvited(rq.getNameInvited())
                    .build();
            rabbitTemplate.convertAndSend("tenant.invitations", event);
            log.info("Sent invitation event to RabbitMQ successfully for email={}", email);
        } catch (Exception e) {
            log.warn(
                    "Could not send RabbitMQ event (RabbitMQ offline or queue missing). Invitation is saved to DB. Exception: {}",
                    e.getMessage());
        }
    }

    @Transactional
    public String acceptInvitation(String rawToken, String currentUserId) throws NoSuchAlgorithmException {
        MessageDigest md = MessageDigest.getInstance("SHA-256");
        byte[] digest = md.digest(rawToken.getBytes(StandardCharsets.UTF_8));
        String tokenHash = HexFormat.of().formatHex(digest);
        log.debug("Accept invitation: rawToken length={}, tokenHash={}", rawToken.length(), tokenHash);

        TenantInvitation invitation = invitationRepository.findByTokenHash(tokenHash)
                .orElseThrow(() -> {
                    log.warn("Invitation NOT FOUND for tokenHash={}", tokenHash);
                    return new AppException(ErrorCode.INVITATION_NOT_FOUND);
                });

        log.debug("Found invitation id={}, status={}, expiresAt={}", invitation.getId(), invitation.getStatus(),
                invitation.getExpiresAt());

        if (invitation.getExpiresAt().isBefore(LocalDateTime.now(ZoneOffset.UTC))) {
            log.warn("Invitation EXPIRED: expiresAt={}, now={}", invitation.getExpiresAt(), LocalDateTime.now(ZoneOffset.UTC));
            throw new AppException(ErrorCode.INVITATION_EXPIRED);
        }

        if (!invitation.getStatus().equals(TenantInvitationStatus.PENDING)) {
            log.warn("Invitation already used: status={}", invitation.getStatus());
            throw new AppException(ErrorCode.INVITATION_ACCEPTED);
        }

        UserResponse user = identityClient.findUserByEmail(invitation.getEmail());
        if (user == null) {
            log.warn("User NOT FOUND for email={}", invitation.getEmail());
            throw new AppException(ErrorCode.USER_NOT_FOUND);
        }

        if (currentUserId != null && !currentUserId.isBlank() && !currentUserId.equals(user.getId())) {
            log.warn("Security Alert! Logged-in user ID {} does not match invitation user ID {}", currentUserId, user.getId());
            throw new AppException(ErrorCode.UNAUTHORIZED);
        }

        log.debug("Found user id={}, email={}", user.getId(), user.getEmail());

        // Invitations do not reserve capacity. Re-check at acceptance so a set of
        // pending invitations cannot push the workspace beyond its active-agent limit.
        planAgentLimitService.assertCanAddAgent(invitation.getTenantId());

        TenantMember tenantMember = TenantMember.builder()
                .tenantId(invitation.getTenantId())
                .userId(user.getId())
                .role(invitation.getRole() == MembershipRole.OWNER ? MembershipRole.ADMIN : invitation.getRole())
                .seatType(invitation.getSeatType())
                .customRole(invitation.getCustomRole())
                .customPermissions(invitation.getCustomPermissions())
                .status(MembershipStatus.ACTIVE)
                .joinedAt(LocalDateTime.now(ZoneOffset.UTC))
                .build();
        TenantMember tenant = memberRepository.save(tenantMember);

        invitation.setStatus(TenantInvitationStatus.ACCEPTED);
        invitation.setAcceptedAt(LocalDateTime.now(ZoneOffset.UTC));
        invitation.setAcceptedBy(user.getId());
        invitationRepository.save(invitation);
        AssignMemberInboxesRequest assign = AssignMemberInboxesRequest.builder()
                .agentId(tenant.getId())
                .tenantId(invitation.getTenantId())
                .primaryInbox(invitation.getPrimaryInbox())
                .secondaryInbox(invitation.getSecondaryInbox())
                .build();
        conversationClient.assignMemberToInboxes(assign);

        log.info("Invitation accepted: tenantId={}, userId={}", invitation.getTenantId(), user.getId());
        return invitation.getTenantId();
    }

    public List<TenantInvitationResponse> getPendingInvitationsByTenantId(String tenantId, String callerId) {
        memberAccessService.requireTeamManager(tenantId, callerId);

        List<TenantInvitation> list = invitationRepository.findByTenantIdAndStatus(tenantId,
                TenantInvitationStatus.PENDING);

        return list.stream().map(m -> tenantInvitationMapper.toTenantInvitationResponse(m)).toList();
    }

    @Transactional
    public void resendInvitation(String invitationId, String callerId) throws NoSuchAlgorithmException {
        TenantInvitation invitation = invitationRepository.findById(invitationId)
                .orElseThrow(() -> new AppException(ErrorCode.INVITATION_NOT_FOUND));
        memberAccessService.requireTeamManager(invitation.getTenantId(), callerId);
        if (invitation.getStatus() != TenantInvitationStatus.PENDING) {
            throw new AppException(ErrorCode.INVALID_INVITATION);
        }
        SecureRandom random = new SecureRandom();
        byte[] randomBytes = new byte[32];
        random.nextBytes(randomBytes);
        String token = Base64.getUrlEncoder().withoutPadding().encodeToString(randomBytes);

        MessageDigest.getInstance("SHA-256");
        byte[] digest = MessageDigest.getInstance("SHA-256").digest(token.getBytes(StandardCharsets.UTF_8));
        String tokenHash = HexFormat.of().formatHex(digest);

        invitation.setTokenHash(tokenHash);

        invitation.setExpiresAt(LocalDateTime.now(ZoneOffset.UTC).plusHours(24));
        invitationRepository.save(invitation);
        try {
            TenantInvitationCreatedEvent event = TenantInvitationCreatedEvent.builder()
                    .tenantId(invitation.getTenantId())
                    .email(invitation.getEmail())
                    .inviteLink(inviteUrl + "?token=" + token)
                    .invitedBy(invitation.getInvitedBy())
                    .build();
            rabbitTemplate.convertAndSend("tenant.invitation.exchange", "tenant.invitation.routingKey", event);
            log.info("Resent invitation email event successfully for email={}", invitation.getEmail());
        } catch (Exception e) {
            log.error("Failed to send RabbitMQ resend invitation event: {}", e.getMessage());
        }
    }

    @Transactional
    public void revokeInvitation(String invitationId, String callerId) {
        TenantInvitation invitation = invitationRepository.findById(invitationId)
                .orElseThrow(() -> new AppException(ErrorCode.INVITATION_NOT_FOUND));
        memberAccessService.requireTeamManager(invitation.getTenantId(), callerId);
        invitationRepository.delete(invitation);
        log.info("Revoked invitationId={} for email={}", invitationId, invitation.getEmail());
    }
}
