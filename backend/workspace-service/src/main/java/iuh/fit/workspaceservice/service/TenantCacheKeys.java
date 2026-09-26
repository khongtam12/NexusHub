package iuh.fit.workspaceservice.service;

/** Tiền tố khoá Redis dùng chung cho cache liên quan tới tenant, để tránh lặp chuỗi giữa
 * TenantService (ghi/đọc) và AdminTenantService (xoá khi trạng thái đổi). */
public final class TenantCacheKeys {

    public static final String CONFIG_PREFIX = "ws:config:";
    /** Đọc bởi api-gateway (AuthorizationFilter), TTL 60s, đọc-qua khi miss. */
    public static final String STATUS_PREFIX = "tenant:status:";

    private TenantCacheKeys() {
    }
}
