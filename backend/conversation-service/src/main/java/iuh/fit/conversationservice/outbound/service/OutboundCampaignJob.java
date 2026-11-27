package iuh.fit.conversationservice.outbound.service;

import iuh.fit.conversationservice.outbound.repository.OutboundCampaignRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.PageRequest;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Clock;

@Slf4j
@Component
@RequiredArgsConstructor
public class OutboundCampaignJob {

    private static final int CLAIM_BATCH = 20;

    private final OutboundCampaignRepository campaignRepository;
    private final OutboundCampaignRunner runner;
    private final Clock clock;

    @Scheduled(fixedDelayString = "${app.outbound.poll-ms:10000}")
    public void run() {
        for (String id : campaignRepository.findDueIds(clock.instant(), PageRequest.of(0, CLAIM_BATCH))) {
            runner.claim(id);
        }
        for (String id : campaignRepository.findSendingIds()) {
            try {
                runner.processTick(id);
            } catch (RuntimeException ex) {
                log.error("Lượt gửi chiến dịch {} lỗi: {}", id, ex.getMessage(), ex);
            }
        }
    }
}
