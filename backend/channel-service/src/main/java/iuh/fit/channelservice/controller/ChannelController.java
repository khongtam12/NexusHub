package iuh.fit.channelservice.controller;

import iuh.fit.channelservice.dto.request.CreateChannelRequest;
import iuh.fit.channelservice.dto.request.UpdateChannelRequest;
import iuh.fit.channelservice.dto.response.EmailChannelVerificationResponse;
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
    @GetMapping("/tenant/email/{tenantId}")
    public  ResponseEntity<List<ChannelResponse>> getChannelEmailByTenant(@PathVariable String tenantId){
        return ResponseEntity.ok(channelService.getActiveEmailChannelsByTenant(tenantId));
    }
    @GetMapping("/{id}")
    public  ResponseEntity<ChannelResponse> getChannelById(@PathVariable String id){
        return ResponseEntity.ok(channelService.getChannelById(id));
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


}
