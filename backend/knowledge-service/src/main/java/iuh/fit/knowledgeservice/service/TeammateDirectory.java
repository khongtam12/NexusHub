package iuh.fit.knowledgeservice.service;

import iuh.fit.knowledgeservice.client.MembershipClient;
import iuh.fit.knowledgeservice.dto.response.TeammateClientResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

// knowledge-helpcenter-ui-polish-plan-v0.1.md §4 P9, D28 -- quy đổi
// userId -> (tên hiển thị, avatar) cho trang Help Center công khai.
//
// Ba ràng buộc ở đây KHÔNG phải tối ưu sớm, chúng là điều kiện để việc gọi
// chéo service từ một endpoint KHÔNG XÁC THỰC là an toàn:
//
// 1. CACHE THEO TENANT + TTL NGẮN. Không có cache thì mỗi lượt tải trang
//    Help Center (ai cũng gọi được, không cần đăng nhập) kéo theo 1 request
//    sang membership-service -- biến trang public thành đòn bẩy dội tải vào
//    dịch vụ nội bộ. TTL phải NGẮN chứ không vĩnh viễn, nếu không người đổi
//    tên sẽ không bao giờ được cập nhật.
// 2. FAIL-SOFT. membership-service lỗi/chậm thì trả map rỗng -- trang Help
//    Center mất dòng byline chứ KHÔNG được sập. Kèm cache âm (TTL ngắn hơn)
//    để lúc dịch vụ kia đang chết không gọi lại dồn dập.
// 3. CHỈ name + avatarUrl. Không giữ email/agentId/role ở đây (DTO
//    TeammateClientResponse cũng cố ý không khai báo) -- xem D28.
@Service
public class TeammateDirectory {
    private static final Logger log = LoggerFactory.getLogger(TeammateDirectory.class);

    private static final Duration TTL = Duration.ofMinutes(5);
    // Membership-service đang lỗi -> nhớ kết quả rỗng 1 phút thay vì gọi lại
    // mỗi request.
    private static final Duration FAILURE_TTL = Duration.ofMinutes(1);
    // MemberController mặc định limit=10 -- xem chú thích ở MembershipClient.
    private static final int FETCH_LIMIT = 200;
    // Chặn cache phình vô hạn khi bị gọi bằng tenantId ngẫu nhiên trên route
    // public.
    private static final int MAX_TENANTS_CACHED = 500;

    public record Teammate(String name, String avatarUrl) {
    }

    private record CacheEntry(Map<String, Teammate> byUserId, Instant expiresAt) {
        boolean isFresh() {
            return Instant.now().isBefore(expiresAt);
        }
    }

    private final MembershipClient membershipClient;
    private final Map<String, CacheEntry> cache = new ConcurrentHashMap<>();

    public TeammateDirectory(MembershipClient membershipClient) {
        this.membershipClient = membershipClient;
    }

    // Trả map RỖNG (không null, không ném) khi không tra được -- mọi chỗ gọi
    // đều dùng .get() rồi kiểm null, không cần nhánh xử lý lỗi riêng.
    public Map<String, Teammate> forTenant(String tenantId) {
        CacheEntry cached = cache.get(tenantId);
        if (cached != null && cached.isFresh()) {
            return cached.byUserId();
        }

        Map<String, Teammate> fresh;
        Duration ttl;
        try {
            List<TeammateClientResponse> teammates = membershipClient.getTeammatesByTenant(tenantId, FETCH_LIMIT);
            fresh = index(teammates);
            ttl = TTL;
        } catch (Exception ex) {
            // Fail-soft: KHÔNG ném tiếp. Trang Help Center thà thiếu dòng
            // "Written by" còn hơn trả 500 cho khách vãng lai.
            log.warn("Teammate lookup failed for tenant {} -- byline sẽ bị bỏ qua: {}", tenantId, ex.toString());
            fresh = Map.of();
            ttl = FAILURE_TTL;
        }

        evictIfTooLarge();
        cache.put(tenantId, new CacheEntry(fresh, Instant.now().plus(ttl)));
        return fresh;
    }

    private Map<String, Teammate> index(List<TeammateClientResponse> teammates) {
        if (teammates == null || teammates.isEmpty()) {
            return Map.of();
        }
        Map<String, Teammate> byUserId = new HashMap<>();
        for (TeammateClientResponse t : teammates) {
            if (t.getUserId() == null) {
                continue;
            }
            String name = t.getName();
            if (name == null || name.isBlank()) {
                // Không có tên thì bỏ hẳn -- KHÔNG rơi về email hay id rút
                // gọn như phía dashboard: đây là trang công khai, "—" hoặc
                // ẩn dòng byline là đúng, lộ mảnh id/email thì không (D28).
                continue;
            }
            byUserId.put(t.getUserId(), new Teammate(name, t.getAvatarUrl()));
        }
        return byUserId;
    }

    private void evictIfTooLarge() {
        if (cache.size() < MAX_TENANTS_CACHED) {
            return;
        }
        cache.entrySet().removeIf(e -> !e.getValue().isFresh());
        if (cache.size() >= MAX_TENANTS_CACHED) {
            cache.clear();
        }
    }
}
