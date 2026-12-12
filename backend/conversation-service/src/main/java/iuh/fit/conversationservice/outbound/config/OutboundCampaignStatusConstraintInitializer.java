package iuh.fit.conversationservice.outbound.config;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

@Slf4j
@Component
@RequiredArgsConstructor
public class OutboundCampaignStatusConstraintInitializer implements ApplicationRunner {
    private final JdbcTemplate jdbcTemplate;

    @Override
    public void run(ApplicationArguments args) {
        try {
            jdbcTemplate.execute(
                    "ALTER TABLE IF EXISTS outbound_campaigns DROP CONSTRAINT IF EXISTS outbound_campaigns_status_check");
        } catch (RuntimeException exception) {
            log.warn("Could not relax outbound_campaigns_status_check constraint on startup: {}",
                    exception.getMessage());
        }
    }
}
