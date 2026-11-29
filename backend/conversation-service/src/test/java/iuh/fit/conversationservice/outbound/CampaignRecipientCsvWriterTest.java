package iuh.fit.conversationservice.outbound;

import iuh.fit.conversationservice.outbound.model.OutboundCampaignRecipient;
import iuh.fit.conversationservice.outbound.model.RecipientFailureReason;
import iuh.fit.conversationservice.outbound.model.RecipientSkipReason;
import iuh.fit.conversationservice.outbound.model.RecipientStatus;
import iuh.fit.conversationservice.outbound.service.CampaignRecipientCsvWriter;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.ZoneId;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class CampaignRecipientCsvWriterTest {

    @Test
    void rowsUseZoneTimesEmptyCellsAndSafeText() {
        byte[] csv = CampaignRecipientCsvWriter.write(List.of(
                OutboundCampaignRecipient.builder()
                        .contactId("c-1").contactName("=Nguyễn, An").address("an@mail.test")
                        .status(RecipientStatus.SENT).conversationId("conv-1")
                        .dispatchedAt(Instant.parse("2026-11-06T17:00:00Z"))
                        .sentAt(Instant.parse("2026-11-06T17:00:05Z"))
                        .repliedAt(Instant.parse("2026-11-07T01:00:00Z"))
                        .build(),
                OutboundCampaignRecipient.builder()
                        .contactId("c-2").contactName("Bình").status(RecipientStatus.SKIPPED)
                        .skipReason(RecipientSkipReason.NO_EMAIL)
                        .build(),
                OutboundCampaignRecipient.builder()
                        .contactId("c-3").address("@cmd").status(RecipientStatus.FAILED).error("SMTP \"550\"")
                        .failureReason(RecipientFailureReason.BOT_BLOCKED)
                        .build(),
                OutboundCampaignRecipient.builder()
                        .contactId("c-4").status(RecipientStatus.FAILED).error("legacy")
                        .build()),
                ZoneId.of("Asia/Ho_Chi_Minh"));

        String text = new String(csv, StandardCharsets.UTF_8);
        assertThat(text).startsWith("﻿");
        String[] lines = text.substring(1).split("\r\n");
        assertThat(lines[0]).isEqualTo("contact_id,contact_name,address,status,skip_reason,failure_reason,conversation_id,"
                + "dispatched_at,sent_at,replied_at,unsubscribed_at");
        assertThat(lines[1]).isEqualTo("c-1,\"'=Nguyễn, An\",an@mail.test,SENT,,,conv-1,"
                + "2026-11-07 00:00:00,2026-11-07 00:00:05,2026-11-07 08:00:00,");
        assertThat(lines[2]).isEqualTo("c-2,Bình,,SKIPPED,NO_EMAIL,,,,,,");
        assertThat(lines[3]).isEqualTo("c-3,,'@cmd,FAILED,,BOT_BLOCKED,,,,,");
        assertThat(lines[4]).isEqualTo("c-4,,,FAILED,,DELIVERY_FAILED,,,,,");
        assertThat(text).doesNotContain("SMTP").doesNotContain("legacy");
    }
}
