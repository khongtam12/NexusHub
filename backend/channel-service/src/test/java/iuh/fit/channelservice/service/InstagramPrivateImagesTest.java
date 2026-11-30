package iuh.fit.channelservice.service;

import iuh.fit.channelservice.client.InstagramApiClient;
import iuh.fit.channelservice.dto.event.MessageAttachmentEvent;
import iuh.fit.channelservice.exception.InstagramApiException;
import iuh.fit.channelservice.model.ChannelType;
import iuh.fit.channelservice.model.TenantChannel;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.nio.charset.StandardCharsets;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class InstagramPrivateImagesTest {
    @Mock private InstagramApiClient client;
    @Mock private StringRedisTemplate redis;
    @InjectMocks private InstagramService service;

    @Test
    void retrySkipsTextAndFirstImageAndSignsOnlyUnsentPart() {
        ReflectionTestUtils.setField(service, "oauthConfigId", "unified");
        var first = MessageAttachmentEvent.builder().id("first").mimeType("image/png").build();
        var second = MessageAttachmentEvent.builder().id("second").mimeType("image/jpeg").build();
        var signed = new ArrayList<String>();
        var completed = new ArrayList<String>();
        when(client.sendAttachmentMessage("token", "account", "customer", "image",
                "https://storage.example/second", true)).thenReturn("second-mid");

        service.sendPrivateOutbound(channel(), "customer", "text", List.of(first, second), 2, file -> {
            signed.add(file.getId());
            return "https://storage.example/" + file.getId();
        }, (count, mid) -> completed.add(count + ":" + mid));

        assertThat(signed).containsExactly("second");
        assertThat(completed).containsExactly("3:second-mid");
        verify(client, never()).sendTextMessage(anyString(), anyString(), anyString(), anyString(), anyBoolean());
    }

    @Test
    void keepsCompletedFirstPartAndDoesNotLeakSignedUrlWhenSecondPartFails() {
        var first = MessageAttachmentEvent.builder().id("first").mimeType("image/png").build();
        var second = MessageAttachmentEvent.builder().id("second").mimeType("image/jpeg").build();
        var completed = new ArrayList<String>();
        String firstUrl = "https://storage.example/first?signature=one";
        String secondUrl = "https://storage.example/second?signature=two";
        when(client.sendAttachmentMessage("token", "account", "customer", "image", firstUrl, false))
                .thenReturn("first-mid");
        when(client.sendAttachmentMessage("token", "account", "customer", "image", secondUrl, false))
                .thenThrow(new InstagramApiException("Could not fetch " + secondUrl, 400, 100, 42));

        assertThatThrownBy(() -> service.sendPrivateOutbound(channel(), "customer", null, List.of(first, second), 0,
                file -> file == first ? firstUrl : secondUrl,
                (count, mid) -> completed.add(count + ":" + mid)))
                .isInstanceOfSatisfying(InstagramApiException.class, ex -> assertThat(ex.getErrorCode()).isEqualTo(100))
                .hasMessage("Instagram could not deliver private chat image.")
                .hasNoCause();
        assertThat(completed).containsExactly("1:first-mid");
    }

    private TenantChannel channel() {
        return TenantChannel.builder().id("channel").channelType(ChannelType.INSTAGRAM)
                .config(Map.of(InstagramService.CONFIG_ACCESS_TOKEN, "token", InstagramService.CONFIG_IG_USER_ID, "account"))
                .build();
    }

    @Test
    void reactionRetriesEquivalentMidOnlyOnInvalidTarget() {
        ReflectionTestUtils.setField(service, "oauthConfigId", "unified");
        String first = encodedMid("ig_dm_item");
        String alternate = encodedMid("new_ig_dm_item");
        doThrow(new InstagramApiException("Invalid parameter", 400, 100, 2534002)).when(client)
                .sendMessageReaction("token", "account", "customer", first, "❤️", true);

        service.sendOutboundReaction(channel(), "customer", first, "❤️");

        var calls = inOrder(client);
        calls.verify(client).sendMessageReaction("token", "account", "customer", first, "❤️", true);
        calls.verify(client).sendMessageReaction("token", "account", "customer", alternate, "❤️", true);
        calls.verifyNoMoreInteractions();
    }

    @Test
    void reactionDoesNotRetryOnUnrelatedGraphError() {
        String first = encodedMid("ig_dm_item");
        doThrow(new InstagramApiException("Unexpected parameter", 400, 100, 1234)).when(client)
                .removeMessageReaction("token", "account", "customer", first, false);

        assertThatThrownBy(() -> service.sendOutboundReaction(channel(), "customer", first, null))
                .isInstanceOf(InstagramApiException.class);

        verify(client).removeMessageReaction("token", "account", "customer", first, false);
        verifyNoMoreInteractions(client);
    }

    private String encodedMid(String kind) {
        return Base64.getEncoder().encodeToString((kind + ":1:thread_key:12345:67890:222")
                        .getBytes(StandardCharsets.US_ASCII))
                .replace("Z", "ZA").replace("+", "ZB").replace("/", "ZC").replace("=", "ZD");
    }
}
