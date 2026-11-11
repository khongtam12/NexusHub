package iuh.fit.channelservice.inbound;

import iuh.fit.channelservice.client.TelegramApiClient;
import iuh.fit.channelservice.dto.chat.AttachmentKind;
import iuh.fit.channelservice.dto.chat.InboundAttachment;
import iuh.fit.channelservice.dto.chat.InboundChatMessage;
import iuh.fit.channelservice.dto.chat.InboundReaction;
import iuh.fit.channelservice.dto.chat.MediaContent;
import iuh.fit.channelservice.dto.telegram.TelegramChat;
import iuh.fit.channelservice.dto.telegram.TelegramContact;
import iuh.fit.channelservice.dto.telegram.TelegramDice;
import iuh.fit.channelservice.dto.telegram.TelegramFile;
import iuh.fit.channelservice.dto.telegram.TelegramFileInfo;
import iuh.fit.channelservice.dto.telegram.TelegramLocation;
import iuh.fit.channelservice.dto.telegram.TelegramMessage;
import iuh.fit.channelservice.dto.telegram.TelegramMessageReactionUpdated;
import iuh.fit.channelservice.dto.telegram.TelegramPhotoSize;
import iuh.fit.channelservice.dto.telegram.TelegramPoll;
import iuh.fit.channelservice.dto.telegram.TelegramPollOption;
import iuh.fit.channelservice.dto.telegram.TelegramReactionType;
import iuh.fit.channelservice.dto.telegram.TelegramSticker;
import iuh.fit.channelservice.dto.telegram.TelegramUpdate;
import iuh.fit.channelservice.dto.telegram.TelegramUser;
import iuh.fit.channelservice.dto.telegram.TelegramVenue;
import iuh.fit.channelservice.model.ChannelType;
import iuh.fit.channelservice.model.TenantChannel;
import iuh.fit.channelservice.service.TelegramService;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class TelegramInboundAdapterTest {

    private static final String BOT_TOKEN = "123456:AAEtestTokenValue";

    private final TelegramApiClient telegramApiClient = mock(TelegramApiClient.class);

    private final TelegramInboundAdapter adapter = new TelegramInboundAdapter(telegramApiClient, 20971520L);

    private final TenantChannel channel = TenantChannel.builder()
            .id("channel-1")
            .tenantId("tenant-1")
            .channelType(ChannelType.TELEGRAM)
            .config(Map.of(TelegramService.CONFIG_BOT_TOKEN, BOT_TOKEN))
            .build();

    private TelegramFile file(String fileId, String fileName, String mimeType) {
        return TelegramFile.builder().fileId(fileId).fileName(fileName).mimeType(mimeType).fileSize(500L).build();
    }

    private InboundAttachment onlyAttachment(InboundChatMessage inbound) {
        assertThat(inbound.getAttachments()).hasSize(1);
        InboundAttachment attachment = inbound.getAttachments().get(0);
        assertThat(attachment.isPersist()).isTrue();
        assertThat(attachment.getSource()).isNotNull();
        return attachment;
    }

    private void assertSourceDownloads(InboundAttachment attachment, String expectedFileId) {
        when(telegramApiClient.getFile(BOT_TOKEN, expectedFileId))
                .thenReturn(TelegramFileInfo.builder().filePath("files/" + expectedFileId).build());
        when(telegramApiClient.downloadFile(anyString(), anyString(), anyLong()))
                .thenReturn(new MediaContent(new byte[] {1}, "application/octet-stream"));

        attachment.getSource().open(26214400L);

        verify(telegramApiClient).getFile(BOT_TOKEN, expectedFileId);
        verify(telegramApiClient).downloadFile(BOT_TOKEN, "files/" + expectedFileId, 20971520L);
    }

    @Test
    void anh_chonCoLonNhatVaTaiDungFile() {
        InboundChatMessage inbound = adapter.toMessage(channel, update(message().photo(List.of(
                TelegramPhotoSize.builder().fileId("small").width(90).height(90).fileSize(1000L).build(),
                TelegramPhotoSize.builder().fileId("big").width(1280).height(720).fileSize(90000L).build(),
                TelegramPhotoSize.builder().fileId("mid").width(320).height(180).fileSize(9000L).build()))));

        InboundAttachment attachment = onlyAttachment(inbound);
        assertThat(attachment.getKind()).isEqualTo(AttachmentKind.IMAGE);
        assertThat(attachment.getMimeType()).isEqualTo("image/jpeg");
        assertThat(attachment.getSizeHint()).isEqualTo(90000L);
        assertThat(inbound.getText()).isNull();
        assertThat(inbound.getFallbackContent()).isEqualTo("[Image]");
        assertSourceDownloads(attachment, "big");
    }

    @Test
    void anhKemCaption_thiTextLaCaption() {
        InboundChatMessage inbound = adapter.toMessage(channel, update(message().caption("mẫu này còn không?")
                .photo(List.of(TelegramPhotoSize.builder().fileId("p").width(10).height(10).build()))));

        assertThat(inbound.getText()).isEqualTo("mẫu này còn không?");
        assertThat(inbound.getAttachments()).hasSize(1);
    }

    @Test
    void taiLieuPdf_laFileGiuTenGoc() {
        InboundChatMessage inbound = adapter.toMessage(channel,
                update(message().document(file("doc-1", "hop-dong.pdf", "application/pdf"))));

        InboundAttachment attachment = onlyAttachment(inbound);
        assertThat(attachment.getKind()).isEqualTo(AttachmentKind.FILE);
        assertThat(attachment.getFileName()).isEqualTo("hop-dong.pdf");
        assertThat(attachment.getMimeType()).isEqualTo("application/pdf");
        assertThat(inbound.getFallbackContent()).isEqualTo("[File]");
        assertSourceDownloads(attachment, "doc-1");
    }

    @Test
    void anhGuiDangFile_laAnh() {
        InboundChatMessage inbound = adapter.toMessage(channel,
                update(message().document(file("doc-2", "anh.png", "image/png"))));

        assertThat(onlyAttachment(inbound).getKind()).isEqualTo(AttachmentKind.IMAGE);
        assertThat(inbound.getFallbackContent()).isEqualTo("[Image]");
    }

    @Test
    void taiLieuKhongCoTenVaMime_thiDungMacDinh() {
        InboundChatMessage inbound = adapter.toMessage(channel, update(message().document(file("doc-3", null, null))));

        InboundAttachment attachment = onlyAttachment(inbound);
        assertThat(attachment.getFileName()).isEqualTo("Tệp từ Telegram");
        assertThat(attachment.getMimeType()).isEqualTo("application/octet-stream");
        assertThat(attachment.getKind()).isEqualTo(AttachmentKind.FILE);
    }

    @Test
    void video_laVideo() {
        InboundChatMessage inbound = adapter.toMessage(channel, update(message().video(file("v-1", null, null))));

        InboundAttachment attachment = onlyAttachment(inbound);
        assertThat(attachment.getKind()).isEqualTo(AttachmentKind.VIDEO);
        assertThat(attachment.getMimeType()).isEqualTo("video/mp4");
        assertThat(inbound.getFallbackContent()).isEqualTo("[Video]");
        assertSourceDownloads(attachment, "v-1");
    }

    @Test
    void videoTron_laVideo() {
        InboundChatMessage inbound = adapter.toMessage(channel, update(message().videoNote(file("vn-1", null, null))));

        assertThat(onlyAttachment(inbound).getKind()).isEqualTo(AttachmentKind.VIDEO);
        assertThat(onlyAttachment(inbound).getFileName()).isEqualTo("Video tròn từ Telegram.mp4");
    }

    @Test
    void gif_laVideoVaKhongLapLaiPhanDocument() {
        InboundChatMessage inbound = adapter.toMessage(channel, update(message()
                .animation(file("gif-1", "meo.mp4", "video/mp4"))
                .document(file("gif-1", "meo.mp4", "video/mp4"))));

        InboundAttachment attachment = onlyAttachment(inbound);
        assertThat(attachment.getKind()).isEqualTo(AttachmentKind.VIDEO);
        assertThat(attachment.getFileName()).isEqualTo("meo.mp4");
    }

    @Test
    void voice_laAudioOgg() {
        InboundChatMessage inbound = adapter.toMessage(channel,
                update(message().voice(file("voice-1", null, "audio/ogg"))));

        InboundAttachment attachment = onlyAttachment(inbound);
        assertThat(attachment.getKind()).isEqualTo(AttachmentKind.AUDIO);
        assertThat(attachment.getMimeType()).isEqualTo("audio/ogg");
        assertThat(attachment.getFileName()).isEqualTo("Tin nhắn thoại.ogg");
        assertThat(inbound.getFallbackContent()).isEqualTo("[Audio]");
        assertSourceDownloads(attachment, "voice-1");
    }

    @Test
    void audioKhongCoMime_thiMacDinhMp3() {
        InboundChatMessage inbound = adapter.toMessage(channel, update(message().audio(file("a-1", null, null))));

        InboundAttachment attachment = onlyAttachment(inbound);
        assertThat(attachment.getKind()).isEqualTo(AttachmentKind.AUDIO);
        assertThat(attachment.getMimeType()).isEqualTo("audio/mpeg");
    }

    @Test
    void stickerTinh_laStickerWebpVaGhiEmojiVaoPayload() {
        InboundChatMessage inbound = adapter.toMessage(channel, update(message().sticker(TelegramSticker.builder()
                .fileId("st-1").emoji("😀").setName("cute_pack").isAnimated(false).isVideo(false).build())));

        InboundAttachment attachment = onlyAttachment(inbound);
        assertThat(attachment.getKind()).isEqualTo(AttachmentKind.STICKER);
        assertThat(attachment.getMimeType()).isEqualTo("image/webp");
        assertThat(inbound.getFallbackContent()).isEqualTo("[Image]");
        assertThat(inbound.getPayload())
                .containsEntry("stickerEmoji", "😀")
                .containsEntry("stickerSetName", "cute_pack");
        assertSourceDownloads(attachment, "st-1");
    }

    @Test
    void stickerDong_thiDungThumbnail() {
        InboundChatMessage inbound = adapter.toMessage(channel, update(message().sticker(TelegramSticker.builder()
                .fileId("st-anim").emoji("🔥").isAnimated(true)
                .thumbnail(TelegramPhotoSize.builder().fileId("thumb-1").fileSize(3000L).build()).build())));

        InboundAttachment attachment = onlyAttachment(inbound);
        assertThat(attachment.getKind()).isEqualTo(AttachmentKind.STICKER);
        assertThat(attachment.getSizeHint()).isEqualTo(3000L);
        assertSourceDownloads(attachment, "thumb-1");
    }

    @Test
    void stickerVideoKhongCoThumbnail_thiKhongCoFileVaNoiDungLaEmoji() {
        InboundChatMessage inbound = adapter.toMessage(channel, update(message().sticker(TelegramSticker.builder()
                .fileId("st-video").emoji("🎉").isVideo(true).build())));

        assertThat(inbound.getAttachments()).isEmpty();
        assertThat(inbound.getFallbackContent()).isEqualTo("🎉");
    }

    @Test
    void albumAnh_ghiMediaGroupIdVaoPayload() {
        InboundChatMessage inbound = adapter.toMessage(channel, update(message().mediaGroupId("album-9")
                .photo(List.of(TelegramPhotoSize.builder().fileId("p").width(10).height(10).build()))));

        assertThat(inbound.getPayload()).containsEntry("mediaGroupId", "album-9");
    }

    @Test
    void viTri_raChuCoToaDoVaLinkBanDo() {
        InboundChatMessage inbound = adapter.toMessage(channel, update(message().location(
                TelegramLocation.builder().latitude(10.762622).longitude(106.660172).build())));

        assertThat(inbound.getText())
                .isEqualTo("Vị trí: 10.762622,106.660172 — https://maps.google.com/?q=10.762622,106.660172");
        assertThat(inbound.getAttachments()).isEmpty();
        assertThat(inbound.getPayload()).containsEntry("location",
                Map.of("latitude", 10.762622, "longitude", 106.660172));
    }

    @Test
    void diaDiem_uuTienTenVaDiaChi() {
        TelegramLocation location = TelegramLocation.builder().latitude(10.5).longitude(106.25).build();
        InboundChatMessage inbound = adapter.toMessage(channel, update(message().location(location)
                .venue(TelegramVenue.builder().location(location).title("Cửa hàng Q1")
                        .address("12 Lê Lợi, Quận 1").build())));

        assertThat(inbound.getText())
                .isEqualTo("Địa điểm: Cửa hàng Q1, 12 Lê Lợi, Quận 1 — https://maps.google.com/?q=10.5,106.25");
        assertThat(inbound.getPayload()).containsKeys("location", "venue");
    }

    @Test
    void danhBa_raTenVaSoDienThoai() {
        InboundChatMessage inbound = adapter.toMessage(channel, update(message().contact(TelegramContact.builder()
                .firstName("Minh").lastName("Trần").phoneNumber("+84901234567").userId(999L).build())));

        assertThat(inbound.getText()).isEqualTo("Danh bạ: Minh Trần — +84901234567");
        assertThat(inbound.getPayload()).containsKey("contact");
    }

    @Test
    void danhBaChiCoSo_thiVanHienSo() {
        InboundChatMessage inbound = adapter.toMessage(channel,
                update(message().contact(TelegramContact.builder().phoneNumber("0901").build())));

        assertThat(inbound.getText()).isEqualTo("Danh bạ: 0901");
    }

    @Test
    void binhChon_raCauHoiVaTungLuaChon() {
        InboundChatMessage inbound = adapter.toMessage(channel, update(message().poll(TelegramPoll.builder()
                .id("poll-1").question("Giao hàng khi nào?")
                .options(List.of(TelegramPollOption.builder().text("Sáng").build(),
                        TelegramPollOption.builder().text("Chiều").build()))
                .build())));

        assertThat(inbound.getText()).isEqualTo("Bình chọn: Giao hàng khi nào?\n- Sáng\n- Chiều");
        assertThat(inbound.getPayload()).containsKey("poll");
    }

    @Test
    void xucXac_raEmojiVaGiaTri() {
        InboundChatMessage inbound = adapter.toMessage(channel,
                update(message().dice(TelegramDice.builder().emoji("🎲").value(5).build())));

        assertThat(inbound.getText()).isEqualTo("🎲 5");
        assertThat(inbound.getPayload()).containsEntry("dice", Map.of("emoji", "🎲", "value", 5));
    }

    @Test
    void loaiKhongNhanRa_thiVanLaPlaceholder() {
        InboundChatMessage inbound = adapter.toMessage(channel, update(message()));

        assertThat(inbound.getText()).isNull();
        assertThat(inbound.getAttachments()).isEmpty();
        assertThat(inbound.getFallbackContent()).isEqualTo("[Loại tin nhắn chưa hỗ trợ]");
    }

    private TelegramReactionType emoji(String value) {
        return TelegramReactionType.builder().type("emoji").emoji(value).build();
    }

    private TelegramUpdate reactionUpdate(java.util.List<TelegramReactionType> before,
            java.util.List<TelegramReactionType> after) {
        return TelegramUpdate.builder().updateId(77L).messageReaction(TelegramMessageReactionUpdated.builder()
                .chat(TelegramChat.builder().id(777L).type("private").build())
                .messageId(10L)
                .user(TelegramUser.builder().id(555L).firstName("Lan").build())
                .oldReaction(before)
                .newReaction(after)
                .build()).build();
    }

    @Test
    void camXuc_thaMoi() {
        InboundReaction reaction = adapter.toReaction(channel, reactionUpdate(List.of(), List.of(emoji("👍"))));

        assertThat(reaction.getPlatformKey()).isEqualTo("telegram");
        assertThat(reaction.getExternalEventId()).isEqualTo("77");
        assertThat(reaction.getTargetPlatformRef()).isEqualTo("777:10");
        assertThat(reaction.getParticipant().getGuestId()).isEqualTo("555");
        assertThat(reaction.getAdded()).containsExactly("👍");
        assertThat(reaction.getRemoved()).isEmpty();
    }

    @Test
    void camXuc_go() {
        InboundReaction reaction = adapter.toReaction(channel, reactionUpdate(List.of(emoji("👍")), List.of()));

        assertThat(reaction.getAdded()).isEmpty();
        assertThat(reaction.getRemoved()).containsExactly("👍");
    }

    @Test
    void camXuc_doiEmoji() {
        InboundReaction reaction = adapter.toReaction(channel,
                reactionUpdate(List.of(emoji("👍")), List.of(emoji("❤"))));

        assertThat(reaction.getAdded()).containsExactly("❤");
        assertThat(reaction.getRemoved()).containsExactly("👍");
    }

    @Test
    void camXuc_boQuaCustomEmojiVaPaid() {
        InboundReaction reaction = adapter.toReaction(channel, reactionUpdate(List.of(),
                List.of(TelegramReactionType.builder().type("custom_emoji").customEmojiId("5368").build(),
                        TelegramReactionType.builder().type("paid").build(),
                        emoji("🔥"))));

        assertThat(reaction.getAdded()).containsExactly("🔥");
    }

    @Test
    void camXuc_danhSachRong_thiKhongDoiGi() {
        InboundReaction reaction = adapter.toReaction(channel, reactionUpdate(null, null));

        assertThat(reaction.getAdded()).isEmpty();
        assertThat(reaction.getRemoved()).isEmpty();
    }

    @Test
    void tinChuKhongCoMedia_thiKhongCoFile() {
        InboundChatMessage inbound = adapter.toMessage(channel, update(message().text("hi")));

        assertThat(inbound.getAttachments()).isEmpty();
        assertThat(inbound.getPayload()).doesNotContainKeys("mediaGroupId", "stickerEmoji");
    }

    private TelegramUpdate update(TelegramMessage.TelegramMessageBuilder message) {
        return TelegramUpdate.builder().updateId(42L).message(message.build()).build();
    }

    private TelegramMessage.TelegramMessageBuilder message() {
        return TelegramMessage.builder()
                .messageId(10L)
                .date(1794106476L)
                .from(TelegramUser.builder().id(555L).firstName("Lan").lastName("Nguyễn")
                        .username("lan_ng").languageCode("vi").build())
                .chat(TelegramChat.builder().id(777L).type("private").build());
    }

    @Test
    void tinChu_raMoHinhChung() {
        InboundChatMessage inbound = adapter.toMessage(channel, update(message().text("chào shop")));

        assertThat(inbound.getChannel()).isSameAs(channel);
        assertThat(inbound.getPlatformKey()).isEqualTo("telegram");
        assertThat(inbound.getExternalEventId()).isEqualTo("42");
        assertThat(inbound.getExternalChatId()).isEqualTo("777");
        assertThat(inbound.getPlatformRef()).isEqualTo("777:10");
        assertThat(inbound.getSentAt()).isEqualTo(Instant.ofEpochSecond(1794106476L));
        assertThat(inbound.getText()).isEqualTo("chào shop");
        assertThat(inbound.getFallbackContent()).isEqualTo("[Loại tin nhắn chưa hỗ trợ]");
        assertThat(inbound.getAttachments()).isEmpty();
        assertThat(inbound.getPayload())
                .containsEntry("source", "telegram")
                .containsEntry("channelId", "channel-1")
                .containsEntry("chatId", "777")
                .containsEntry("telegramMessageId", 10L);
    }

    @Test
    void nguoiGui_raParticipantVaThuocTinhContact() {
        InboundChatMessage inbound = adapter.toMessage(channel, update(message().text("hi")));

        assertThat(inbound.getParticipant().getExternalUserId()).isEqualTo("555");
        assertThat(inbound.getParticipant().getGuestId()).isEqualTo("555");
        assertThat(inbound.getParticipant().getDisplayName()).isEqualTo("Lan Nguyễn");
        assertThat(inbound.getParticipant().getContactAttributes())
                .containsEntry("telegramUserId", "555")
                .containsEntry("telegramUsername", "lan_ng")
                .containsEntry("telegramLanguageCode", "vi");
    }

    @Test
    void khongCoText_thiDungCaption() {
        InboundChatMessage inbound = adapter.toMessage(channel, update(message().caption("ảnh sản phẩm")));

        assertThat(inbound.getText()).isEqualTo("ảnh sản phẩm");
    }

    @Test
    void khongCoTextVaCaption_thiTextRong() {
        InboundChatMessage inbound = adapter.toMessage(channel, update(message()));

        assertThat(inbound.getText()).isNull();
    }

    @Test
    void tinReply_thiCoRefTinGocCungChat() {
        InboundChatMessage inbound = adapter.toMessage(channel, update(message().text("ok")
                .replyToMessage(TelegramMessage.builder().messageId(5L).build())));

        assertThat(inbound.getReplyToPlatformRef()).isEqualTo("777:5");
    }

    @Test
    void tinKhongReply_thiKhongCoRefTinGoc() {
        assertThat(adapter.toMessage(channel, update(message().text("ok"))).getReplyToPlatformRef()).isNull();
    }

    @Test
    void khongCoChat_thiChatIdLaUserId() {
        InboundChatMessage inbound = adapter.toMessage(channel, update(message().chat(null).text("hi")));

        assertThat(inbound.getExternalChatId()).isEqualTo("555");
        assertThat(inbound.getPlatformRef()).isEqualTo("555:10");
    }

    @Test
    void khongCoMessageId_thiKhongCoPlatformRef() {
        InboundChatMessage inbound = adapter.toMessage(channel, update(message().messageId(null).text("hi")));

        assertThat(inbound.getPlatformRef()).isNull();
        assertThat(inbound.getPayload()).doesNotContainKey("telegramMessageId");
    }

    @Test
    void khongCoUpdateId_thiKhongCoKhoaChongTrung() {
        InboundChatMessage inbound = adapter.toMessage(channel,
                TelegramUpdate.builder().message(message().text("hi").build()).build());

        assertThat(inbound.getExternalEventId()).isNull();
    }

    @Test
    void tenHienThi_theoThuTuUuTien() {
        assertThat(TelegramInboundAdapter.displayNameOf(TelegramUser.builder().id(1L).firstName(" Lan ").build()))
                .isEqualTo("Lan");
        assertThat(TelegramInboundAdapter.displayNameOf(TelegramUser.builder().id(1L).username("lan_ng").build()))
                .isEqualTo("lan_ng");
        assertThat(TelegramInboundAdapter.displayNameOf(TelegramUser.builder().id(1L).build()))
                .isEqualTo("Khách vãng lai");
    }
}
