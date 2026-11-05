package iuh.fit.channelservice;

import iuh.fit.channelservice.listener.ChannelOutboundRecoverer;
import iuh.fit.channelservice.model.ChannelType;
import iuh.fit.channelservice.outbound.ChatChannelSenders;
import iuh.fit.channelservice.policy.ChannelConfigPolicies;
import iuh.fit.channelservice.service.TelegramService;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.rabbit.retry.MessageRecoverer;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.TestPropertySource;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
@TestPropertySource(properties = {
		"channel.secret.encryption-key=dGVzdC1vbmx5LWtleS0zMi1ieXRlcy0hIS0xMjM0NTY=",
		"channel.media.signing-secret=test-only-channel-media-signing-secret-123456"
})
class ChannelServiceApplicationTests {

	@Autowired
	private List<MessageRecoverer> recoverers;
	@Autowired
	private ChatChannelSenders senders;
	@Autowired
	private ChannelConfigPolicies configPolicies;

	@Test
	void contextLoads() {
	}

	/** Spring Boot chỉ tự gắn recoverer vào retry của listener khi có đúng một bean. */
	@Test
	void chiCoMotMessageRecovererVaLaCuaKenh() {
		assertThat(recoverers).hasSize(1);
		assertThat(recoverers.get(0)).isInstanceOf(ChannelOutboundRecoverer.class);
	}

	@Test
	void telegramDuocDangKySenderVaPolicy() {
		assertThat(senders.find(ChannelType.TELEGRAM)).isPresent();
		assertThat(configPolicies.secretKeys()).contains(TelegramService.CONFIG_BOT_TOKEN);
	}

}
