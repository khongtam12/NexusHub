package iuh.fit.channelservice.controller;

import iuh.fit.channelservice.dto.response.TelegramConnectionResponse;
import iuh.fit.channelservice.exception.ChannelNotFoundException;
import iuh.fit.channelservice.exception.TelegramApiException;
import iuh.fit.channelservice.model.TenantChannel;
import iuh.fit.channelservice.service.ChannelService;
import iuh.fit.channelservice.service.TelegramBrandSyncService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class ChannelControllerAdviceTest {

    private static final String TENANT_ID = "tenant-1";

    private final ChannelService channelService = mock(ChannelService.class);
    private MockMvc mvc;

    @BeforeEach
    void setUp() {
        mvc = MockMvcBuilders.standaloneSetup(new ChannelController(channelService, mock(TelegramBrandSyncService.class)))
                .setControllerAdvice(new ChannelControllerAdvice())
                .build();
    }

    @Test
    void trungBotToken_tra400KemNguyenVanLyDo() throws Exception {
        when(channelService.createChannel(any(), eq(TENANT_ID))).thenThrow(new IllegalArgumentException(
                "Bot token này đã được kết nối ở một kênh khác."));

        mvc.perform(post("/api/v1/channels")
                        .header("X-Tenant-Id", TENANT_ID)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"channelType\":\"TELEGRAM\",\"displayName\":\"Bot\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_CHANNEL_REQUEST"))
                .andExpect(jsonPath("$.message").value("Bot token này đã được kết nối ở một kênh khác."))
                .andExpect(jsonPath("$.traceId").isNotEmpty());
    }

    @Test
    void telegramTuChoiToken_tra400KemLyDoCuaTelegram() throws Exception {
        when(channelService.reconnectTelegram("c1", TENANT_ID)).thenThrow(
                new TelegramApiException("Telegram từ chối yêu cầu getMe: Unauthorized", 401));

        mvc.perform(post("/api/v1/channels/c1/telegram/reconnect").header("X-Tenant-Id", TENANT_ID))
                .andExpect(status().isBadRequest())
                .andExpect(content().string(containsString("Unauthorized")));
    }

    @Test
    void kenhCuaTenantKhac_tra404() throws Exception {
        when(channelService.getChannelByIdForTenant("c1", TENANT_ID))
                .thenThrow(new ChannelNotFoundException("Không tìm thấy kênh với ID: c1"));

        mvc.perform(get("/api/v1/channels/c1").header("X-Tenant-Id", TENANT_ID))
                .andExpect(status().isNotFound());
    }

    @Test
    void xungDotVersion_tra409() throws Exception {
        when(channelService.updateChannel(eq("c1"), any(), eq(TENANT_ID)))
                .thenThrow(new ObjectOptimisticLockingFailureException(TenantChannel.class, "c1"));

        mvc.perform(put("/api/v1/channels/c1")
                        .header("X-Tenant-Id", TENANT_ID)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"displayName\":\"Tên mới\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("CHANNEL_STATE_OUTDATED"))
                .andExpect(jsonPath("$.traceId").isNotEmpty());
    }

    @Test
    void thieuHeaderTenant_tra400() throws Exception {
        mvc.perform(get("/api/v1/channels/c1"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("REQUIRED_HEADER_MISSING"))
                .andExpect(jsonPath("$.traceId").isNotEmpty());
    }

    @Test
    void loiKhongLuongTruoc_tra500KhongLoChiTiet() throws Exception {
        when(channelService.toggleChannelStatus("c1", TENANT_ID))
                .thenThrow(new RuntimeException("Connection refused: workspace-service:8082"));

        mvc.perform(patch("/api/v1/channels/c1/toggle").header("X-Tenant-Id", TENANT_ID))
                .andExpect(status().isInternalServerError())
                .andExpect(content().string(not(containsString("workspace-service"))));
    }

    @Test
    void xemTrangThaiKetNoi_thanhCongVanTraJson() throws Exception {
        when(channelService.getTelegramConnection("c1", TENANT_ID)).thenReturn(
                TelegramConnectionResponse.builder().channelId("c1").connected(true).build());

        mvc.perform(get("/api/v1/channels/c1/telegram/connection").header("X-Tenant-Id", TENANT_ID))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.channelId").value("c1"))
                .andExpect(jsonPath("$.connected").value(true));
    }
}
