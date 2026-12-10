package iuh.fit.membershipservice.service;

import iuh.fit.membershipservice.client.ConversationClient;
import iuh.fit.membershipservice.client.IdentityClient;
import iuh.fit.membershipservice.dto.event.TenantInvitationCreatedEvent;
import iuh.fit.membershipservice.dto.request.AssignMemberInboxesRequest;
import iuh.fit.membershipservice.dto.request.BulkInvitationRequest;
import iuh.fit.membershipservice.dto.request.InvitationRequest;
import iuh.fit.membershipservice.dto.response.BulkInvitationResponse;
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
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.List;
import java.util.stream.Collectors;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

@Slf4j
@Service
@RequiredArgsConstructor
public class InvitationService {
    private static final Pattern SIMPLE_EMAIL_PATTERN = Pattern.compile("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$");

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

    public BulkInvitationResponse bulkSendInvitations(BulkInvitationRequest req, String callerId)
            throws NoSuchAlgorithmException {
        if (req == null || req.getTenantId() == null || req.getTenantId().isBlank()) {
            throw new AppException(ErrorCode.INVALID_KEY);
        }
        String tenantId = req.getTenantId();
        TenantMember caller = memberAccessService.requireTeamManager(tenantId, callerId);
        planAgentLimitService.assertCanAddAgent(tenantId);

        List<BulkInvitationRequest.BulkInvitationItem> items = req.getItems() != null ? req.getItems() : List.of();
        List<String> skippedDuplicates = new ArrayList<>();
        List<BulkInvitationResponse.RowError> errors = new ArrayList<>();
        List<BulkInvitationResponse.SentInvite> sentInvites = new ArrayList<>();

        Set<String> existingEmails = collectExistingMemberAndPendingEmails(tenantId);
        Set<String> seenInBatch = new HashSet<>();

        for (int idx = 0; idx < items.size(); idx++) {
            int rowNum = idx + 1;
            BulkInvitationRequest.BulkInvitationItem item = items.get(idx);
            String rawEmail = item != null && item.getEmail() != null ? item.getEmail().trim() : "";
            String normalizedEmail = rawEmail.toLowerCase(Locale.ROOT);

            if (normalizedEmail.isBlank() || !SIMPLE_EMAIL_PATTERN.matcher(normalizedEmail).matches()) {
                errors.add(new BulkInvitationResponse.RowError(rowNum, rawEmail, "Invalid email address"));
                continue;
            }
            if (!seenInBatch.add(normalizedEmail) || existingEmails.contains(normalizedEmail)) {
                skippedDuplicates.add(rawEmail);
                continue;
            }

            MembershipRole role = item.getRole() != null ? item.getRole() : MembershipRole.AGENT;
            try {
                memberAccessService.requireAssignableRole(caller, role);
            } catch (AppException ex) {
                errors.add(new BulkInvitationResponse.RowError(rowNum, rawEmail, ex.getErrorCode().getMessage()));
                continue;
            }

            InvitationRequest singleReq = new InvitationRequest();
            singleReq.setTenantId(tenantId);
            singleReq.setEmail(rawEmail);
            singleReq.setInvitedBy(callerId);
            singleReq.setRole(role);
            singleReq.setCustomRoleId(item.getCustomRoleId());
            singleReq.setSeatType(item.getSeatType() != null ? item.getSeatType() : SeatType.FULL_SEAT);
            singleReq.setPrimaryInbox(item.getPrimaryInbox());
            singleReq.setNameInvited(item.getName());

            try {
                String link = sendSingleInvitation(singleReq, rawEmail);
                existingEmails.add(normalizedEmail);
                sentInvites.add(new BulkInvitationResponse.SentInvite(rawEmail, link));
            } catch (AppException ex) {
                errors.add(new BulkInvitationResponse.RowError(rowNum, rawEmail, ex.getErrorCode().getMessage()));
            }
        }

        return BulkInvitationResponse.builder()
                .sentCount(sentInvites.size())
                .skippedDuplicates(skippedDuplicates)
                .errors(errors)
                .sentInvites(sentInvites)
                .build();
    }

    private Set<String> collectExistingMemberAndPendingEmails(String tenantId) {
        Set<String> emails = new HashSet<>();
        LocalDateTime now = LocalDateTime.now(ZoneOffset.UTC);

        for (TenantInvitation inv : invitationRepository.findByTenantIdAndStatus(tenantId,
                TenantInvitationStatus.PENDING)) {
            if (inv.getEmail() != null && (inv.getExpiresAt() == null || inv.getExpiresAt().isAfter(now))) {
                emails.add(inv.getEmail().trim().toLowerCase(Locale.ROOT));
            }
        }
        for (TenantMember member : memberRepository.findByTenantId(tenantId)) {
            if (member.getUserId() == null)
                continue;
            try {
                UserResponse user = identityClient.findUserById(member.getUserId());
                if (user != null && user.getEmail() != null && !user.getEmail().isBlank()) {
                    emails.add(user.getEmail().trim().toLowerCase(Locale.ROOT));
                }
            } catch (Exception e) {
                log.warn("Could not look up email for userId={}: {}", member.getUserId(), e.getMessage());
            }
        }
        return emails;
    }

    private String sendSingleInvitation(InvitationRequest rq, String email) throws NoSuchAlgorithmException {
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

        String link = (inviteUrl != null ? inviteUrl : "http://localhost:3000/accept-invite")
                + "?token=" + token + "&email="
                + java.net.URLEncoder.encode(invitation.getEmail(), StandardCharsets.UTF_8);

        try {
            TenantInvitationCreatedEvent event = TenantInvitationCreatedEvent.builder()
                    .tenantId(invitation.getTenantId())
                    .email(invitation.getEmail())
                    .inviteLink(inviteUrl + "?token=" + token + "&email="
                            + java.net.URLEncoder.encode(invitation.getEmail(),
                                    java.nio.charset.StandardCharsets.UTF_8))
                    .inviteLink(link)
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
        return link;
    }

    @Transactional
    public String acceptInvitation(String rawToken, String currentUserId) throws NoSuchAlgorithmException {
        MessageDigest md = MessageDigest.getInstance("SHA-256");
        byte[] digest = md.digest(rawToken.getBytes(StandardCharsets.UTF_8));
        String tokenHash = HexFormat.of().formatHex(digest);
        log.debug("Accept invitation: rawToken length={}, tokenHash={}", rawToken.length(), tokenHash);

        TenantInvitation invitation = invitationRepository.findByTokenHashForUpdate(tokenHash)
                .orElseThrow(() -> {
                    log.warn("Invitation NOT FOUND for tokenHash={}", tokenHash);
                    return new AppException(ErrorCode.INVITATION_NOT_FOUND);
                });

        log.debug("Found invitation id={}, status={}, expiresAt={}", invitation.getId(), invitation.getStatus(),
                invitation.getExpiresAt());

        if (invitation.getStatus() == TenantInvitationStatus.ACCEPTED
                && currentUserId != null && !currentUserId.isBlank()
                && currentUserId.equals(invitation.getAcceptedBy())
                && memberRepository.findByTenantIdAndUserId(invitation.getTenantId(), currentUserId)
                        .filter(member -> member.getStatus() == MembershipStatus.ACTIVE).isPresent()) {
            return invitation.getTenantId();
        }

        if (invitation.getExpiresAt().isBefore(LocalDateTime.now(ZoneOffset.UTC))) {
            log.warn("Invitation EXPIRED: expiresAt={}, now={}", invitation.getExpiresAt(),
                    LocalDateTime.now(ZoneOffset.UTC));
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
            log.warn("Security Alert! Logged-in user ID {} does not match invitation user ID {}", currentUserId,
                    user.getId());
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
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                log.info("Invitation accepted: tenantId={}, memberId={}", assign.getTenantId(), assign.getAgentId());
                try {
                    conversationClient.assignMemberToInboxes(assign);
                } catch (RuntimeException ex) {
                    log.warn("Could not assign inboxes after accepting invitation: tenantId={}, memberId={}",
                            assign.getTenantId(), assign.getAgentId(), ex);
                }
            }
        });
        return invitation.getTenantId();
    }

    public List<TenantInvitationResponse> getPendingInvitationsByTenantId(String tenantId, String callerId) {
        return getPendingInvitationsByTenantId(tenantId, callerId, null, null);
    }

    public List<TenantInvitationResponse> getPendingInvitationsByTenantId(
            String tenantId, String callerId, String query, String state) {
        memberAccessService.requireTeamManager(tenantId, callerId);

        List<TenantInvitation> list = invitationRepository.findByTenantIdAndStatus(tenantId,
                TenantInvitationStatus.PENDING);

        LocalDateTime now = LocalDateTime.now(ZoneOffset.UTC);
        Map<String, String> inviterNames = new HashMap<>();

        String normalizedQuery = query != null ? query.trim().toLowerCase(Locale.ROOT) : "";
        String normalizedState = state != null ? state.trim().toUpperCase(Locale.ROOT) : "ALL";

        return list.stream()
                .map(inv -> {
                    TenantInvitationResponse dto = tenantInvitationMapper.toTenantInvitationResponse(inv);
                    boolean isExpired = inv.getExpiresAt() != null && inv.getExpiresAt().isBefore(now);
                    dto.setExpired(isExpired);
                    dto.setInvitedByName(resolveInviterName(inv.getInvitedBy(), inviterNames));
                    return dto;
                })
                .filter(dto -> {
                    if ("EXPIRED".equals(normalizedState))
                        return dto.isExpired();
                    if ("PENDING".equals(normalizedState) || "ACTIVE".equals(normalizedState))
                        return !dto.isExpired();
                    return true;
                })
                .filter(dto -> {
                    if (normalizedQuery.isBlank())
                        return true;
                    boolean emailMatch = dto.getEmail() != null
                            && dto.getEmail().toLowerCase(Locale.ROOT).contains(normalizedQuery);
                    boolean inviterMatch = dto.getInvitedByName() != null
                            && dto.getInvitedByName().toLowerCase(Locale.ROOT).contains(normalizedQuery);
                    return emailMatch || inviterMatch;
                })
                .sorted(Comparator.comparing(
                        TenantInvitationResponse::getExpiresAt,
                        Comparator.nullsLast(Comparator.reverseOrder())))
                .toList();
    }

    private String resolveInviterName(String userId, Map<String, String> cache) {
        if (userId == null || userId.isBlank())
            return null;
        if (cache.containsKey(userId))
            return cache.get(userId);
        String resolved = null;
        try {
            UserResponse user = identityClient.findUserById(userId);
            if (user != null) {
                String full = ((user.getFirstName() != null ? user.getFirstName() : "") + " "
                        + (user.getLastName() != null ? user.getLastName() : "")).trim();
                resolved = !full.isBlank() ? full : user.getEmail();
            }
        } catch (Exception e) {
            log.debug("Could not resolve inviter name for userId={}: {}", userId, e.getMessage());
        }
        cache.put(userId, resolved);
        return resolved;
    }

    @Transactional
    public String resendInvitation(String invitationId, String callerId) throws NoSuchAlgorithmException {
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

        String link = (inviteUrl != null ? inviteUrl : "http://localhost:3000/accept-invite")
                + "?token=" + token + "&email="
                + java.net.URLEncoder.encode(invitation.getEmail(), StandardCharsets.UTF_8);

        try {
            TenantInvitationCreatedEvent event = TenantInvitationCreatedEvent.builder()
                    .tenantId(invitation.getTenantId())
                    .email(invitation.getEmail())
                    .inviteLink(inviteUrl + "?token=" + token)
                    .inviteLink(link)
                    .invitedBy(invitation.getInvitedBy())
                    .build();
            rabbitTemplate.convertAndSend("tenant.invitation.exchange", "tenant.invitation.routingKey", event);
            rabbitTemplate.convertAndSend("tenant.invitations", event);
            log.info("Resent invitation email event successfully for email={}", invitation.getEmail());
        } catch (Exception e) {
            log.error("Failed to send RabbitMQ resend invitation event: {}", e.getMessage());
        }
        return link;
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
