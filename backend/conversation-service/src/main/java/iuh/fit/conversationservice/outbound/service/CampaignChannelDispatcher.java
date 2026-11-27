package iuh.fit.conversationservice.outbound.service;

import iuh.fit.conversationservice.outbound.model.CampaignChannel;
import iuh.fit.conversationservice.outbound.model.OutboundCampaign;
import iuh.fit.conversationservice.outbound.model.OutboundCampaignRecipient;

public interface CampaignChannelDispatcher {

    CampaignChannel channel();

    PreparedDelivery prepare(OutboundCampaign campaign, OutboundCampaignRecipient recipient,
            CampaignSenderValidator.Sender sender);
}
