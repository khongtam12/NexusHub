package iuh.fit.channelservice.controller;

import iuh.fit.channelservice.dto.request.AssignChannelBrandRequest;
import iuh.fit.channelservice.dto.request.CreateChannelRequest;
import iuh.fit.channelservice.dto.request.FacebookOAuthStartRequest;
import iuh.fit.channelservice.dto.request.FacebookOAuthConnectRequest;
import iuh.fit.channelservice.dto.request.InstagramOAuthStartRequest;
import iuh.fit.channelservice.dto.request.UpdateChannelRequest;
import iuh.fit.channelservice.dto.response.ChannelStatusResponse;
import iuh.fit.channelservice.dto.response.EmailChannelStatusResponse;
import iuh.fit.channelservice.dto.response.EmailChannelVerificationResponse;
import iuh.fit.channelservice.dto.response.EmailChannelResponse;
import iuh.fit.channelservice.dto.response.FacebookConnectionResponse;
import iuh.fit.channelservice.dto.response.FacebookOAuthStartResponse;
import iuh.fit.channelservice.dto.response.FacebookOAuthPageSelectionResponse;
import iuh.fit.channelservice.dto.response.InstagramConnectionResponse;
import iuh.fit.channelservice.dto.response.InstagramOAuthStartResponse;
import iuh.fit.channelservice.dto.response.ChannelResponse;
import iuh.fit.channelservice.dto.response.TelegramBrandSyncResponse;
import iuh.fit.channelservice.dto.response.TelegramConnectionResponse;
import iuh.fit.channelservice.service.ChannelService;
import iuh.fit.channelservice.service.TelegramBrandSyncService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/v1/channels")
@RequiredArgsConstructor
public class ChannelController {

    private static final String TENANT_HEADER = "X-Tenant-Id";

    private final ChannelService channelService;
    private final TelegramBrandSyncService telegramBrandSyncService;

    @PostMapping
    public ResponseEntity<ChannelResponse>  createChannel(
            @RequestHeader(TENANT_HEADER) String tenantId,
            @RequestBody CreateChannelRequest request) {
        return new ResponseEntity<>(channelService.createChannel(request, tenantId), HttpStatus.CREATED);

    }

    /**
     * {@code tennantId}/{@code pathTenantId} trong path chỉ giữ để tương thích đường dẫn
     * frontend đang gọi; danh sách luôn lọc theo tenant trong header đã xác thực, không
     * tin tenantId do client tự truyền qua path - cùng nguyên tắc với mọi endpoint khác
     * trong controller này.
     */
    @GetMapping("/tenant/{tennantId}")
    public  ResponseEntity<List<ChannelResponse>> getChannelsByTenant(
            @RequestHeader(TENANT_HEADER) String tenantId,
            @PathVariable String tennantId){
        return ResponseEntity.ok(channelService.getChannelsByTennant(tenantId));
    }

    @GetMapping("/tenant/web-widget/{tenantId}")
    public ResponseEntity<List<ChannelResponse>> getWebWidgetChannelsByTenant(
            @RequestHeader(TENANT_HEADER) String tenantId,
            @PathVariable("tenantId") String pathTenantId) {
        return ResponseEntity.ok(channelService.getWebWidgetChannelsByTenant(tenantId));
    }

    @GetMapping("/tenant/email/{tenantId}")
    public  ResponseEntity<List<EmailChannelResponse>> getChannelEmailByTenant(
            @RequestHeader(TENANT_HEADER) String tenantId,
            @PathVariable("tenantId") String pathTenantId){
        return ResponseEntity.ok(channelService.getEmailChannelsByTenant(tenantId));
    }
    @GetMapping("/tenant/email/{tenantId}/active")
    public  ResponseEntity<List<EmailChannelResponse>> getChannelEmailActiveByTenant(@PathVariable String tenantId){
        return ResponseEntity.ok(channelService.getEmailChannelIsActivesByTenant(tenantId));
    }


    @GetMapping("/{id}")
    public  ResponseEntity<ChannelResponse> getChannelById(
            @RequestHeader(TENANT_HEADER) String tenantId,
            @PathVariable String id){
        return ResponseEntity.ok(channelService.getChannelByIdForTenant(id, tenantId));
    }
    @GetMapping("/{id}/status")
    public ResponseEntity<ChannelStatusResponse> getChannelStatus(@PathVariable String id) {
        return ResponseEntity.ok(channelService.getChannelStatus(id));
    }
    @PutMapping("/{id}")
    public ResponseEntity<ChannelResponse> updateChannel(
            @RequestHeader(TENANT_HEADER) String tenantId,
            @PathVariable String id,
            @RequestBody UpdateChannelRequest request){
        return ResponseEntity.ok(channelService.updateChannel(id, request, tenantId));
    }

    @PutMapping("/{id}/brand")
    public ResponseEntity<ChannelResponse> assignBrand(
            @RequestHeader(TENANT_HEADER) String tenantId,
            @PathVariable String id,
            @RequestBody AssignChannelBrandRequest request) {
        return ResponseEntity.ok(channelService.assignBrand(id, request.brandId(), tenantId));
    }

    @PostMapping("/{id}/telegram/brand-sync")
    public ResponseEntity<TelegramBrandSyncResponse> syncTelegramBrand(
            @RequestHeader(TENANT_HEADER) String tenantId,
            @PathVariable String id) {
        TelegramBrandSyncResponse result = telegramBrandSyncService.sync(tenantId, id);
        boolean failed = !result.nameUpdated() && !result.photoUpdated() && !result.errors().isEmpty();
        return ResponseEntity.status(failed ? HttpStatus.BAD_GATEWAY : HttpStatus.OK).body(result);
    }

    @PatchMapping("/{id}/toggle")
    public ResponseEntity<ChannelResponse> toggleChannelStatus(
            @RequestHeader(TENANT_HEADER) String tenantId,
            @PathVariable String id){
        return ResponseEntity.ok(channelService.toggleChannelStatus(id, tenantId));
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> deleteChannel(
            @RequestHeader(TENANT_HEADER) String tenantId,
            @PathVariable String id){
        channelService.deleteChannel(id, tenantId);
        return ResponseEntity.noContent().build();
    }

    /** Trạng thái webhook của kênh Telegram: đang nối đúng chỗ chưa, lỗi gần nhất là gì. */
    @GetMapping("/{id}/telegram/connection")
    public ResponseEntity<TelegramConnectionResponse> getTelegramConnection(
            @RequestHeader(TENANT_HEADER) String tenantId,
            @PathVariable String id){
        return ResponseEntity.ok(channelService.getTelegramConnection(id, tenantId));
    }

    /** Đăng ký lại webhook (URL công khai đổi, hoặc kênh tạo lúc chưa cấu hình URL). */
    @PostMapping("/{id}/telegram/reconnect")
    public ResponseEntity<TelegramConnectionResponse> reconnectTelegram(
            @RequestHeader(TENANT_HEADER) String tenantId,
            @PathVariable String id){
        return ResponseEntity.ok(channelService.reconnectTelegram(id, tenantId));
    }

    @GetMapping("/{id}/facebook/connection")
    public ResponseEntity<FacebookConnectionResponse> getFacebookConnection(
            @RequestHeader(TENANT_HEADER) String tenantId,
            @PathVariable String id){
        return ResponseEntity.ok(channelService.getFacebookConnection(id, tenantId));
    }

    @PostMapping("/{id}/facebook/reconnect")
    public ResponseEntity<FacebookConnectionResponse> reconnectFacebook(
            @RequestHeader(TENANT_HEADER) String tenantId,
            @PathVariable String id){
        return ResponseEntity.ok(channelService.reconnectFacebook(id, tenantId));
    }

    @PostMapping("/facebook/oauth/start")
    public ResponseEntity<FacebookOAuthStartResponse> startFacebookOAuth(
            @RequestHeader(TENANT_HEADER) String tenantId,
            @RequestBody(required = false) FacebookOAuthStartRequest request) {
        return ResponseEntity.ok(channelService.startFacebookOAuth(request, tenantId));
    }

    @PostMapping("/{id}/facebook/oauth/start")
    public ResponseEntity<FacebookOAuthStartResponse> startFacebookReconnectOAuth(
            @RequestHeader(TENANT_HEADER) String tenantId,
            @PathVariable String id,
            @RequestBody(required = false) FacebookOAuthStartRequest request) {
        return ResponseEntity.ok(channelService.startFacebookReconnectOAuth(id, request, tenantId));
    }

    @PostMapping("/facebook/oauth/connect")
    public ResponseEntity<ChannelResponse> connectFacebookSelectedPage(
            @RequestHeader(TENANT_HEADER) String tenantId, @RequestBody FacebookOAuthConnectRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(channelService.connectFacebookSelectedPage(request, tenantId));
    }

    @PostMapping("/{id}/facebook/oauth/connect")
    public ResponseEntity<ChannelResponse> reconnectFacebookSelectedPage(
            @RequestHeader(TENANT_HEADER) String tenantId, @PathVariable String id,
            @RequestBody FacebookOAuthConnectRequest request) {
        return ResponseEntity.ok(channelService.reconnectFacebookSelectedPage(id, request, tenantId));
    }

    @GetMapping("/{id}/instagram/connection")
    public ResponseEntity<InstagramConnectionResponse> getInstagramConnection(
            @RequestHeader(TENANT_HEADER) String tenantId,
            @PathVariable String id) {
        return ResponseEntity.ok(channelService.getInstagramConnection(id, tenantId));
    }

    @PostMapping("/{id}/instagram/reconnect")
    public ResponseEntity<InstagramConnectionResponse> reconnectInstagram(
            @RequestHeader(TENANT_HEADER) String tenantId,
            @PathVariable String id) {
        return ResponseEntity.ok(channelService.reconnectInstagram(id, tenantId));
    }

    @PostMapping("/instagram/oauth/start")
    public ResponseEntity<InstagramOAuthStartResponse> startInstagramOAuth(
            @RequestHeader(TENANT_HEADER) String tenantId,
            @RequestBody(required = false) InstagramOAuthStartRequest request) {
        return ResponseEntity.ok(channelService.startInstagramOAuth(request, tenantId));
    }

    @PostMapping("/{id}/instagram/oauth/start")
    public ResponseEntity<InstagramOAuthStartResponse> startInstagramReconnectOAuth(
            @RequestHeader(TENANT_HEADER) String tenantId,
            @PathVariable String id,
            @RequestBody(required = false) InstagramOAuthStartRequest request) {
        return ResponseEntity.ok(channelService.startInstagramReconnectOAuth(id, request, tenantId));
    }

    @GetMapping("/verify-email")
    public ResponseEntity<EmailChannelVerificationResponse> verifyEmailChannel(@RequestParam String email) {
        return ResponseEntity.ok(channelService.verifyEmailChannel(email));
    }

    @GetMapping("/email/status")
    public ResponseEntity<EmailChannelStatusResponse> getEmailChannelStatus(
            @RequestParam String tenantId,
            @RequestParam String email,
            @RequestParam(required = false) String targetInboxId
    ) {
        return ResponseEntity.ok(channelService.getEmailChannelStatus(tenantId, email, targetInboxId));
    }

}
