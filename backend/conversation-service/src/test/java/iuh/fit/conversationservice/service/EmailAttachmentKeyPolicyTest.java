package iuh.fit.conversationservice.service;

import iuh.fit.conversationservice.dto.common.EmailTemplateAttachmentDto;
import iuh.fit.conversationservice.dto.request.EmailReplyAttachment;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class EmailAttachmentKeyPolicyTest {

    private static final String UUID = "123e4567-e89b-12d3-a456-426614174000";
    private final EmailAttachmentKeyPolicy policy = new EmailAttachmentKeyPolicy(true);

    private static EmailReplyAttachment reply(String key) {
        EmailReplyAttachment attachment = new EmailReplyAttachment();
        attachment.setStorageKey(key);
        return attachment;
    }

    private static EmailTemplateAttachmentDto template(String key) {
        return EmailTemplateAttachmentDto.builder().storageKey(key).fileUrl("https://old.example/" + key).build();
    }

    @Test
    void repliesMayUseTheirOwnUploadsAndTemplateFilesOnly() {
        var ok = List.of(reply("email/outbound/v2/tenant-1/" + UUID + "_quote.pdf"),
                reply("email/templates/v2/tenant-1/" + UUID + "_logo.png"));
        assertThat(policy.replyAttachments("tenant-1", ok)).isSameAs(ok);

        for (String key : new String[]{
                "email/attachments/v2/tenant-1/" + UUID + "_customer.pdf",
                "email/outbound/v2/tenant-2/" + UUID + "_quote.pdf",
                "email/outbound/v2/tenant-1/x/" + UUID + "_quote.pdf",
                "chat/attachments/v2/tenant-1/" + UUID + "_a.pdf",
                "chat/attachments/" + UUID + "_a.pdf",
                "email/templates/tenant-1/tpl/" + UUID + "_logo.png"}) {
            assertThatThrownBy(() -> policy.replyAttachments("tenant-1", List.of(reply(key))))
                    .as(key).isInstanceOf(IllegalArgumentException.class);
        }
        assertThatThrownBy(() -> policy.replyAttachments("tenant-1", List.of(reply(null))))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void templatesAcceptNewPrivateFilesAndKeepTheirExistingOnes() {
        var legacy = template("email/templates/tenant-1/tpl-1/" + UUID + "_old.png");
        var fresh = template("email/templates/v2/tenant-1/" + UUID + "_new.png");

        var saved = policy.templateAttachments("tenant-1", List.of(legacy, fresh), List.of(template(legacy.getStorageKey())));

        assertThat(saved).containsExactly(legacy, fresh);
        assertThat(fresh.getFileUrl()).isNull();
        assertThat(legacy.getFileUrl()).isNotNull();

        assertThatThrownBy(() -> policy.templateAttachments("tenant-1", List.of(legacy), List.of()))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> policy.templateAttachments("tenant-1",
                List.of(template("email/outbound/v2/tenant-1/" + UUID + "_a.pdf")), List.of()))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> policy.templateAttachments("tenant-1",
                List.of(template("email/templates/v2/tenant-2/" + UUID + "_a.png")), List.of()))
                .isInstanceOf(IllegalArgumentException.class);
        assertThat(policy.templateAttachments("tenant-1", null, List.of())).isEmpty();
    }

    @Test
    void flagOffLeavesTheLegacyFlowAlone() {
        var off = new EmailAttachmentKeyPolicy(false);
        var any = List.of(reply("chat/attachments/" + UUID + "_a.pdf"));
        assertThat(off.replyAttachments("tenant-1", any)).isSameAs(any);
        var legacy = List.of(template("email/templates/tenant-1/tpl-1/" + UUID + "_old.png"));
        assertThat(off.templateAttachments("tenant-1", legacy, List.of())).isSameAs(legacy);
    }
}
