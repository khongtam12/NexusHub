package iuh.fit.conversationservice.outbound;

import io.zonky.test.db.postgres.embedded.EmbeddedPostgres;
import iuh.fit.conversationservice.model.TeamInbox;
import iuh.fit.conversationservice.outbound.model.CampaignChannel;
import iuh.fit.conversationservice.outbound.model.CampaignStatus;
import iuh.fit.conversationservice.outbound.model.OutboundCampaign;
import iuh.fit.conversationservice.outbound.model.OutboundCampaignRecipient;
import iuh.fit.conversationservice.outbound.model.RecipientSkipReason;
import iuh.fit.conversationservice.outbound.model.RecipientStatus;
import iuh.fit.conversationservice.outbound.repository.OutboundCampaignRecipientRepository;
import iuh.fit.conversationservice.outbound.repository.OutboundCampaignRepository;
import iuh.fit.conversationservice.outbound.repository.OutboundReportQueryRepository;
import iuh.fit.conversationservice.outbound.repository.OutboundReportQueryRepository.CampaignRow;
import iuh.fit.conversationservice.outbound.repository.OutboundReportQueryRepository.ChannelTotals;
import iuh.fit.conversationservice.repository.TeamInboxRepository;
import iuh.fit.conversationservice.service.report.ReportFilter;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.test.context.TestPropertySource;

import javax.sql.DataSource;
import java.io.IOException;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;

@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@TestPropertySource(properties = "spring.jpa.hibernate.ddl-auto=create-drop")
class OutboundReportQueryRepositoryTest {

    private static final String TZ = "Asia/Ho_Chi_Minh";
    private static EmbeddedPostgres postgres;

    @TestConfiguration
    static class EmbeddedPostgresConfig {
        @Bean
        DataSource dataSource() throws IOException {
            if (postgres == null) {
                postgres = EmbeddedPostgres.start();
            }
            return postgres.getPostgresDatabase();
        }
    }

    @AfterAll
    static void stopPostgres() throws IOException {
        if (postgres != null) {
            postgres.close();
            postgres = null;
        }
    }

    @Autowired
    private OutboundCampaignRepository campaignRepository;
    @Autowired
    private OutboundCampaignRecipientRepository recipientRepository;
    @Autowired
    private TeamInboxRepository teamInboxRepository;
    @Autowired
    private DataSource dataSource;

    private OutboundReportQueryRepository repository;

    @BeforeEach
    void setUp() {
        repository = new OutboundReportQueryRepository(new NamedParameterJdbcTemplate(dataSource));
    }

    private static ReportFilter filter(String tenant, String channelType, String inboxId) {
        return ReportFilter.of(tenant, "2026-11-01", "2026-11-07", TZ, inboxId, channelType, null);
    }

    private OutboundCampaign campaign(String tenant, String name, CampaignChannel channel, CampaignStatus status,
            Instant startedAt, TeamInbox inbox) {
        Instant created = Instant.parse("2026-10-01T00:00:00Z");
        return campaignRepository.saveAndFlush(OutboundCampaign.builder()
                .tenantId(tenant).name(name).channel(channel).channelId("ch-1").segmentId("s-1")
                .body("Hi").status(status).startedAt(startedAt).replyInbox(inbox)
                .createdAt(created).updatedAt(created).build());
    }

    private void recipient(OutboundCampaign campaign, String contactId, RecipientStatus status,
            RecipientSkipReason skipReason, Instant sentAt, Instant repliedAt, Instant unsubscribedAt) {
        recipientRepository.saveAndFlush(OutboundCampaignRecipient.builder()
                .campaign(campaign).tenantId(campaign.getTenantId()).contactId(contactId)
                .status(status).skipReason(skipReason).sentAt(sentAt).repliedAt(repliedAt)
                .unsubscribedAt(unsubscribedAt).build());
    }

    private TeamInbox inbox(String tenant, String name) {
        return teamInboxRepository.saveAndFlush(TeamInbox.builder().tenantId(tenant).name(name).build());
    }

    @Test
    void campaignRowsCountEveryStatusRepliesAndMedianReplyTime() {
        TeamInbox sales = inbox("t1", "Sales");
        Instant sent = Instant.parse("2026-11-03T02:00:00Z");
        OutboundCampaign c = campaign("t1", "Black Friday", CampaignChannel.EMAIL, CampaignStatus.SENT, sent, sales);
        recipient(c, "a", RecipientStatus.SENT, null, sent, sent.plusSeconds(60), null);
        recipient(c, "b", RecipientStatus.SENT, null, sent, sent.plusSeconds(180), sent.plusSeconds(200));
        recipient(c, "c", RecipientStatus.SENT, null, sent, null, null);
        recipient(c, "d", RecipientStatus.DISPATCHED, null, null, null, null);
        recipient(c, "e", RecipientStatus.FAILED, null, null, null, null);
        recipient(c, "f", RecipientStatus.SKIPPED, RecipientSkipReason.NO_EMAIL, null, null, null);
        recipient(c, "g", RecipientStatus.SKIPPED, RecipientSkipReason.UNSUBSCRIBED, null, null, null);

        List<CampaignRow> rows = repository.campaignRows(filter("t1", null, null), 10);

        assertThat(rows).hasSize(1);
        CampaignRow row = rows.get(0);
        assertThat(row.name()).isEqualTo("Black Friday");
        assertThat(row.channel()).isEqualTo("EMAIL");
        assertThat(row.replyInboxName()).isEqualTo("Sales");
        assertThat(row.startedAt()).isEqualTo(sent);
        assertThat(row.counts().recipients()).isEqualTo(7);
        assertThat(row.counts().sent()).isEqualTo(3);
        assertThat(row.counts().dispatched()).isEqualTo(1);
        assertThat(row.counts().failed()).isEqualTo(1);
        assertThat(row.counts().skipped()).isEqualTo(2);
        assertThat(row.counts().replied()).isEqualTo(2);
        assertThat(row.counts().unsubscribed()).isEqualTo(1);
        assertThat(row.counts().medianReplySeconds()).isEqualTo(120.0);
        assertThat(repository.skipReasons(filter("t1", null, null)))
                .containsEntry("NO_EMAIL", 1L).containsEntry("UNSUBSCRIBED", 1L);
    }

    @Test
    void onlyStartedCampaignsInsideLocalDateRangeOfTenantAreCounted() {
        campaign("t1", "Start of range", CampaignChannel.EMAIL, CampaignStatus.SENT,
                Instant.parse("2026-10-31T17:00:00Z"), null);
        campaign("t1", "End of range", CampaignChannel.EMAIL, CampaignStatus.CANCELLED,
                Instant.parse("2026-11-07T16:59:59Z"), null);
        campaign("t1", "Before range", CampaignChannel.EMAIL, CampaignStatus.SENT,
                Instant.parse("2026-10-31T16:59:59Z"), null);
        campaign("t1", "After range", CampaignChannel.EMAIL, CampaignStatus.SENT,
                Instant.parse("2026-11-07T17:00:00Z"), null);
        campaign("t1", "Draft", CampaignChannel.EMAIL, CampaignStatus.DRAFT, null, null);
        campaign("t2", "Other tenant", CampaignChannel.EMAIL, CampaignStatus.SENT,
                Instant.parse("2026-11-03T00:00:00Z"), null);

        assertThat(repository.campaignRows(filter("t1", null, null), 10))
                .extracting(CampaignRow::name).containsExactly("End of range", "Start of range");
    }

    @Test
    void channelAndInboxFiltersAndGrandTotal() {
        TeamInbox support = inbox("t1", "Support");
        Instant started = Instant.parse("2026-11-04T03:00:00Z");
        OutboundCampaign email = campaign("t1", "Email", CampaignChannel.EMAIL, CampaignStatus.SENT, started, support);
        OutboundCampaign telegram = campaign("t1", "Telegram", CampaignChannel.TELEGRAM, CampaignStatus.SENT,
                started.plusSeconds(60), null);
        recipient(email, "a", RecipientStatus.SENT, null, started, started.plusSeconds(100), null);
        recipient(telegram, "b", RecipientStatus.SENT, null, started, started.plusSeconds(300), null);
        recipient(telegram, "c", RecipientStatus.SENT, null, started, null, null);

        Map<String, ChannelTotals> totals = repository.totalsByChannel(filter("t1", null, null)).stream()
                .collect(Collectors.toMap(t -> t.channel() == null ? "ALL" : t.channel(), Function.identity()));
        assertThat(totals).containsOnlyKeys("ALL", "EMAIL", "TELEGRAM");
        assertThat(totals.get("ALL").campaigns()).isEqualTo(2);
        assertThat(totals.get("ALL").counts().recipients()).isEqualTo(3);
        assertThat(totals.get("ALL").counts().medianReplySeconds()).isEqualTo(200.0);
        assertThat(totals.get("TELEGRAM").counts().replied()).isEqualTo(1);

        assertThat(repository.campaignRows(filter("t1", "TELEGRAM", null), 10))
                .extracting(CampaignRow::name).containsExactly("Telegram");
        assertThat(repository.campaignRows(filter("t1", null, support.getId()), 10))
                .extracting(CampaignRow::name).containsExactly("Email");
        assertThat(repository.campaignRows(filter("t1", "WEB_WIDGET", null), 10)).isEmpty();
    }

    @Test
    void emptyPeriodStillReturnsGrandTotalRow() {
        List<ChannelTotals> totals = repository.totalsByChannel(filter("t1", null, null));

        assertThat(totals).singleElement().satisfies(total -> {
            assertThat(total.channel()).isNull();
            assertThat(total.campaigns()).isZero();
            assertThat(total.counts().medianReplySeconds()).isNull();
        });
    }

    @Test
    void limitCapsCampaignRows() {
        for (int i = 0; i < 3; i++) {
            campaign("t1", "C" + i, CampaignChannel.EMAIL, CampaignStatus.SENT,
                    Instant.parse("2026-11-02T00:00:00Z").plusSeconds(i), null);
        }

        assertThat(repository.campaignRows(filter("t1", null, null), 2))
                .extracting(CampaignRow::name).containsExactly("C2", "C1");
    }
}
