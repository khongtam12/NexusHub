package iuh.fit.channelservice.controller;

import iuh.fit.channelservice.dto.request.CreateChannelRequest;
import iuh.fit.channelservice.dto.request.UpdateChannelRequest;
import iuh.fit.channelservice.dto.response.ChannelStatusResponse;
import iuh.fit.channelservice.dto.response.EmailChannelStatusResponse;
import iuh.fit.channelservice.dto.response.EmailChannelVerificationResponse;
import iuh.fit.channelservice.dto.response.EmailChannelResponse;
import iuh.fit.channelservice.dto.response.ChannelResponse;
import iuh.fit.channelservice.service.ChannelService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/v1/channels")
@RequiredArgsConstructor
public class ChannelController {
    private final ChannelService channelService;
    @PostMapping
    public ResponseEntity<ChannelResponse>  createChannel(@RequestBody CreateChannelRequest request) {
        return new ResponseEntity<>(channelService.createChannel(request), HttpStatus.CREATED);

    }
    @GetMapping("/tenant/{tenantId}")
    public  ResponseEntity<List<ChannelResponse>> getChannelsByTenant(@PathVariable String tenantId){
        return ResponseEntity.ok(channelService.getChannelsByTennant(tenantId));
    }
    @GetMapping("/tenant/web-widget/{tenantId}")
    public ResponseEntity<List<ChannelResponse>> getWebWidgetChannelsByTenant(@PathVariable String tenantId) {
        return ResponseEntity.ok(channelService.getWebWidgetChannelsByTenant(tenantId));
    }
    @GetMapping("/tenant/email/{tenantId}")
    public  ResponseEntity<List<EmailChannelResponse>> getChannelEmailByTenant(@PathVariable String tenantId){
        return ResponseEntity.ok(channelService.getEmailChannelsByTenant(tenantId));
    }
    @GetMapping("/tenant/email/{tenantId}/active")
    public  ResponseEntity<List<EmailChannelResponse>> getChannelEmailActiveByTenant(@PathVariable String tenantId){
        return ResponseEntity.ok(channelService.getEmailChannelIsActivesByTenant(tenantId));
    }

    @GetMapping("/{id}")
    public  ResponseEntity<ChannelResponse> getChannelById(@PathVariable String id){
        return ResponseEntity.ok(channelService.getChannelById(id));
    }
    @GetMapping("/{id}/status")
    public ResponseEntity<ChannelStatusResponse> getChannelStatus(@PathVariable String id) {
        return ResponseEntity.ok(channelService.getChannelStatus(id));
    }
    @PutMapping("/{id}")
    public ResponseEntity<ChannelResponse> updateChannel(@PathVariable String id, @RequestBody UpdateChannelRequest request){
        return ResponseEntity.ok(channelService.updateChannel(id, request));
    }
    @PatchMapping("/{id}/toggle")
    public ResponseEntity<ChannelResponse> toggleChannelStatus(@PathVariable String id){
        return ResponseEntity.ok(channelService.toggleChannelStatus(id));
    }
    @DeleteMapping("/{id}")
    public ResponseEntity<Void> deleteChannel(@PathVariable String id){
        channelService.deleteChannel(id);
        return ResponseEntity.noContent().build();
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
