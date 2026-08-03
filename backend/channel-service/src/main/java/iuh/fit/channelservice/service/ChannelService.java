package iuh.fit.channelservice.service;

import iuh.fit.channelservice.dto.request.CreateChannelRequest;
import iuh.fit.channelservice.dto.request.UpdateChannelRequest;
import iuh.fit.channelservice.dto.response.ChannelResponse;
import iuh.fit.channelservice.mapper.ChannelMapper;
import iuh.fit.channelservice.model.TenantChannel;
import iuh.fit.channelservice.repository.TenantChannelRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class ChannelService {
    private final TenantChannelRepository tenantChannelRepository;
    private  final ChannelMapper channelMapper;

    @Transactional
    public ChannelResponse createChannel(CreateChannelRequest request){
        TenantChannel tenantChannel = TenantChannel.builder()
                .tenantId(request.getTenantId())
                .channelType(request.getChannelType())
                .displayName(request.getDisplayName())
                .config(request.getConfig()!=null?request.getConfig(): Map.of())
                .isActive(true)
                .build();
        TenantChannel savedTenantChannel = tenantChannelRepository.save(tenantChannel);
        return channelMapper.toChannelResponse(savedTenantChannel);


    }
    public List<ChannelResponse> getChannelsByTennant(String tennantId){
        return tenantChannelRepository.findByTenantId(tennantId)
                .stream()
                .map(channel->channelMapper.toChannelResponse(channel))
                .collect(Collectors.toList());

    }
    public ChannelResponse getChannelById(String channelId){
        TenantChannel channel=tenantChannelRepository.findById(channelId)
                .orElseThrow(()-> new IllegalArgumentException("Không tìm thấy kênh với ID:"+channelId));
                return channelMapper.toChannelResponse(channel);

    }
    @Transactional
    public ChannelResponse updateChannel(String id, UpdateChannelRequest request){
        TenantChannel channel=tenantChannelRepository.findById(id)
                .orElseThrow(()-> new IllegalArgumentException("Không tìm thấy kênh với ID:"+id));
        if(request.getDisplayName() != null){
            channel.setDisplayName(request.getDisplayName());
        }
        if(request.getConfig() != null){
            channel.setConfig(request.getConfig());
        }
        if(request.getIsActive() != null){
            channel.setActive(request.getIsActive());
        }
        TenantChannel savedTenantChannel=tenantChannelRepository.save(channel);
        return channelMapper.toChannelResponse(savedTenantChannel);
    }
    @Transactional
    public ChannelResponse toggleChannelStatus(String id) {
        TenantChannel channel = tenantChannelRepository.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("Không tìm thấy kênh với ID: " + id));
        channel.setActive(!channel.isActive());
        TenantChannel updated = tenantChannelRepository.save(channel);
        return channelMapper.toChannelResponse(updated);
    }
    @Transactional
    public void deleteChannel(String id) {
        if (!tenantChannelRepository.existsById(id)) {
            throw new IllegalArgumentException("Không tìm thấy kênh với ID: " + id);
        }
        tenantChannelRepository.deleteById(id);
    }

}
