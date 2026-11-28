package iuh.fit.conversationservice.outbound.service;

import iuh.fit.conversationservice.exception.AppException;
import iuh.fit.conversationservice.exception.ErrorCode;
import iuh.fit.conversationservice.outbound.model.CampaignChannel;
import iuh.fit.conversationservice.service.access.MemberPermissionResolver;
import iuh.fit.conversationservice.service.PlanEntitlementGuard;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class OutboundAccessService {

    static final String EXPORT_DATA = "outbound:export_data";
    static final String BULK_MESSAGE = "outbound:bulk_message";
    static final String SEND_EMAILS = "outbound:send_emails";
    private static final String OUTBOUND_MODULE = "outbound";

    private final MemberPermissionResolver memberPermissionResolver;
    private final PlanEntitlementGuard planEntitlementGuard;

    public void requireExport(String tenantId, String userId) {
        require(tenantId, userId, EXPORT_DATA);
    }

    public void requireManage(String tenantId, String userId) {
        require(tenantId, userId, BULK_MESSAGE);
    }

    public void requireSendEmail(String tenantId, String userId) {
        require(tenantId, userId, SEND_EMAILS);
    }

    public void requireManageForChannel(String tenantId, String userId, CampaignChannel channel) {
        requireManage(tenantId, userId);
        if (channel == CampaignChannel.EMAIL) {
            requireSendEmail(tenantId, userId);
        }
    }

    private void require(String tenantId, String userId, String key) {
        planEntitlementGuard.requireFeature(tenantId, "OUTBOUND");
        boolean allowed = memberPermissionResolver.resolve(tenantId, userId)
                .map(member -> member.allows(OUTBOUND_MODULE, key))
                .orElse(false);
        if (!allowed) {
            throw new AppException(ErrorCode.OUTBOUND_ACCESS_DENIED);
        }
    }
}
