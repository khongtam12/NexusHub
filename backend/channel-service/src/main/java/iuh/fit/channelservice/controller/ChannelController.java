package iuh.fit.channelservice.controller;

import iuh.fit.channelservice.dto.request.CreateChannelRequest;
import iuh.fit.channelservice.dto.request.UpdateChannelRequest;
import iuh.fit.channelservice.dto.response.ChannelResponse;
import iuh.fit.channelservice.exception.TelegramApiException;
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
    @GetMapping("/tenant/{tennantId}")
    public  ResponseEntity<List<ChannelResponse>> getChannelsByTenant(@PathVariable String tennantId){
        return ResponseEntity.ok(channelService.getChannelsByTennant(tennantId));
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

    /** Trạng thái webhook của kênh Telegram: đang nối đúng chỗ chưa, lỗi gần nhất là gì. */
    @GetMapping("/{id}/telegram/connection")
    public ResponseEntity<?> getTelegramConnection(@PathVariable String id){
        try {
            return ResponseEntity.ok(channelService.getTelegramConnection(id));
        } catch (TelegramApiException e) {
            return ResponseEntity.badRequest().body(e.getMessage());
        } catch (IllegalArgumentException | IllegalStateException e) {
            return ResponseEntity.badRequest().body(e.getMessage());
        }
    }

    /** Đăng ký lại webhook (URL công khai đổi, hoặc kênh tạo lúc chưa cấu hình URL). */
    @PostMapping("/{id}/telegram/reconnect")
    public ResponseEntity<?> reconnectTelegram(@PathVariable String id){
        try {
            return ResponseEntity.ok(channelService.reconnectTelegram(id));
        } catch (TelegramApiException e) {
            return ResponseEntity.badRequest().body(e.getMessage());
        } catch (IllegalArgumentException | IllegalStateException e) {
            return ResponseEntity.badRequest().body(e.getMessage());
        }
    }
}