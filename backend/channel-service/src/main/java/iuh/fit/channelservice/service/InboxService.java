package iuh.fit.channelservice.service;

import iuh.fit.channelservice.dto.request.AssignMemberRequest;
import iuh.fit.channelservice.dto.request.CreateInboxRequest;
import iuh.fit.channelservice.dto.request.MapChannelRequest;
import iuh.fit.channelservice.dto.response.InboxMemberResponse;
import iuh.fit.channelservice.dto.response.InboxResponse;
import iuh.fit.channelservice.model.TenantInbox;
import iuh.fit.channelservice.model.TenantInboxChannelMapping;
import iuh.fit.channelservice.model.TenantInboxMember;
import iuh.fit.channelservice.repository.TenantInboxChannelMappingRepository;
import iuh.fit.channelservice.repository.TenantInboxMemberRepository;
import iuh.fit.channelservice.repository.TenantInboxRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class InboxService {

    private final TenantInboxRepository inboxRepository;
    private final TenantInboxMemberRepository inboxMemberRepository;
    private final TenantInboxChannelMappingRepository inboxChannelMappingRepository;

    @Transactional
    public InboxResponse createInbox(CreateInboxRequest request) {
        String inboxId = "IBX-" + UUID.randomUUID().toString().substring(0, 8).toUpperCase();

        if (request.isDefault()) {
            // Reset other default inboxes for this tenant
            inboxRepository.findByTenantIdAndIsDefault(request.getTenantId(), true)
                    .ifPresent(inbox -> {
                        inbox.setDefault(false);
                        inboxRepository.save(inbox);
                    });
        }

        TenantInbox inbox = TenantInbox.builder()
                .id(inboxId)
                .tenantId(request.getTenantId())
                .name(request.getName())
                .description(request.getDescription())
                .isDefault(request.isDefault())
                .isArchived(false)
                .createdBy(request.getCreatedBy())
                .build();

        TenantInbox saved = inboxRepository.save(inbox);
        return mapToInboxResponse(saved);
    }

    public List<InboxResponse> getInboxesByTenant(String tenantId) {
        return inboxRepository.findByTenantId(tenantId).stream()
                .map(this::mapToInboxResponse)
                .collect(Collectors.toList());
    }

    public Optional<InboxResponse> getInboxById(String id) {
        return inboxRepository.findById(id).map(this::mapToInboxResponse);
    }

    @Transactional
    public InboxResponse updateInbox(String id, CreateInboxRequest request) {
        TenantInbox inbox = inboxRepository.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("Inbox not found with id: " + id));

        inbox.setName(request.getName());
        inbox.setDescription(request.getDescription());

        if (request.isDefault() && !inbox.isDefault()) {
            inboxRepository.findByTenantIdAndIsDefault(inbox.getTenantId(), true)
                    .ifPresent(defInbox -> {
                        defInbox.setDefault(false);
                        inboxRepository.save(defInbox);
                    });
            inbox.setDefault(true);
        } else if (!request.isDefault() && inbox.isDefault()) {
            inbox.setDefault(false);
        }

        TenantInbox updated = inboxRepository.save(inbox);
        return mapToInboxResponse(updated);
    }

    @Transactional
    public void archiveInbox(String id) {
        TenantInbox inbox = inboxRepository.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("Inbox not found with id: " + id));
        inbox.setArchived(true);
        inboxRepository.save(inbox);
    }

    @Transactional
    public InboxMemberResponse assignMember(String inboxId, String tenantId, AssignMemberRequest request) {
        Optional<TenantInboxMember> existing = inboxMemberRepository.findByInboxIdAndMemberId(inboxId, request.getMemberId());
        if (existing.isPresent()) {
            TenantInboxMember member = existing.get();
            member.setRoleInInbox(request.getRoleInInbox());
            member.setPrimary(request.isPrimary());
            return mapToInboxMemberResponse(inboxMemberRepository.save(member));
        }

        TenantInboxMember newMember = TenantInboxMember.builder()
                .id("IBM-" + UUID.randomUUID().toString().substring(0, 8).toUpperCase())
                .tenantId(tenantId)
                .inboxId(inboxId)
                .memberId(request.getMemberId())
                .roleInInbox(request.getRoleInInbox())
                .isPrimary(request.isPrimary())
                .build();

        return mapToInboxMemberResponse(inboxMemberRepository.save(newMember));
    }

    @Transactional
    public void removeMember(String inboxId, String memberId) {
        inboxMemberRepository.deleteByInboxIdAndMemberId(inboxId, memberId);
    }

    public List<InboxMemberResponse> getInboxMembers(String inboxId) {
        return inboxMemberRepository.findByInboxId(inboxId).stream()
                .map(this::mapToInboxMemberResponse)
                .collect(Collectors.toList());
    }

    @Transactional
    public void mapChannel(String inboxId, String tenantId, MapChannelRequest request) {
        Optional<TenantInboxChannelMapping> existing = inboxChannelMappingRepository.findByChannelId(request.getChannelId());
        if (existing.isPresent()) {
            TenantInboxChannelMapping mapping = existing.get();
            if (mapping.getInboxId().equals(inboxId)) {
                return; // already mapped to this inbox
            }
            // Re-route channel to new inbox
            mapping.setInboxId(inboxId);
            inboxChannelMappingRepository.save(mapping);
            return;
        }

        TenantInboxChannelMapping mapping = TenantInboxChannelMapping.builder()
                .id("IBC-" + UUID.randomUUID().toString().substring(0, 8).toUpperCase())
                .tenantId(tenantId)
                .inboxId(inboxId)
                .channelId(request.getChannelId())
                .build();

        inboxChannelMappingRepository.save(mapping);
    }

    @Transactional
    public void unmapChannel(String inboxId, String channelId) {
        inboxChannelMappingRepository.deleteByInboxIdAndChannelId(inboxId, channelId);
    }

    private InboxResponse mapToInboxResponse(TenantInbox inbox) {
        return InboxResponse.builder()
                .id(inbox.getId())
                .tenantId(inbox.getTenantId())
                .name(inbox.getName())
                .description(inbox.getDescription())
                .isDefault(inbox.isDefault())
                .isArchived(inbox.isArchived())
                .createdBy(inbox.getCreatedBy())
                .createdAt(inbox.getCreatedAt())
                .updatedAt(inbox.getUpdatedAt())
                .build();
    }

    private InboxMemberResponse mapToInboxMemberResponse(TenantInboxMember member) {
        return InboxMemberResponse.builder()
                .id(member.getId())
                .tenantId(member.getTenantId())
                .inboxId(member.getInboxId())
                .memberId(member.getMemberId())
                .roleInInbox(member.getRoleInInbox())
                .isPrimary(member.isPrimary())
                .createdAt(member.getCreatedAt())
                .build();
    }
}
