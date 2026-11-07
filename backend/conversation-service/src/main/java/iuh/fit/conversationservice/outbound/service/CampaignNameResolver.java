package iuh.fit.conversationservice.outbound.service;

import iuh.fit.conversationservice.dto.response.ConversationDetailResponse;
import iuh.fit.conversationservice.outbound.model.OutboundCampaign;
import iuh.fit.conversationservice.outbound.repository.OutboundCampaignRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class CampaignNameResolver {

    private final OutboundCampaignRepository campaignRepository;

    public ConversationDetailResponse attach(ConversationDetailResponse detail) {
        if (detail == null || detail.getOutboundCampaignId() == null) {
            return detail;
        }
        campaignRepository.findById(detail.getOutboundCampaignId())
                .map(OutboundCampaign::getName)
                .ifPresent(detail::setOutboundCampaignName);
        return detail;
    }
}
